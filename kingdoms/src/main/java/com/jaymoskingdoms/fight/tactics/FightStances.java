package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.bosses.Duellists;
import com.jaymoskingdoms.fight.pathing.NpcPace;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a person holds themselves in a fight, by how far off the foe is. Andy (2026-12-08): the fighter "walking very slow
 * with the same idle pose ... should swap between a few so they dont look so robotic and they should drop the stance to
 * walk or run to close distance", and on the pick page (c1 to c7): the stance only within the weapon's reach and two
 * blocks more ({@link #NEAR_SPARE}); the guard down while it closes and up again in reach or when the foe swings
 * ({@link #guardNear}, {@link MobShields#guard}); the reckless run straight in ({@link #runFrom}), the careful slow at the
 * edge of reach and circle in stance ({@link #EDGE_SPARE}); a tired fighter steps back, lowers its weapon and gets its
 * breath, an opening ({@link #BREATHER_SHARE}). People only (guards, bandits, camp folk, illagers, townsfolk, who
 * {@link NpcPace#humanoid} counts), never zombies or skeletons.
 * <p>
 * The client reads {@link #STANCE}: in the near band its {@code NpcStances} turns between a few stances, out of it the
 * stance is let go and the old carry ({@code ArmedPose}: the blade low at a walk, trailing at a run) shows instead.
 */
public final class FightStances {
	/** Synced to everyone, not saved: {@link #FAR} (absent), {@link #NEAR} or {@link #BREATHER}. */
	public static final AttachmentType<Integer> STANCE = AttachmentRegistry.create(JaymosKingdoms.id("fight_stance"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int FAR = 0, NEAR = 1, BREATHER = 2;

	/** The stance is taken within the weapon's reach and this much more, and let go past this much more again. */
	static final double NEAR_SPARE = 2.0, LEAVE_SPARE = 0.75;
	/** The guard goes up within reach and this much more, or this much more while the foe swings. */
	static final double GUARD_SPARE = 0.5, SWING_SPARE = 3.0;
	/** The careful wait at the edge: from reach to reach and this much more, for this long (ticks), then a while before another. */
	static final double EDGE_SPARE = 1.25;
	static final int EDGE_MIN = 30, EDGE_MAX = 60, EDGE_AGAIN_MIN = 60, EDGE_AGAIN_MAX = 100;
	/** Its pace while it waits at the edge or gets its breath (a share taken off its speed), and its sideways step at the edge. */
	static final double EDGE_SLOW = -0.45, BREATHER_SLOW = -0.6, EDGE_PUSH = 0.035;
	/** A breather: below this share of its wind (or winded), for this long (ticks), and not again for this long. */
	static final float BREATHER_SHARE = 0.2F;
	static final int BREATHER_MIN = 40, BREATHER_MAX = 60, BREATHER_AGAIN = 200;
	/** The step back into it. */
	static final double BREATHER_BACK = 0.34, BREATHER_UP = 0.08;
	/** Looked at every this many ticks. */
	static final int STEP = 2;

	private static final Identifier SLOW_ID = JaymosKingdoms.id("fight_stance_slow");

	private static final class State {
		boolean near, edging;
		long breatherUntil, nextBreather, edgeUntil, nextEdge;
		double side = 1.0;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private FightStances() {
	}

	public static void register() {
		FightSkill.register();
		NpcGuardLines.register();
		NpcSides.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** Who takes these stances: people, not the walking dead. */
	public static boolean person(Entity e) {
		return NpcPace.humanoid(e);
	}

	/** Whether {@code mob} is getting its breath back (its blows and guard wait). */
	public static boolean breathing(Mob mob) {
		State s = STATES.get(mob);
		return s != null && mob.level().getGameTime() < s.breatherUntil;
	}

	/** Whether {@code mob} is going round the edge of its reach before it comes in. */
	public static boolean edging(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.edging;
	}

	/** Whether {@code mob} stands in its stance: its foe within reach and {@link #NEAR_SPARE}. */
	static boolean near(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.near;
	}

	/**
	 * (c4) Whether a person's guard may go up against {@code foe}: in reach of its blow (and a little), or the foe swinging
	 * within reach and {@link #SWING_SPARE}. Closing in, it stays down.
	 */
	static boolean guardNear(Mob mob, LivingEntity foe) {
		double gap = MobCombat.gap(mob, foe);
		double reach = Blows.hitReach(mob);
		if (gap <= reach + GUARD_SPARE) {
			return true;
		}
		boolean swings = foe.isSwinging() || foe instanceof Mob other && MobCombat.swinging(other);
		return swings && gap <= reach + SWING_SPARE;
	}

	/** (c3, c5) How far off (the gap to its foe) a person still runs: the reckless all the way into reach, others to the stance. */
	static double runFrom(Mob mob) {
		double reach = Blows.hitReach(mob);
		return Duellists.reckless(mob) ? reach : reach + NEAR_SPARE;
	}

	/** Every tick of a mob's AI ({@code NpcStaminaMixin}); looked at every {@link #STEP}. */
	public static void aiStep(Mob mob) {
		if ((mob.tickCount + mob.getId()) % STEP != 0 || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (!person(mob)) {
			return;
		}
		FightSkill.aiStep(mob);
		LivingEntity foe = Rulers.target(mob);
		State s = STATES.get(mob);
		if (foe == null || !foe.isAlive() || foe.level() != level || mob.isPassenger() || Downed.isDowned(mob) || Captives.bound(mob)
			|| mob.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem)) {
			if (s != null) {
				clear(mob);
			}
			NpcGrip.aiStep(mob, false);
			return;
		}
		NpcGrip.aiStep(mob, true);
		if (s == null) {
			s = new State();
			STATES.put(mob, s);
		}
		long now = level.getGameTime();
		double gap = MobCombat.gap(mob, foe);
		double reach = Blows.hitReach(mob);
		s.near = s.near ? gap <= reach + NEAR_SPARE + LEAVE_SPARE : gap <= reach + NEAR_SPARE;

		boolean breathing = now < s.breatherUntil;
		if (breathing && mob.hurtTime > 0 && mob.hurtTime >= mob.hurtDuration - STEP) {
			// (the opening was taken: the blow brings the weapon back up)
			s.breatherUntil = now;
			breathing = false;
		}
		// (FightSkill) the breather is a trained fighter's: a green one keeps swinging, winded or not
		if (!breathing && s.near && now >= s.nextBreather && NpcStamina.runner(mob) && FightSkill.atLeast(mob, FightSkill.TRAINED)
			&& (NpcStamina.winded(mob) || NpcStamina.share(mob) < BREATHER_SHARE) && !MobCombat.swinging(mob)) {
			breathing = startBreather(level, mob, foe, s, now);
		}
		boolean edging = false;
		if (!breathing && s.near && Duellists.careful(mob) && !Duellists.reckless(mob) && !MobCombat.swinging(mob)) {
			if (now < s.edgeUntil) {
				edging = gap > reach - 0.5;
			} else if (now >= s.nextEdge && gap > reach && gap <= reach + EDGE_SPARE) {
				s.edgeUntil = now + EDGE_MIN + mob.getRandom().nextInt(EDGE_MAX - EDGE_MIN + 1);
				s.nextEdge = s.edgeUntil + EDGE_AGAIN_MIN + mob.getRandom().nextInt(EDGE_AGAIN_MAX - EDGE_AGAIN_MIN + 1);
				s.side = mob.getRandom().nextBoolean() ? 1.0 : -1.0;
				edging = true;
			}
		}
		s.edging = edging;
		if (breathing) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			MobShields.drop(mob);
			// (Andy's pick a5, 2026-12-17) getting its breath its guard is down: every line open, a step at a time
			PowersCompat.openAll(mob, STEP + 2);
		} else if (edging) {
			// (the careful: round the edge of its reach in stance, then in)
			Vec3 to = Duellists.flat(foe.position().subtract(mob.position()));
			if (to != null && mob.onGround()) {
				Vec3 across = new Vec3(-to.z, 0.0, to.x).scale(s.side);
				if (!Duellists.footing(level, mob, across, 1.0)) {
					s.side = -s.side;
					across = across.scale(-1.0);
				}
				if (Duellists.footing(level, mob, across, 1.0)) {
					mob.setDeltaMovement(mob.getDeltaMovement().add(across.scale(EDGE_PUSH)));
				}
			}
			mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		}
		slow(mob, breathing ? BREATHER_SLOW : edging ? EDGE_SLOW : 0.0);
		show(mob, breathing ? BREATHER : s.near ? NEAR : FAR);
		// (Andy's picks g1-g3, 2026-12-17) its guard held high, in the middle or low (NpcGuardLines)
		NpcGuardLines.aiStep(mob, foe, now);
	}

	/** (c6) Steps back, lowers its weapon and breathes: true if it could. */
	private static boolean startBreather(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		s.breatherUntil = now + BREATHER_MIN + mob.getRandom().nextInt(BREATHER_MAX - BREATHER_MIN + 1);
		s.nextBreather = s.breatherUntil + BREATHER_AGAIN;
		s.edgeUntil = 0;
		MobShields.drop(mob);
		mob.getNavigation().stop();
		Vec3 away = Duellists.flat(mob.position().subtract(foe.position()));
		if (away != null && mob.onGround() && Duellists.footing(level, mob, away, 1.4)) {
			mob.setDeltaMovement(away.scale(BREATHER_BACK).add(0.0, BREATHER_UP, 0.0));
			mob.syncVelocity = true;
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_BREATH, mob.getSoundSource(), 0.6F,
			mob.isBaby() ? 1.4F : 0.85F + mob.getRandom().nextFloat() * 0.15F);
		return true;
	}

	private static void clear(Mob mob) {
		STATES.remove(mob);
		NpcGuardLines.clear(mob);
		slow(mob, 0.0);
		show(mob, FAR);
	}

	private static void slow(Mob mob, double share) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (share != 0.0) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW_ID, share, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (speed.hasModifier(SLOW_ID)) {
			speed.removeModifier(SLOW_ID);
		}
	}

	private static void show(Mob mob, int stance) {
		Integer now = mob.getAttached(STANCE);
		if (stance == FAR) {
			if (now != null) {
				mob.removeAttached(STANCE);
			}
		} else if (now == null || now != stance) {
			mob.setAttached(STANCE, stance);
		}
	}

	/** The stance shown for {@code entity} (the client reads it): {@link #FAR}, {@link #NEAR} or {@link #BREATHER}. */
	public static int shown(@Nullable Entity entity) {
		Integer stance = entity == null ? null : entity.getAttached(STANCE);
		return stance == null ? FAR : stance;
	}
}
