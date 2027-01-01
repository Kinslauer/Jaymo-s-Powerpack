package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Yank lead (B held), the parts that aren't the pull itself ({@code WebPower.tickTether}): what Yank catches, which
 * of a catch's own doings break the lead, and how a creature or player on it gets up terrain.
 * <ul>
 * <li><b>Aim:</b> Yank catches what's right under the crosshair, or else, like a swing web, the creature nearest the
 * crosshair's line within {@link #AIM_MAGNET} blocks (less its own size), in sight, in reach. A moving enemy no longer
 * has to be hit dead centre, and a near miss no longer strings a webline behind it.</li>
 * <li><b>Enemies stay on:</b> a mob's own attacks and arm swings don't snap the lead (a caught <i>player</i> still
 * breaks free by fighting it, as before). (0.19.71, Andy: "any flammable means flammable") anything alight burns it
 * through, the undead burning in daylight too, as do fire and lava along the line. A mob knocked past the break length only snaps it if it stays there for
 * {@link #MOB_SNAP_TICKS} ticks.</li>
 * <li><b>Up terrain:</b> while held, its step height is raised by {@link #STEP_BOOST} (so a full block steps up like a
 * slab, for a mob's walk and a player's own client alike); pulled at a taller face (up to {@link #CLIMB_HEIGHT}) with
 * room above it, it's hauled up the face at {@link #CLIMB_SPEED} and pushed over the top.</li>
 * </ul>
 */
public final class WebLead {
	// ===== the knobs ================================================================================================
	/** Yank's aim: how close to the crosshair's line (blocks, less half the creature's size) still catches it. */
	static final double AIM_MAGNET = 1.5;
	/** A mob knocked past the lead's break length snaps it only after this many ticks there in a row. */
	static final int MOB_SNAP_TICKS = 8;
	/** Held on the lead: added step height (a player's and a mob's own is 0.6, so 1.25 in all: a full block). */
	static final double STEP_BOOST = 0.65;
	/**
	 * Pulled at a face taller than its step (up to {@code CLIMB_HEIGHT} blocks) with room above it, the lead hauls it up
	 * at {@code CLIMB_SPEED} blocks/tick, pressed {@code CLIMB_HUG} blocks/tick into the face so it keeps hold, and
	 * shoved {@code CLIMB_OVER} over the lip as it clears. Only when the pull's level share is at least
	 * {@code CLIMB_MIN_FLAT} (a pull straight up already lifts it). The face is looked for {@code PROBE} blocks ahead.
	 */
	static final double CLIMB_HEIGHT = 3.0, CLIMB_SPEED = 0.3, CLIMB_HUG = 0.08, CLIMB_OVER = 0.22, CLIMB_MIN_FLAT = 0.25;
	static final double PROBE = 0.4;
	/** The face's height is measured in steps this fine (blocks). */
	static final double CLIMB_STEP = 0.25;
	/** Sneak + B upward yank: vertical launch velocity, slight inward pull if far, and air-juggle window (ticks). */
	static final double YANK_UP_LIFT = 0.95, YANK_UP_INWARD = 0.25, YANK_UP_PULL_BEYOND = 3.0;
	static final int JUGGLE_WINDOW = 60, JUGGLE_GROUND_GRACE = 5;
	/** Hit air-hold: each hit while juggled bumps the foe up briefly (up to this many hits before manual B upkeep). */
	static final double HIT_HOLD_LIFT = 0.36, PLAYER_HOLD_LIFT = 0.32;
	static final int MAX_HIT_HOLDS = 5;
	/** Midair B manual air-yank upkeep: target offset in front of you, haul speed, and cooldown cap (ticks). */
	static final double AIR_HAUL_AHEAD = 1.6, AIR_HAUL_RISE = 0.2, AIR_HAUL_SPEED = 1.3;
	static final int AIR_HAUL_MIN_TICKS = 5, AIR_HAUL_MAX_TICKS = 14, AIR_YANK_COOLDOWN = 20;
	// ================================================================================================================

	private static final Identifier STEP_ID = JaymosPowers.id("web_lead_step");
	/** Who has the lead's step height on, and the game time it was last renewed (taken off a tick after it isn't). */
	private static final Map<LivingEntity, Long> STEPPING = new WeakHashMap<>();

	/** A foe yanked up by Sneak + B or manual midair B: owner, start tick, expiry tick, and hit-hold count. */
	private record Juggle(UUID by, long since, long until, int holds) {
	}

	private static final Map<LivingEntity, Juggle> JUGGLED = new WeakHashMap<>();

	private WebLead() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && source.getEntity() instanceof ServerPlayer player && entity != player
				&& entity.isAlive() && entity.level() instanceof ServerLevel level) {
				onHit(level, player, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!STEPPING.isEmpty()) {
				for (LivingEntity living : new ArrayList<>(STEPPING.keySet())) {
					Long renewed = STEPPING.get(living);
					// (a lead let go of, snapped, or its slinger gone: the step height comes off)
					if (renewed == null || living.isRemoved() || living.level().getGameTime() - renewed > 1L) {
						STEPPING.remove(living);
						step(living, false);
					}
				}
			}
			if (!JUGGLED.isEmpty()) {
				for (LivingEntity living : new ArrayList<>(JUGGLED.keySet())) {
					Juggle j = JUGGLED.get(living);
					long now = living.level().getGameTime();
					if (j == null || !living.isAlive() || living.isRemoved() || now > j.until()
						|| living.onGround() && now > j.since() + JUGGLE_GROUND_GRACE) {
						JUGGLED.remove(living);
						if (!living.isAlive() || living.onGround()) {
						}
					}
				}
			}
		});
	}

	/** Whether {@code target} can be yanked upward into an air juggle by {@code player}. */
	static boolean jugglable(ServerPlayer player, LivingEntity target) {
		return target.isAlive() && target != player && !target.isSpectator() && WebHaul.haulable(target) && !KitchenCompat.heldLimp(target)
			&& !(target instanceof TamableAnimal pet && pet.isOwnedBy(player))
			&& !(target instanceof Player other && !player.canHarmPlayer(other));
	}

	/**
	 * Sneak + B: yanks {@code target} upward into the air rather than toward you, opening a web-juggle window where
	 * hits hold them up briefly. No automatic pull-back: press B in midair ({@link #yankToAir}) to manually keep the
	 * air combo up.
	 */
	static boolean yankUp(ServerPlayer player, LivingEntity target) {
		if (!jugglable(player, target)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		Vec3 toward = player.position().subtract(target.position());
		double horiz = toward.horizontalDistance();
		Vec3 pull = horiz > YANK_UP_PULL_BEYOND
			? new Vec3(toward.x, 0.0, toward.z).normalize().scale(Math.min(YANK_UP_INWARD, (horiz - YANK_UP_PULL_BEYOND) * 0.08))
			: Vec3.ZERO;
		Vec3 vel = new Vec3(pull.x, YANK_UP_LIFT, pull.z);
		launch(target, vel);
		target.resetFallDistance();
		JUGGLED.put(target, new Juggle(player.getUUID(), now, now + JUGGLE_WINDOW, 0));
		com.jaymospowers.fight.AirFight.markLaunched(player, target);
		WebPower.pose(player, WebPose.WEB_YANK_UP, player.getRandom().nextBoolean() ? 1 : -1);
		WebPower.showLine(player, new WebLine(WebLine.YANK, target.getBoundingBox().getCenter(), target.getId()), 12);
		Vec3 at = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, 10, 0.25, 0.25, 0.25, 0.04);
		level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 8, 0.3, 0.05, 0.3, 0.04);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1.0F, 1.3F);
		return true;
	}

	/**
	 * Manual midair B upkeep: while {@code player} is airborne, yanks {@code target} back up to just in front of you
	 * and resets its web-juggle hit-hold counter so you can keep the air combo going.
	 */
	static boolean yankToAir(ServerPlayer player, LivingEntity target) {
		if (player.onGround() || player.isInWater() || !jugglable(player, target)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		Vec3 to = player.position().add(flat.scale(AIR_HAUL_AHEAD)).add(0.0, AIR_HAUL_RISE, 0.0);
		Vec3 d = to.subtract(target.position());
		int ticks = Mth.clamp(Mth.ceil(d.length() / AIR_HAUL_SPEED), AIR_HAUL_MIN_TICKS, AIR_HAUL_MAX_TICKS);
		// (a ragdoll loses far less speed to the air than a mob on its feet)
		double keep = KitchenCompat.limpMob(target) ? 0.98 : 0.91;
		double carry = (1.0 - Math.pow(keep, ticks)) / (1.0 - keep);
		if (target instanceof Player && target.onGround()) {
			// (their own game moves them, and there they still stand: the ground's friction takes its share of the first tick)
			carry = 1.0 + 0.6 * (carry - 1.0);
		}
		double vy = d.y / ticks + 0.08 * ticks * 0.5;
		Vec3 vel = new Vec3(d.x / carry, vy, d.z / carry);
		// (still counted as standing, it would lose nearly half its speed to the ground's friction in the first tick)
		target.setOnGround(false);
		launch(target, vel);
		target.resetFallDistance();
		JUGGLED.put(target, new Juggle(player.getUUID(), now + ticks, now + ticks + JUGGLE_WINDOW, 0));
		com.jaymospowers.fight.AirFight.markLaunched(player, target, ticks);
		WebPower.showLine(player, new WebLine(WebLine.YANK, target.getBoundingBox().getCenter(), target.getId()), 12);
		level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY() + 0.1, target.getZ(), 6, 0.3, 0.05, 0.3, 0.03);
		return true;
	}

	/** Hits on a web-juggled foe while it is airborne hold it up briefly (up to {@link #MAX_HIT_HOLDS} hits). */
	private static void onHit(ServerLevel level, ServerPlayer player, LivingEntity target) {
		Juggle j = JUGGLED.get(target);
		if (j == null || !j.by().equals(player.getUUID()) || target.onGround() || j.holds() >= MAX_HIT_HOLDS || KitchenCompat.heldLimp(target)) {
			return;
		}
		long now = level.getGameTime();
		if (now > j.until()) {
			JUGGLED.remove(target);
			return;
		}
		JUGGLED.put(target, new Juggle(j.by(), j.since(), now + JUGGLE_WINDOW, j.holds() + 1));
		Vec3 v = target.getDeltaMovement();
		Vec3 hold = new Vec3(v.x * 0.35, Math.max(v.y, HIT_HOLD_LIFT), v.z * 0.35);
		// (a limp one is steered, not thrown again: a hold shouldn't set it tumbling)
		if (target instanceof Mob mob && KitchenCompat.setLimpSpeed(mob, hold.x, hold.y, hold.z)) {
			target.needsSync = true;
			target.syncVelocity = true;
		} else {
			move(target, hold);
		}
		// (a hit in the middle of a haul ends it, so the hang needn't wait for its arrival)
		com.jaymospowers.fight.AirFight.heldUp(player, target);
		target.resetFallDistance();
		if (!player.onGround() && !player.isInWater()) {
		}
	}

	/**
	 * Throws {@code target} at this speed. A mob already limp in Kitchen's ragdoll is thrown as a ragdoll: set as plain
	 * motion, Kitchen would take it for a blow's knockback and cut the lift to almost nothing.
	 */
	static void launch(LivingEntity target, Vec3 velocity) {
		WebDown.tear(target);
		if (target instanceof Mob mob && KitchenCompat.limpMob(mob) && KitchenCompat.throwLimp(mob, velocity.x, velocity.y, velocity.z)) {
			target.needsSync = true;
			target.syncVelocity = true;
			return;
		}
		move(target, velocity);
	}

	private static void move(LivingEntity target, Vec3 velocity) {
		target.setDeltaMovement(velocity);
		target.needsSync = true;
		target.syncVelocity = true;
		if (target instanceof ServerPlayer other) {
			ServerPlayNetworking.send(other, new WebNet.Nudge(velocity));
		}
	}

	// ---- aim ---------------------------------------------------------------------------------------------------------

	/**
	 * What Yank catches: the entity right under the crosshair, else the creature, player or corpse nearest the
	 * crosshair's line within {@link #AIM_MAGNET} (not behind a wall), out to {@code range}. Null if none.
	 */
	static @Nullable Entity aim(ServerPlayer player, double range) {
		Entity exact = WebPower.entityInSight(player, range);
		if (exact != null) {
			return exact;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		BlockHitResult wall = WebAnchors.clip(player, eye, eye.add(look.scale(range)));
		double reach = wall.getType() == HitResult.Type.MISS ? range : Math.min(range, wall.getLocation().distanceTo(eye) + AIM_MAGNET);
		AABB search = player.getBoundingBox().expandTowards(look.scale(reach)).inflate(AIM_MAGNET + 1.0);
		Entity best = null;
		double bestScore = Double.MAX_VALUE;
		for (Entity e : player.level().getEntities(player, search, e -> WebAnchors.webbable(player, e) && !(e instanceof ItemEntity))) {
			Vec3 middle = e.getBoundingBox().getCenter();
			double along = middle.subtract(eye).dot(look);
			if (along < 0.5 || along > reach) {
				continue;
			}
			double off = middle.distanceTo(eye.add(look.scale(along))) - Math.min(e.getBbWidth(), e.getBbHeight()) * 0.5;
			if (off > AIM_MAGNET) {
				continue;
			}
			// nearest the line first, then nearest you
			double score = Math.max(0.0, off) + along * 0.02;
			if (score < bestScore && WebAnchors.clip(player, eye, middle).getType() == HitResult.Type.MISS) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	// ---- what breaks it ----------------------------------------------------------------------------------------------

	/** Whether the catch's own attacks and swings break the lead: only a player's (a mob's never do). */
	static boolean fightsFree(Entity target) {
		return target instanceof Player;
	}

	// ---- up terrain --------------------------------------------------------------------------------------------------

	/**
	 * Every tick something is on the lead: its step height stays raised, and if {@code pull} (unit, from it toward the
	 * slinger's hand) is pulling it at a face too tall to step, it's hauled up it. {@code pulling}: the lead is past its
	 * length (it's being pulled, not hanging slack).
	 */
	static void hold(Entity target, Vec3 pull, boolean pulling) {
		if (target instanceof LivingEntity living) {
			STEPPING.put(living, living.level().getGameTime());
			step(living, true);
		}
		if (pulling) {
			climb(target, pull);
		}
	}

	private static void step(LivingEntity living, boolean on) {
		AttributeInstance attribute = living.getAttribute(Attributes.STEP_HEIGHT);
		if (attribute == null || attribute.hasModifier(STEP_ID) == on) {
			return;
		}
		if (on) {
			// transient: never saved, so a crash or an unload can't leave it behind
			attribute.addTransientModifier(new AttributeModifier(STEP_ID, STEP_BOOST, AttributeModifier.Operation.ADD_VALUE));
		} else {
			attribute.removeModifier(STEP_ID);
		}
	}

	/** Pulled at a face taller than it can step, with room to go up it: hauled up, and over the lip. */
	private static void climb(Entity target, Vec3 pull) {
		if (target.isPassenger() || target.isInWater() || target.isInLava()) {
			return;
		}
		Vec3 flat = new Vec3(pull.x, 0.0, pull.z);
		double level = flat.length();
		if (level < CLIMB_MIN_FLAT) {
			return;
		}
		flat = flat.scale(1.0 / level);
		Level world = target.level();
		AABB box = target.getBoundingBox();
		AABB ahead = box.move(flat.scale(PROBE));
		if (world.noCollision(target, ahead)) {
			// nothing in the way
			return;
		}
		// how tall the face is: the least lift that clears the way ahead, with the room above it to rise into
		double step = target instanceof LivingEntity living && living.getAttributes().hasAttribute(Attributes.STEP_HEIGHT)
			? living.getAttributeValue(Attributes.STEP_HEIGHT) : 0.6;
		double lift = -1.0;
		for (double up = CLIMB_STEP; up <= CLIMB_HEIGHT + 1.0E-3; up += CLIMB_STEP) {
			if (!world.noCollision(target, box.move(0.0, up, 0.0))) {
				// a ceiling over it: no way up here
				return;
			}
			if (world.noCollision(target, ahead.move(0.0, up, 0.0))) {
				lift = up;
				break;
			}
		}
		if (lift < 0.0 || target.onGround() && lift <= step) {
			// too tall to climb, or (on its feet) low enough to step up on its own; partway up a face it's hauled on
			return;
		}
		Vec3 v = target.getDeltaMovement();
		// nearly over the lip: shoved over it; else hauled up the face, pressed into it
		double over = lift <= CLIMB_STEP * 2.0 ? CLIMB_OVER : CLIMB_HUG;
		Vec3 want = new Vec3(v.x + flat.x * over, Math.max(v.y, CLIMB_SPEED), v.z + flat.z * over);
		target.setDeltaMovement(want);
		target.needsSync = true;
		target.syncVelocity = true;
		target.resetFallDistance();
	}
}
