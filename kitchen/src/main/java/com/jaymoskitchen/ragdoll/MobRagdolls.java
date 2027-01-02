package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "our ragdolls should activate upon taking a large amount of damage, or being hit with a large enough blade".
 * Players already went limp (LivingRagdolls); now mobs do too, on the same hits ({@link HeavyHits}). A mob knocked
 * limp is a ragdoll worked out here on the server (as a corpse's is) and sent to everyone watching: it falls where the
 * blow put it, its mind stops (no goals, no walking, no attacking), and once it lies still (or after
 * {@link #MAX_LIMP} ticks) it gets back up where the body lies and goes on. Blows while it's down shove the body. One
 * that dies limp leaves exactly that body as its corpse (Corpses#deathBody).
 * <p>
 * Never: bosses, anything bigger than {@link #MAX_SIZE}, mobs in water or lava, mobs with no mind of their own
 * (statues, NoAI), anything carrying a rider, or one downed or being finished by Jaymo's Powers (that draws its own
 * lying pose). A rider knocked limp falls off its mount.
 */
public final class MobRagdolls {
	/** Ticks limp at the least and the most; between them, how long it lies on once at rest goes by its kind ({@link LyingTime}). */
	private static final int MIN_LIMP = 30, MAX_LIMP = 140;
	/** After getting up, no going limp again for this many ticks. */
	private static final int GETUP_COOLDOWN = 40;
	/** The blow's own push away from where it came from, and its lift (blocks a tick): only a topple (as players). */
	private static final double HIT_FLING = 0.1, HIT_LIFT = 0.04;
	/** This share of the speed the blow gave it (its knockback) carries the body on. */
	private static final double KNOCK_CARRY = 0.7;
	/** The most a shove while it's down lifts the body (blocks a tick). */
	private static final double SHOVE_LIFT = 0.1;
	/**
	 * The most speed along the ground (blocks a tick) a blow or shove carries the body on, whatever gave it (a mutant's
	 * slam throws 1-1.5): a slide of a block or two, as players (LimpController).
	 */
	private static final double MAX_CARRY = 0.45;
	/** A topple: the share of the fling the head takes, and the share the rest of the body feels. */
	private static final double TOPPLE = 0.35;
	private static final float TOPPLE_SHARE = 0.15F;
	/** A throw ({@link #thrown}): the flick at the head that turns the body over in the air (blocks a tick). */
	private static final double THROWN_TUMBLE = 0.2;
	/** A body bigger than this (blocks, standing, either way) is never knocked limp: a ghast, a dragon. */
	private static final float MAX_SIZE = 4.0F;
	/** Differences smaller than this (blocks a tick) are the game's own noise, not a shove. */
	private static final double SHOVE_EPSILON = 1.0E-4;
	/** A speed below this along one axis the game itself sets to nothing. */
	private static final double DROPPED = 0.003;
	/** Moved further than this by something else at once (blocks: a teleport, a power's yank): it's let up there. */
	private static final double LET_GO_DISTANCE = 4.0;
	/** Lying still, the points are sent again this often (ticks), for anyone who has just come into range. */
	private static final int RESEND_EVERY = 40;
	/** Jaymo's Powers' tags on a downed body, one knocked out cold, and one being finished (Downed.DOWNED_TAG, KNOCKED_TAG, FINISHING_TAG). */
	private static final String DOWNED_TAG = "jaymospowers_downed", KNOCKED_TAG = "jaymospowers_knocked_out",
		FINISHING_TAG = "jaymospowers.finishing";

	/** On a mob lying limp (synced to everyone, not saved): everyone draws it as the ragdoll sent for it. */
	public static final AttachmentType<Boolean> LIMP = AttachmentRegistry.create(JaymosKitchen.id("limp_mob"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.all()));

	private static final class Limp {
		RagdollBody body;
		final LevelRagdollWorld world;
		/** {@code still}: ticks its middle has been at rest; {@code lies}: how many of those it takes before it gets up. */
		int ticks, still, sinceSent;
		final int lies;
		boolean wasAsleep, gripped;
		/** Held to the ground ({@link #keepDown}): it doesn't get up. */
		boolean kept;
		/** Held off the ground by a power, not by hands ({@link #hover}): which point it hangs by, where that is, its speed (blocks a second), how long. */
		boolean hovering;
		int hoverPoint = -1, hoverTicks, hoverIdle;
		Vec3 hoverAt = Vec3.ZERO, hoverGoing = Vec3.ZERO;
		/** Dropped out of a power's hold: it falls as hard as anything else, from the highest it has been since ({@code top}). */
		boolean falls;
		double top;
		/** Where the mob was last put, to tell when something else moved it: where it stands to begin with, never the world's middle. */
		Vec3 wrotePos;
		Vec3 wroteVel = Vec3.ZERO;

		Limp(Mob mob, RagdollBody body) {
			this.body = body;
			this.lies = LyingTime.wait(body.rig, mob.getRandom().nextFloat());
			this.world = new LevelRagdollWorld(mob.level(), mob);
			this.wrotePos = mob.position();
		}
	}

	private static final Map<Mob, Limp> LIMPS = new WeakHashMap<>();
	/** Mobs already logged as unable to go limp in someone's hands ({@link GrabDebug}): once each, not every tick of the hold. */
	private static final Map<Mob, Boolean> REFUSED_SAID = new WeakHashMap<>();
	/** The game tick each mob that got up may be knocked limp again from. */
	private static final Map<Mob, Long> READY_AT = new WeakHashMap<>();
	/** Whether the ragdolls here run at all (not with Ragdollified Reactions, which does its own). */
	private static boolean running;

	private MobRagdolls() {
	}

	public static void register() {
		if (com.jaymoskitchen.compat.RagdollifiedCompat.reactionsLoaded()) {
			// Ragdollified Reactions does the big hits and heavy blades
			return;
		}
		running = true;
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (!(entity instanceof Mob mob) || blocked || damageTaken <= 0.0F || !mob.isAlive()) {
				return;
			}
			if (isLimp(mob) || !may(mob)) {
				return;
			}
			if (hardLanding(mob, source, damageTaken)) {
				knock(mob, source);
			} else if (!heavyBlowNow(mob) && HeavyHits.heavy(mob, source, baseDamage, damageTaken) && npcFloored(mob, source)) {
				knock(mob, source);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && LIMPS.get(mob) instanceof Limp limp) {
				// a limp mob leaving the level: killed, discarded, its chunk unloaded or changed dimension
				GrabDebug.LOG.info("[grab] server: limp {} unloaded, reason {}, at {}, held {}", GrabDebug.who(mob),
					mob.getRemovalReason(), GrabDebug.at(mob.position()), limp.gripped);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Iterator<Map.Entry<Mob, Limp>> it = LIMPS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<Mob, Limp> e = it.next();
				Mob mob = e.getKey();
				if (mob.isRemoved()) {
					// dead and gone: its corpse took the body (Corpses#deathBody)
					mob.removeAttached(LIMP);
					it.remove();
				} else if (!mob.isAlive()) {
					if (!leavesBody(mob)) {
						// dies as vanilla has it (no corpse here): it isn't left hanging limp through its death
						mob.removeAttached(LIMP);
						it.remove();
					}
					// otherwise killed after its own tick (an arrow, a mob's bite): its corpse takes the body on its next
					// tick, so the body is kept till then, or the corpse would stand back up where it lay
				} else if (!tick(mob, e.getValue())) {
					getUp(mob, e.getValue());
					it.remove();
				}
			}
			land();
		});
	}

	/** Mobs a player's heavy blow is landing on this tick (game time): the blow decides itself whether they go limp. */
	private static final Map<Mob, Long> HEAVY_BLOW = new WeakHashMap<>();

	/**
	 * A player's heavy blow (Kitchen's combat mode, Jaymo's Powers' Combo Clash heavies) is about to land on {@code mob}.
	 * Andy (2026-12-12): "the ragdoll should only happen if you interrupt an enemy heavy attack or hit them during their get
	 * up animation". So the big-hit floor ({@link HeavyHits}) leaves this blow alone: the heavy itself throws it limp in those
	 * two cases ({@link #knockedBack}) and only staggers it otherwise.
	 */
	public static void heavyBlow(Mob mob) {
		HEAVY_BLOW.put(mob, mob.level().getGameTime());
	}

	private static boolean heavyBlowNow(Mob mob) {
		Long at = HEAVY_BLOW.get(mob);
		return at != null && at == mob.level().getGameTime();
	}

	/**
	 * A heavy blow floors an NPC (a body built like a person) only as it does a player (LivingRagdolls): a blast, or a blow
	 * that knocks it back ({@link LivingRagdolls#knocksBack}), and then this often. Andy: "Players are knocked on the
	 * ground far too easily. lower that chance by 80% and require targeted hits to the legs, knockback or explosions",
	 * then "npcs can get the same resilience", then "players 1 in 5, npcs 1 in 2". Animals and other bodies go down on
	 * any heavy blow, as before.
	 */
	public static final float NPC_FLOOR_CHANCE = 0.5F;

	private static boolean npcFloored(Mob mob, DamageSource source) {
		if (!humanoid(mob)) {
			return true;
		}
		return (source.is(DamageTypeTags.IS_EXPLOSION) || LivingRagdolls.knocksBack(mob, source)) && mob.getRandom().nextFloat() < NPC_FLOOR_CHANCE;
	}

	/** Whether {@code entity} is built like a person (its ragdoll is a humanoid's): an NPC, for the floor rules. */
	public static boolean humanoid(LivingEntity entity) {
		EntityDimensions size = entity.getDimensions(Pose.STANDING);
		return RagdollShapes.of(entity.getType(), size.width(), size.height()) == RagdollRig.Shape.HUMANOID;
	}

	/** A fall that hurt this much (or took this share of its health) knocks a mob limp, as it does a player. */
	private static final float HARD_LANDING = 6.0F, HARD_LANDING_SHARE = 0.3F;

	/** Whether {@code source} is a high fall whose damage {@code taken} was hard enough to floor {@code mob}. */
	private static boolean hardLanding(Mob mob, DamageSource source, float taken) {
		return source.is(DamageTypeTags.IS_FALL) && !mob.hasEffect(MobEffects.SLOW_FALLING)
			&& (taken >= HARD_LANDING || taken >= 3.0F && taken >= mob.getMaxHealth() * HARD_LANDING_SHARE);
	}

	/** True while {@code entity} is a mob lying limp (on either side). */
	public static boolean isLimp(Entity entity) {
		return entity instanceof Mob && entity.getAttached(LIMP) != null;
	}

	/** How a mob getting up lay, and until when (game time) it's still more down than up. */
	private record Rose(RagdollBody body, long until) {
	}

	private static final Map<Mob, Rose> ROSE = new WeakHashMap<>();
	/** That share of a rise. */
	private static final double STILL_DOWN = 0.5;

	/** How {@code mob} lay, if it was killed before it was halfway up again (a copy, with the blow in it); else null. */
	private static @Nullable RagdollBody rose(Mob mob) {
		Rose rose = ROSE.get(mob);
		if (rose == null || mob.level().getGameTime() >= rose.until()) {
			return null;
		}
		RagdollBody copy = rose.body().copy();
		takeIn(copy, mob.getDeltaMovement());
		return copy;
	}

	/** The body {@code mob} lies in now if it's limp (a copy, moving as it moves), else null: what its corpse starts as. */
	public static @Nullable RagdollBody body(Entity mob) {
		Limp limp = mob instanceof Mob m ? LIMPS.get(m) : null;
		if (limp == null) {
			return mob instanceof Mob m && !m.isAlive() ? rose(m) : null;
		}
		RagdollBody copy = limp.body.copy();
		// the killing blow's knockback, not yet taken in
		held(mob, limp, copy);
		Vec3 pushed = pushed(mob, limp);
		if (pushed.lengthSqr() > SHOVE_EPSILON * SHOVE_EPSILON) {
			takeIn(copy, pushed);
		}
		return copy;
	}

	/** The body {@code mob} lies in now if it's limp (the live one, not a copy: only to be read), else null. */
	static @Nullable RagdollBody live(Entity mob) {
		Limp limp = mob instanceof Mob m ? LIMPS.get(m) : null;
		return limp == null ? null : limp.body;
	}

	/**
	 * Jaymo's Powers' air combo (AirCombo: a launcher, a juggle, a slam): {@code mob} is thrown limp at this speed
	 * (blocks a tick). Not yet limp, it's knocked limp standing as it stands, if it may be ({@link #may}); already limp,
	 * the throw sets the body's speed. A throw on purpose, so it isn't cut to {@link #MAX_CARRY} and {@link #SHOVE_LIFT}
	 * as a blow's knockback is (Kitchen's LivingRagdolls.knock throws players the same way), and the time it has lain
	 * limp starts again, so it doesn't get up in mid-air. Whether it's limp now (false: Powers throws it itself).
	 */
	public static boolean thrown(Mob mob, double vx, double vy, double vz) {
		if (!running || !mob.isAlive() || !(mob.level() instanceof ServerLevel)) {
			return false;
		}
		Limp limp = LIMPS.get(mob);
		if (limp == null) {
			if (isLimp(mob) || !may(mob)) {
				return false;
			}
			limp = begin(mob);
		}
		limp.kept = false;
		limp.body.setSpeed(vx, vy, vz);
		// a flick at the head the way the throw goes, or any way for one straight up: it turns over as it flies
		RagdollBody body = limp.body;
		int head = switch (body.rig.shape) {
			case HUMANOID -> RagdollRig.HEAD;
			case QUADRUPED -> RagdollRig.SNOUT;
			case BOX, CHAIN -> RagdollRig.TOP_RIGHT;
		};
		double flat = Math.hypot(vx, vz);
		double angle = flat < 0.05 ? mob.getRandom().nextDouble() * Math.PI * 2.0 : Math.atan2(vz, vx);
		body.hit(body.x[head], body.y[head], body.z[head], Math.cos(angle) * THROWN_TUMBLE, 0.0, Math.sin(angle) * THROWN_TUMBLE, TOPPLE_SHARE);
		limp.ticks = 0;
		limp.still = 0;
		write(mob, limp);
		if (vy > 0.05) {
			mob.setOnGround(false);
		}
		send(mob, limp);
		return true;
	}

	/**
	 * {@code mob}, in the air over a real drop ({@link ShovedOff}), goes limp as it falls, and is hurt by the landing for all it
	 * has fallen. {@code carry}: the share of its speed along the ground it keeps. Whether it's limp now.
	 */
	static boolean tumble(Mob mob, double carry) {
		double top = mob.getY() + Math.max(0.0, mob.fallDistance);
		Vec3 going = mob.getDeltaMovement();
		if (!knockedBack(mob, going.x * carry, going.y, going.z * carry) || !(LIMPS.get(mob) instanceof Limp limp)) {
			return false;
		}
		limp.falls = true;
		limp.top = top;
		return true;
	}

	/**
	 * Adjusts the velocity of an already-limp mob in flight (used by Jaymo's Powers' AirFight for apex hang, rising
	 * spacing, enemy-step dip, and plunge drag) without adding another tumble impulse or resetting its limp timer.
	 * Returns true if {@code mob} was limp and updated.
	 */
	public static boolean setSpeed(Mob mob, double vx, double vy, double vz) {
		if (!Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(vz)) {
			return false;
		}
		Limp limp = LIMPS.get(mob);
		if (limp == null || limp.gripped || limp.hovering || !mob.isAlive() || !(mob.level() instanceof ServerLevel)) {
			return false;
		}
		limp.body.setSpeed(vx, vy, vz);
		limp.still = 0;
		double[] v = limp.body.speed();
		mob.setDeltaMovement(v[0], v[1], v[2]);
		if (vy > 0.05) {
			mob.setOnGround(false);
		}
		limp.wroteVel = mob.getDeltaMovement();
		return true;
	}

	/**
	 * {@code mob}, limp, is held to the ground while {@code keep} (Jaymo's Powers' webs: {@code WebDown}) and doesn't get up
	 * however long it has lain; let go, it gets up as ever. Thrown, it comes loose. Whether it's limp.
	 */
	public static boolean keepDown(Mob mob, boolean keep) {
		Limp limp = LIMPS.get(mob);
		if (limp == null) {
			return false;
		}
		if (limp.kept && !keep) {
			// (the time it was held isn't counted against it: pulled off the ground, it flies before it gets up)
			limp.ticks = Math.min(limp.ticks, MIN_LIMP);
		}
		limp.kept = keep;
		return true;
	}

	/**
	 * A heavy blow's knockback (Jaymo's Powers' ComboClashCompat): {@link #thrown}, but one that has only just got up goes
	 * down again too (Andy, 2026-11-30: "they should ragdoll upon knockback"). Whether it's limp now.
	 */
	public static boolean knockedBack(Mob mob, double vx, double vy, double vz) {
		READY_AT.remove(mob);
		return thrown(mob, vx, vy, vz);
	}

	/**
	 * A body limp on the ground or in the air that thrashes (Kingdoms' grave gnawer, Andy 2026-12-11: "it should flail
	 * its arms and ragdoll after a knockdown"): each hand is flung a random way at up to {@code strength} (blocks a
	 * tick), the feet half that, so the limbs flail as it goes. Call it now and then while it's down; it also keeps the
	 * body from counting as settled. Whether it was limp (false: nothing done).
	 */
	public static boolean thrash(Mob mob, double strength) {
		Limp limp = LIMPS.get(mob);
		if (limp == null) {
			return false;
		}
		RagdollBody body = limp.body;
		int[] limbs = switch (body.rig.shape) {
			case HUMANOID -> new int[]{RagdollRig.R_HAND, RagdollRig.L_HAND, RagdollRig.R_FOOT, RagdollRig.L_FOOT};
			case QUADRUPED -> new int[]{RagdollRig.FR_FOOT, RagdollRig.FL_FOOT, RagdollRig.BR_FOOT, RagdollRig.BL_FOOT};
			case BOX, CHAIN -> new int[0];
		};
		for (int i = 0; i < limbs.length; i++) {
			int p = limbs[i];
			if (p >= body.rig.count) {
				continue;
			}
			double k = (i < 2 ? 1.0 : 0.5) * strength * (0.5 + 0.5 * mob.getRandom().nextDouble());
			double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
			double up = mob.getRandom().nextDouble() * 0.8 - 0.2;
			body.hit(body.x[p], body.y[p], body.z[p], Math.cos(angle) * k, up * k, Math.sin(angle) * k, 0.0F);
		}
		limp.still = 0;
		return true;
	}

	/**
	 * Jaymo's Powers' grapple: {@code mob} hangs limp in someone's hands. With {@code both}, its two top torso corners (a
	 * person's shoulders) are in the holder's right hand at {@code (rx, ry, rz)} and left hand at {@code (lx, ly, lz)}
	 * (taken facing the holder, so its right shoulder in their left hand); a beast is held by the scruff of its neck in
	 * the right hand and its back in the left instead; otherwise one hand at {@code (rx, ry, rz)} has it round its middle. Called every tick of the hold: the rest of the body
	 * hangs and swings from the hands, and it doesn't get up while held. Not yet limp, it goes limp standing as it
	 * stands, if it may ({@link #may}). Whether it's held limp now (false: Powers holds it its old way).
	 */
	public static boolean grip(Mob mob, boolean both, double rx, double ry, double rz, double lx, double ly, double lz) {
		if (!running || !mob.isAlive() || !(mob.level() instanceof ServerLevel)) {
			return false;
		}
		Limp limp = LIMPS.get(mob);
		if (limp == null) {
			// allow grabbing even right after getting up (during getup cooldown)
			READY_AT.remove(mob);
			if (isLimp(mob) || !may(mob)) {
				if (!REFUSED_SAID.containsKey(mob)) {
					REFUSED_SAID.put(mob, Boolean.TRUE);
					GrabDebug.LOG.info("[grab] server: {} can't go limp in the hands at {}: marked limp but no body {}, may go limp {}, "
						+ "water {}, downed {}", GrabDebug.who(mob), GrabDebug.at(mob.position()), isLimp(mob), may(mob), mob.isInWater(),
						mob.entityTags().contains(DOWNED_TAG));
				}
				return false;
			}
			limp = begin(mob);
			double hx = both ? (rx + lx) * 0.5 : rx, hy = both ? (ry + ly) * 0.5 : ry, hz = both ? (rz + lz) * 0.5 : rz;
			GrabDebug.LOG.info("[grab] server: {} goes limp in the hands at {}, hands {} and {}, hand middle {} blocks from its feet, "
				+ "rig {}, both hands {}", GrabDebug.who(mob), GrabDebug.at(mob.position()), GrabDebug.at(rx, ry, rz),
				GrabDebug.at(lx, ly, lz), GrabDebug.blocks(mob.position().distanceTo(new Vec3(hx, hy, hz))), limp.body.rig.shape, both);
		} else if (!limp.gripped) {
			// already ragdolling on the ground: wake and pull cleanly into the hands instead of fighting residual slide
			GrabDebug.LOG.info("[grab] server: {} picked up already limp at {}, {} blocks from the hands", GrabDebug.who(mob),
				GrabDebug.at(mob.position()), GrabDebug.blocks(mob.position().distanceTo(new Vec3(both ? (rx + lx) * 0.5 : rx,
				both ? (ry + ly) * 0.5 : ry, both ? (rz + lz) * 0.5 : rz))));
			limp.body.wake();
			limp.body.setSpeed(0.0, 0.0, 0.0);
			double[] mid = limp.body.middle();
			double gx = both ? (rx + lx) * 0.5 : rx;
			double gy = (both ? (ry + ly) * 0.5 : ry) - 0.35;
			double gz = both ? (rz + lz) * 0.5 : rz;
			limp.body.translate((gx - mid[0]) * 0.65, (gy - mid[1]) * 0.65, (gz - mid[2]) * 0.65);
			write(mob, limp);
		}
		limp.gripped = true;
		limp.hovering = false;
		limp.falls = false;
		RagdollBody body = limp.body;
		RagdollRig rig = body.rig;
		if (both && rig.shape == RagdollRig.Shape.QUADRUPED) {
			// (Andy, 2026-12-08) a beast: one hand on the scruff of its neck (the holder's right), one on its back, the two
			// set as far apart as they are on its body so the hold doesn't stretch it; it hangs between them
			double dx = lx - rx, dz = lz - rz;
			double flat = Math.sqrt(dx * dx + dz * dz);
			if (flat < 1.0E-4) {
				dx = 1.0;
				dz = 0.0;
				flat = 1.0;
			}
			dx /= flat;
			dz /= flat;
			double span = Math.abs(rig.restZ[RagdollRig.SNOUT] - rig.restZ[RagdollRig.MIDDLE]);
			double mx = (rx + lx) * 0.5, my = (ry + ly) * 0.5, mz = (rz + lz) * 0.5;
			double drop = rig.restY[RagdollRig.SNOUT] - rig.restY[RagdollRig.MIDDLE];
			body.grip(0, RagdollRig.SNOUT, mx - dx * span * 0.5, my, mz - dz * span * 0.5);
			body.grip(1, RagdollRig.MIDDLE, mx + dx * span * 0.5, my - drop, mz + dz * span * 0.5);
		} else if (both) {
			// facing the holder: its right shoulder is on their left
			body.grip(0, RagdollRig.TOP_RIGHT, lx, ly, lz);
			body.grip(1, RagdollRig.TOP_LEFT, rx, ry, rz);
		} else {
			// (Andy, 2026-12-08) something small is taken one-handed round its middle
			body.grip(0, middle(rig), rx, ry, rz);
			body.gripOne();
		}
		limp.ticks = 0;
		limp.still = 0;
		return true;
	}

	/** {@code mob} goes limp, standing as it stands. */
	private static Limp begin(Mob mob) {
		if (mob.isPassenger()) {
			mob.stopRiding();
		}
		EntityDimensions size = mob.getDimensions(Pose.STANDING);
		RagdollRig rig = RagdollShapes.rig(mob.getType(), size.width(), size.height());
		Limp limp = new Limp(mob, RagdollBody.standing(rig, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot));
		mob.getNavigation().stop();
		mob.setSprinting(false);
		if (mob.isUsingItem()) {
			mob.stopUsingItem();
		}
		GetUp.clear(mob);
		mob.setAttached(LIMP, true);
		LIMPS.put(mob, limp);
		return limp;
	}

	/** How much of its weight a body keeps while a power holds it up: its limbs hang and trail, and drift more than they drop. */
	private static final float HOVER_GRAVITY = 0.022F;
	/** A hold not renewed for this many ticks (its holder gone, however that came about) is over: nothing is left hanging. */
	private static final int HOVER_LAPSES = 3;
	/** The box round the point it's held by that is kept out of blocks (half its width, blocks). */
	private static final double HOVER_ROOM = 0.2;

	/**
	 * Jaymo's Powers' telekinesis (Gravity's Lift, Nadir's Grip): {@code mob} hangs limp in the air from its chest, or from
	 * its neck ({@code throat}), and that point is drawn to {@code (x, y, z)}, no faster than {@code most} (blocks a tick).
	 * Called every tick of the hold. It comes on a spring that is lazier the heavier the body, and dips as its weight is
	 * first taken: both from Vis's Halfblade (its Grasp and Swing), used with permission; the limbs are our own physics.
	 * It isn't drawn through blocks. Whether it hangs limp now (false: Powers moves it its old way).
	 */
	public static boolean hover(Mob mob, boolean throat, double x, double y, double z, double most) {
		if (!running || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		Limp limp = LIMPS.get(mob);
		if (limp == null) {
			READY_AT.remove(mob);
			if (isLimp(mob) || !may(mob)) {
				return false;
			}
			limp = begin(mob);
		} else if (limp.gripped && !limp.hovering) {
			// in somebody's hands
			return false;
		}
		RagdollBody body = limp.body;
		int point = throat ? throat(body.rig) : middle(body.rig);
		if (!limp.hovering) {
			limp.hoverTicks = 0;
			limp.hoverGoing = Vec3.ZERO;
		}
		if (!limp.hovering || limp.hoverPoint != point) {
			// taken hold of where that point is now, never pulled there at once
			limp.hoverAt = new Vec3(body.x[point], body.y[point], body.z[point]);
		}
		limp.hovering = true;
		limp.gripped = true;
		limp.falls = false;
		limp.hoverPoint = point;
		limp.hoverIdle = 0;
		EntityDimensions size = mob.getDimensions(Pose.STANDING);
		double heft = Math.clamp(0.5 * Math.cbrt((double)size.width() * size.width() * size.height()), 0.05, 0.9);
		double since = limp.hoverTicks++ * 0.05 - 0.1;
		double sag = since < 0.0 ? 0.0 : (0.04 + 0.5 * heft * heft) * (0.6 + 0.4 * Math.max(size.width(), size.height())) * 1.6
			* Math.exp(-since / 0.3) * (1.0 - Math.exp(-since / 0.1));
		double quick = 3.0 + 13.0 * Math.pow(1.0 - heft, 2.2), pull = quick * quick, dt = 0.05;
		Vec3 going = limp.hoverGoing.add(new Vec3(x, y - sag, z).subtract(limp.hoverAt).scale(pull * dt))
			.scale(1.0 / (1.0 + dt * 1.7 * quick + dt * dt * pull));
		if (going.length() * dt > most) {
			going = going.scale(most / (going.length() * dt));
		}
		Vec3 step = going.scale(dt);
		Vec3 moved = Entity.collideBoundingBox(mob, step, AABB.ofSize(limp.hoverAt, HOVER_ROOM * 2.0, HOVER_ROOM * 2.0, HOVER_ROOM * 2.0), level, java.util.List.of());
		limp.hoverGoing = moved.scale(1.0 / dt);
		limp.hoverAt = limp.hoverAt.add(moved);
		body.grip(0, point, limp.hoverAt.x, limp.hoverAt.y, limp.hoverAt.z);
		body.gripOne();
		limp.ticks = 0;
		limp.still = 0;
		return true;
	}

	/** Whether {@code mob} is limp in somebody's hold just now, by hand ({@link #grip}) or by a power ({@link #hover}); the server knows. */
	public static boolean held(Entity mob) {
		return mob instanceof Mob m && LIMPS.get(m) instanceof Limp limp && (limp.gripped || limp.hovering);
	}

	/** Whether a power holds {@code mob} up limp just now ({@link #hover}); the server knows. */
	public static boolean hovering(Entity mob) {
		return mob instanceof Mob m && LIMPS.get(m) instanceof Limp limp && limp.hovering;
	}

	/** The power holding {@code mob} up ({@link #hover}) lets go: it falls limp, is hurt by the fall, lies a while and gets up. */
	public static void sink(Mob mob) {
		if (LIMPS.get(mob) instanceof Limp limp && limp.hovering) {
			letGo(mob);
		}
	}

	/**
	 * {@code mob}, held up by a power until now, is itself again at once, not limp: what comes next (a slam, a push, a fall
	 * sideways) moves it upright. One knocked out cold stays limp.
	 */
	public static void stand(Mob mob) {
		Limp limp = LIMPS.get(mob);
		if (limp == null || !limp.hovering && !limp.falls) {
			return;
		}
		if (mob.entityTags().contains(KNOCKED_TAG)) {
			sink(mob);
			return;
		}
		LIMPS.remove(mob);
		mob.removeAttached(LIMP);
		double[] m = limp.body.middle();
		Vec3 at = clear(mob, m[0], limp.body.bottom(), m[2], standY(mob, limp.body, m[0], m[2]));
		mob.setPos(at.x, at.y, at.z);
		mob.setYBodyRot(limp.body.yaw());
		mob.setDeltaMovement(Vec3.ZERO);
	}

	/** Where a body is held by the throat: a person's neck, a beast's scruff, the top of anything else. */
	private static int throat(RagdollRig rig) {
		return switch (rig.shape) {
			case HUMANOID -> RagdollRig.NECK;
			case QUADRUPED -> RagdollRig.SNOUT;
			case BOX, CHAIN -> RagdollRig.TOP_RIGHT;
		};
	}

	/** Bodies dropped by a power that struck the ground this tick, and how far they fell: hurt once every body has been stepped. */
	private static final Map<Mob, Double> LANDED = new java.util.LinkedHashMap<>();

	/** A body still going down faster than this (blocks a tick) hasn't landed yet, whatever part of it touches something. */
	private static final double DROPPING = 0.15;

	/** Watches a body that falls ({@link Limp#falls}) for the ground. */
	private static void watchFall(Mob mob, Limp limp) {
		if (!limp.falls || limp.gripped) {
			return;
		}
		if (!limp.body.landed() || limp.body.speed()[1] < -DROPPING) {
			// (or touching something on its way down: feet still on the edge it goes over, a wall it scrapes along)
			limp.top = Math.max(limp.top, mob.getY());
			return;
		}
		double fell = limp.top - mob.getY();
		// (laid over an edge with its head hanging down, it hasn't come down by more than its trunk has)
		limp.top = Math.min(limp.top, Math.max(mob.getY(), limp.body.torsoBottom()));
		if (fell > 1.0) {
			LANDED.put(mob, fell);
		}
	}

	/** The landings: as a fall onto that block is for anything (a hay bale softens it, a slime block takes it). */
	private static void land() {
		if (LANDED.isEmpty()) {
			return;
		}
		Map<Mob, Double> landed = new java.util.LinkedHashMap<>(LANDED);
		LANDED.clear();
		landed.forEach((mob, fell) -> {
			if (mob.isAlive() && !mob.isRemoved()) {
				net.minecraft.core.BlockPos under = net.minecraft.core.BlockPos.containing(mob.getX(), mob.getY() - 0.2, mob.getZ());
				net.minecraft.world.level.block.state.BlockState on = mob.level().getBlockState(under);
				if (on.isAir()) {
					mob.causeFallDamage(fell, 1.0F, mob.damageSources().fall());
				} else {
					on.getBlock().fallOn(mob.level(), on, under, mob, fell);
				}
			}
		});
	}

	/** Where a one-handed grab takes hold: the middle of the body (a person's chest, a beast's or block's middle). */
	private static int middle(RagdollRig rig) {
		return switch (rig.shape) {
			case HUMANOID -> RagdollRig.CHEST;
			case QUADRUPED -> RagdollRig.MIDDLE;
			case BOX -> RagdollRig.BOX_MIDDLE;
			case CHAIN -> Math.min(rig.count - 1, RagdollRig.CHAIN_FIRST + (rig.count - RagdollRig.CHAIN_FIRST) / 2);
		};
	}

	/** Jaymo's Powers' grapple lets go of {@code mob}: it drops and lies as a blow would have left it, then gets up. */
	public static void letGo(Mob mob) {
		Limp limp = LIMPS.get(mob);
		if (limp != null) {
			if (limp.hovering) {
				limp.hovering = false;
				limp.falls = true;
				limp.top = mob.getY();
			}
			limp.gripped = false;
			limp.body.release();
			limp.body.wake();
		}
	}

	/** Whether {@code mob}, dying, will be swapped for a corpse that takes its body (as LivingEntityMixin decides). */
	private static boolean leavesBody(Mob mob) {
		return com.jaymoskitchen.corpse.Corpses.leavesCorpse(mob) && !com.jaymoskitchen.corpse.Corpses.inNoCorpseZone(mob)
			&& !com.jaymoskitchen.corpse.SnowMelt.melts(mob);
	}

	/** Whether {@code mob} can be knocked limp at all just now. */
	private static boolean may(Mob mob) {
		return may(mob, false);
	}

	private static boolean may(Mob mob, boolean knockedOut) {
		if (mob.isNoAi() || mob.isVehicle() || mob.isInWater() || mob.isInLava() || mob.isSpectator()) {
			return false;
		}
		if (mob.getType().builtInRegistryHolder().is(ConventionalEntityTypeTags.BOSSES)) {
			return false;
		}
		if ((!knockedOut && mob.entityTags().contains(DOWNED_TAG)) || mob.entityTags().contains(FINISHING_TAG)) {
			return false;
		}
		EntityDimensions size = mob.getDimensions(Pose.STANDING);
		if (size.width() > MAX_SIZE || size.height() > MAX_SIZE) {
			return false;
		}
		if (knockedOut) {
			return true;
		}
		Long ready = READY_AT.get(mob);
		return ready == null || mob.level().getGameTime() >= ready;
	}

	/**
	 * Floors {@code mob} as an unconscious ragdoll (Jaymo's Powers' knockout): stays limp until its
	 * {@link #KNOCKED_TAG} is cleared, even though it is also downed. Toppled away from {@code from} (null: any way).
	 */
	public static boolean knockOut(Mob mob, @Nullable Vec3 from) {
		if (!running || !mob.isAlive() || isLimp(mob) || !may(mob, true)) {
			return false;
		}
		READY_AT.remove(mob);
		knock(mob, from);
		return true;
	}

	/**
	 * Floors {@code mob} from a grapple (Jaymo's Powers' takedown): limp as a blow would leave it, toppled away from
	 * {@code from} (null: any way). False if it can't be knocked limp just now.
	 */
	public static boolean floor(Mob mob, @Nullable Vec3 from) {
		if (!mob.isAlive() || isLimp(mob) || !may(mob)) {
			return false;
		}
		knock(mob, from);
		return true;
	}

	private static void knock(Mob mob, DamageSource source) {
		knock(mob, source.getSourcePosition());
	}

	/** Knocks {@code mob} limp: standing as it stood, toppled away from {@code from}, carried on by its knockback. */
	private static void knock(Mob mob, @Nullable Vec3 from) {
		if (mob.isPassenger()) {
			mob.stopRiding();
		}
		EntityDimensions size = mob.getDimensions(Pose.STANDING);
		RagdollRig rig = RagdollShapes.rig(mob.getType(), size.width(), size.height());
		// a mob already sunk into a block (stood up inside the floor before the get-up floor fix, or pushed into a step) is fallen from
		// where it would stand clear: a body begun inside the ground sinks right under it (Andy's Dec 11 clip)
		Vec3 start = clear(mob, mob.getX(), mob.getY(), mob.getZ(), standY(mob, mob.getX(), mob.getY(), mob.getZ()));
		// (already brought down lying, by another mod's tag on it: limp just as it lies, with nothing to topple it)
		RagdollBody lain = com.jaymoskitchen.corpse.Corpses.lyingFrom(mob, rig);
		RagdollBody body = lain != null ? lain : RagdollBody.standing(rig, start.x, start.y, start.z, mob.yBodyRot);
		double dx = from == null ? 0.0 : mob.getX() - from.x, dz = from == null ? 0.0 : mob.getZ() - from.z;
		double flat = Math.hypot(dx, dz);
		double fx = 0.0, fz = 0.0;
		if (flat >= 1.0E-4) {
			fx = dx / flat * HIT_FLING;
			fz = dz / flat * HIT_FLING;
		} else {
			double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
			fx = Math.cos(angle) * HIT_FLING;
			fz = Math.sin(angle) * HIT_FLING;
		}
		Vec3 v = flatCap(mob.getDeltaMovement().multiply(KNOCK_CARRY, 1.0, KNOCK_CARRY));
		double vx = fx + v.x, vy = HIT_LIFT + Math.max(0.0, Math.min(v.y, HIT_LIFT)), vz = fz + v.z;
		if (lain == null) {
			body.setSpeed(vx, vy, vz);
			int head = switch (rig.shape) {
				case HUMANOID -> RagdollRig.HEAD;
				case QUADRUPED -> RagdollRig.SNOUT;
				case BOX, CHAIN -> RagdollRig.TOP_RIGHT;
			};
			body.hit(body.x[head], body.y[head], body.z[head], vx * TOPPLE, 0.0, vz * TOPPLE, TOPPLE_SHARE);
		}
		Limp limp = new Limp(mob, body);
		mob.getNavigation().stop();
		mob.setSprinting(false);
		if (mob.isUsingItem()) {
			mob.stopUsingItem();
		}
		GetUp.clear(mob);
		mob.setAttached(LIMP, true);
		LIMPS.put(mob, limp);
		write(mob, limp);
		send(mob, limp);
	}

	/** One tick limp: take in what shoved it, step the body, put the mob where it lies. False once it gets up. */
	private static boolean tick(Mob mob, Limp limp) {
		if (!(mob.level() instanceof ServerLevel)) {
			return false;
		}
		boolean knockedOut = mob.entityTags().contains(KNOCKED_TAG);
		if ((!knockedOut && mob.entityTags().contains(DOWNED_TAG)) || mob.entityTags().contains(FINISHING_TAG) || mob.isInWater()
			|| mob.isInLava() || mob.isPassenger()) {
			// downed (Powers draws it lying its own way unless knocked out), in water, or picked up: let go of the ragdoll
			if (limp.gripped) {
				GrabDebug.LOG.info("[grab] server: held {} lets go of its ragdoll at {}: downed {}, finishing {}, water {}, lava {}, "
					+ "riding {}", GrabDebug.who(mob), GrabDebug.at(mob.position()), mob.entityTags().contains(DOWNED_TAG),
					mob.entityTags().contains(FINISHING_TAG), mob.isInWater(), mob.isInLava(), mob.isPassenger());
			}
			return false;
		}
		if (limp.hovering && ++limp.hoverIdle > HOVER_LAPSES) {
			letGo(mob);
		}
		RagdollBody body = limp.body;
		Vec3 moved = mob.position().subtract(limp.wrotePos);
		if (!limp.gripped && moved.lengthSqr() > LET_GO_DISTANCE * LET_GO_DISTANCE) {
			return false;
		}
		held(mob, limp, body);
		Vec3 pushed = pushed(mob, limp);
		if (pushed.lengthSqr() > SHOVE_EPSILON * SHOVE_EPSILON) {
			// a blow while it's down (its knockback), a blast, a power's push
			takeIn(body, pushed);
		}
		if (moved.lengthSqr() > SHOVE_EPSILON * SHOVE_EPSILON) {
			body.translate(moved.x, moved.y, moved.z);
			body.wake();
		}
		body.step(limp.world, mob.isNoGravity() ? 0.0F : limp.hovering ? HOVER_GRAVITY : RagdollBody.GRAVITY);
		if (!body.sane()) {
			GrabDebug.LOG.info("[grab] server: {} ragdoll body broke (points not finite) at {}, held {}", GrabDebug.who(mob),
				GrabDebug.at(mob.position()), limp.gripped);
			return false;
		}
		limp.ticks++;
		double fastest = 0.0, goesX = 0.0, goesY = 0.0, goesZ = 0.0;
		for (int i = 0; i < body.rig.count; i++) {
			double ddx = body.x[i] - body.px[i], ddy = body.y[i] - body.py[i], ddz = body.z[i] - body.pz[i];
			fastest = Math.max(fastest, Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz));
			goesX += ddx;
			goesY += ddy;
			goesZ += ddz;
		}
		double rests = LyingTime.REST * body.rig.count;
		limp.still = LyingTime.still(body.rig, limp.still, goesX * goesX + goesY * goesY + goesZ * goesZ > rests * rests);
		boolean asleep = body.asleep();
		write(mob, limp);
		watchFall(mob, limp);
		limp.sinceSent++;
		if (!asleep || !limp.wasAsleep || limp.sinceSent >= RESEND_EVERY) {
			send(mob, limp);
		}
		limp.wasAsleep = asleep;
		if (knockedOut || limp.kept) {
			return true;
		}
		boolean settled = limp.still >= limp.lies && fastest < LyingTime.STIRS;
		// (Vanilla+ executions) one being finished stays down till it's over (Kitchen's own finishers: off with Powers)
		return limp.gripped || com.jaymoskitchen.pw.core.finisher.Finishers.targeted(mob)
			|| (limp.ticks < MAX_LIMP && !(limp.ticks >= MIN_LIMP && settled));
	}

	/**
	 * Puts the mob where the body lies, at rest (its own walking is held while it's limp: LimpMobMixin): under its middle,
	 * on what its torso lies on ({@link #standY}).
	 */
	private static void write(Mob mob, Limp limp) {
		double[] m = limp.body.middle();
		Vec3 before = mob.position();
		mob.setPos(m[0], standY(mob, limp.body, m[0], m[2]), m[2]);
		double jumped = before.distanceTo(mob.position());
		if (limp.gripped && jumped > GrabDebug.JUMP) {
			GrabDebug.LOG.info("[grab] server: held {} jumped {} blocks in a tick, {} to {} (body middle {}, bottom {}, asleep {})",
				GrabDebug.who(mob), GrabDebug.blocks(jumped), GrabDebug.at(before), GrabDebug.at(mob.position()),
				GrabDebug.at(m[0], m[1], m[2]), GrabDebug.blocks(limp.body.bottom()), limp.body.asleep());
		}
		double[] v = limp.body.speed();
		mob.setDeltaMovement(v[0], v[1], v[2]);
		mob.setOnGround(limp.body.landed());
		mob.fallDistance = 0.0;
		limp.wrotePos = mob.position();
		limp.wroteVel = mob.getDeltaMovement();
	}

	/** What something outside did to {@code mob}'s speed since it was last written. */
	private static Vec3 pushed(Entity mob, Limp limp) {
		Vec3 now = mob.getDeltaMovement(), wrote = limp.wroteVel;
		return new Vec3(now.x == 0.0 ? 0.0 : now.x - wrote.x, shoved(now.y, wrote.y), now.z == 0.0 ? 0.0 : now.z - wrote.z);
	}

	/**
	 * Something stopped {@code mob} dead along the ground since its speed was last written (Jaymo's Powers' webs, every tick): that
	 * holds {@code body} back and isn't a shove. Taken for one, it kept a body in a web awake and creeping down stairs.
	 */
	private static void held(Entity mob, Limp limp, RagdollBody body) {
		Vec3 now = mob.getDeltaMovement(), wrote = limp.wroteVel;
		double x = now.x == 0.0 ? -shoved(0.0, wrote.x) : 0.0, z = now.z == 0.0 ? -shoved(0.0, wrote.z) : 0.0;
		if (x != 0.0 || z != 0.0) {
			body.brake(x, z);
		}
	}

	/**
	 * How much something outside changed one part of the speed: nothing, if the game only dropped one too small to keep (LivingEntity.aiStep,
	 * every tick). Taken for a shove, that kept a body awake and creeping.
	 */
	static double shoved(double now, double wrote) {
		return now == 0.0 && Math.abs(wrote) < DROPPED ? 0.0 : now - wrote;
	}

	/**
	 * A shove from outside, as a body down takes it: the share {@link #KNOCK_CARRY} of it along the ground, and none of
	 * the hop the game gives every knockback past {@link #SHOVE_LIFT} (Andy: "fall where you stand or a bit further").
	 */
	private static void takeIn(RagdollBody body, Vec3 pushed) {
		Vec3 push = flatCap(pushed.multiply(KNOCK_CARRY, 1.0, KNOCK_CARRY));
		body.shove(push.x, Math.min(push.y, SHOVE_LIFT), push.z);
	}

	/** {@code v} with its speed along the ground cut to {@link #MAX_CARRY}. */
	private static Vec3 flatCap(Vec3 v) {
		double flat = Math.hypot(v.x, v.z);
		return flat > MAX_CARRY ? new Vec3(v.x * MAX_CARRY / flat, v.y, v.z * MAX_CARRY / flat) : v;
	}

	private static void send(Mob mob, Limp limp) {
		limp.sinceSent = 0;
		RagdollNet.sendAround(mob, RagdollSnapshot.of(limp.body), null);
	}

	/**
	 * Gets up where the body lies, facing the way its head points: not at once, but heavily, over GetUp's rise (rolled
	 * over first if it lies on its back), held still while it does.
	 */
	private static void getUp(Mob mob, Limp limp) {
		mob.removeAttached(LIMP);
		if (mob.isAlive()) {
			double[] m = limp.body.middle();
			float yaw = limp.body.yaw();
			Vec3 stand = clear(mob, m[0], limp.body.bottom(), m[2], standY(mob, limp.body, m[0], m[2]));
			mob.snapTo(stand.x, stand.y, stand.z, yaw, mob.getXRot());
			mob.setYBodyRot(yaw);
			mob.setYHeadRot(yaw);
			mob.setDeltaMovement(Vec3.ZERO);
			READY_AT.put(mob, mob.level().getGameTime() + GETUP_COOLDOWN);
			if (GetUp.start(mob, faceUp(limp.body), yaw)) {
				GetUp.Rise rise = GetUp.of(mob);
				if (rise != null) {
					ROSE.put(mob, new Rose(limp.body.copy(), rise.start() + Math.round(rise.ticks() * STILL_DOWN)));
				}
			}
		}
	}

	/** How far over its torso's underside a body's feet may be lifted onto what it lies on (blocks: about a step). */
	private static final double STAND_LIFT = 0.6;

	/**
	 * Where the mob's feet go for a body lying at {@code x, z} (its middle): on top of the ground it lies on, found from
	 * its lowest point up to a step over its torso's underside (RagdollBody#torsoBottom).
	 * Andy (Vanilla+, 2026-12-11): "enemies clip through the floor on getup". The solid parts rest a hair into the floor
	 * (the physics lets a contact sink a few thousandths), and a mob stood with its feet even a hair inside a block
	 * falls straight through it once its own gravity is back: the game only stops a body falling onto a block top it's
	 * above. So the feet are raised onto the top of any block its standing box sinks into.
	 * Measured up from the torso, not the lowest limb: thrown onto a step, a body can lie on top with its legs hanging
	 * down the side, and from its feet the step's top is more than a step up; the mob then stood (and got up) at the
	 * foot of the step, its hitbox apart from the body lying on top and its rise drawn into the step's side. A wall it
	 * merely lies beside is still left alone: its top is out of reach of a torso lying on the ground.
	 */
	static double standY(Mob mob, RagdollBody body, double x, double z) {
		double half = mob.getDimensions(Pose.STANDING).width() / 2.0 - 1.0E-3;
		double low = body.bottom(), reach = body.torsoBottom() + STAND_LIFT;
		AABB feet = new AABB(x - half, low, z - half, x + half, reach, z + half);
		double top = low;
		for (VoxelShape shape : mob.level().getBlockCollisions(mob, feet)) {
			if (!shape.isEmpty()) {
				double max = shape.max(Direction.Axis.Y);
				if (max <= reach) {
					top = Math.max(top, max);
				}
			}
		}
		return top;
	}

	/** How far a body sunk deeper into a block is lifted onto its top (blocks: a step and a bit, e.g. a slab on a block). */
	private static final double CLIMB_OUT = 1.25;
	/** How far a body is slid along the ground to stand clear of a block it lies against (blocks), when lifting won't do. */
	private static final double[] SLIDE = {0.35, 0.7};

	/**
	 * Where {@code mob} stands clear of every block, from {@code x, z} with its lowest point at {@code y}: at
	 * {@code lifted}, the feet already lifted out of the floor ({@link #standY}); else, still inside a block, lifted onto
	 * its top (no more than {@link #CLIMB_OUT} over {@code y}); else slid a little along the ground to the nearest clear
	 * spot. Andy's Dec 11 clip also had a husk thrown half into a one-block step stand up half inside it. Where nothing
	 * near is clear, {@code lifted}.
	 */
	static Vec3 clear(Mob mob, double x, double y, double z, double lifted) {
		if (free(mob, x, lifted, z)) {
			return new Vec3(x, lifted, z);
		}
		double half = mob.getDimensions(Pose.STANDING).width() / 2.0 - 1.0E-3;
		AABB deep = new AABB(x - half, y, z - half, x + half, y + CLIMB_OUT, z + half);
		double top = lifted;
		for (VoxelShape shape : mob.level().getBlockCollisions(mob, deep)) {
			if (!shape.isEmpty()) {
				double max = shape.max(Direction.Axis.Y);
				if (max <= y + CLIMB_OUT) {
					top = Math.max(top, max);
				}
			}
		}
		if (top > lifted && free(mob, x, top, z)) {
			return new Vec3(x, top, z);
		}
		for (double d : SLIDE) {
			for (int i = 0; i < 8; i++) {
				double a = i * Math.PI / 4.0;
				double nx = x + Math.cos(a) * d, nz = z + Math.sin(a) * d;
				double ny = standY(mob, nx, y, nz);
				if (free(mob, nx, ny, nz)) {
					return new Vec3(nx, ny, nz);
				}
			}
		}
		return new Vec3(x, lifted, z);
	}

	/** Whether {@code mob} standing with its feet at {@code x, y, z} is inside no block. */
	private static boolean free(Mob mob, double x, double y, double z) {
		return mob.level().noCollision(mob, mob.getDimensions(Pose.STANDING).makeBoundingBox(new Vec3(x, y, z)).deflate(1.0E-4));
	}

	/**
	 * Where the feet go for a mob standing at {@code x, z} with its feet at {@code y}, where there's no body lying yet (the
	 * start of a knockdown) or for a spot it's slid to ({@link #clear}): on top of any block its standing box sinks into,
	 * no more than {@link #STAND_LIFT} up.
	 */
	static double standY(Mob mob, double x, double y, double z) {
		double half = mob.getDimensions(Pose.STANDING).width() / 2.0 - 1.0E-3;
		AABB feet = new AABB(x - half, y, z - half, x + half, y + STAND_LIFT, z + half);
		double top = y;
		for (VoxelShape shape : mob.level().getBlockCollisions(mob, feet)) {
			if (!shape.isEmpty()) {
				double max = shape.max(Direction.Axis.Y);
				if (max <= y + STAND_LIFT) {
					top = Math.max(top, max);
				}
			}
		}
		return top;
	}

	/**
	 * Whether a body lies face up: a person's chest (the torso's forward) turned to the sky; anything else, its right side
	 * up (as it's drawn lying on its side, RagdollRig#sideUp).
	 */
	public static boolean faceUp(RagdollBody body) {
		float[] f = body.frame();
		if (body.rig.shape == RagdollRig.Shape.HUMANOID) {
			return f[7] > 0.0F;
		}
		return f[1] >= 0.0F;
	}
}
