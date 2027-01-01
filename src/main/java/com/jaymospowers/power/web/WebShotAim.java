package com.jaymospowers.power.web;

import com.jaymospowers.core.LockOnRegions;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Mortality;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a Web Shot lands on a body (Andy's "Silk and fire" picks). In the legs it webs the feet down where they are; in the face
 * it covers the eyes, and whoever it was loses sight of you for a few seconds. The part a lock-on aims at counts
 * ({@link LockOnRegions#aimedRegion}), else where the shot struck. A shot charged all the way doesn't pin its target on the
 * spot any more: it sends it flying, it sticks to the first wall it meets, and anyone it crashes into on the way is webbed.
 * <p>Neither holds anyone for good: feet and eyes can't be webbed again for {@link #REST} after, on top of
 * {@link Webbed}'s own rules. Bosses, and bodies with no parts of their own, only take the web.
 */
public final class WebShotAim {
	/** Feet webbed down (ticks), at a tap and at a full charge. */
	static final int ROOT_MIN = 40, ROOT_MAX = 100;
	/** Blinded (ticks), at a tap and at a full charge. */
	static final int BLIND_MIN = 50, BLIND_MAX = 110;
	/** After it wears off, this long (ticks) before the same can be done to them again. */
	static final int REST = 80;
	/** Struck below this share of the height it's the legs; this near the head's middle (blocks, and shares of the width) it's the face. */
	static final double LEGS_BELOW = 0.36, FACE_NEAR = 0.34, FACE_WIDE = 0.4;
	/** Half a standing one's head, as a share of its height. */
	static final double HEAD_SHARE = 0.125;
	/** A shot charged at least this far throws; how fast, along the shot and up (blocks a tick), and how long they may fly (ticks). */
	public static final float FULL = 0.95F;
	static final double THROW = 1.55, LIFT = 0.32;
	static final int FLIGHT = 36;
	/** Stuck to the wall this long, or webbed on the ground where they come down (ticks); and whoever they crash into (ticks). */
	static final int WALL_TICKS = 110, GROUND_TICKS = 60, CRASH_TICKS = 80;

	/** Someone thrown by a full shot: who by, which way, since when, whose sort of web, and whom they've crashed into. */
	private record Thrown(ResourceKey<Level> dimension, @Nullable UUID by, Vec3 way, long start, boolean dark, Set<UUID> met) {
	}

	private static final Map<UUID, Thrown> THROWN = new HashMap<>();
	/** Blinded mobs, until when; and who may not be rooted or blinded again until when. */
	private static final Map<UUID, Long> BLIND = new HashMap<>(), ROOT_REST = new HashMap<>(), BLIND_REST = new HashMap<>();
	private static long clock;

	private WebShotAim() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WebShotAim::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			THROWN.clear();
			BLIND.clear();
			ROOT_REST.clear();
			BLIND_REST.clear();
		});
	}

	// ---- where it lands -----------------------------------------------------------------------------------------------

	/** The part of {@code target} a shot strikes: the lock's, else the one at {@code at}. The torso when it's neither end. */
	static LockOnRegions.Region region(LivingEntity target, DamageSource source, Vec3 at) {
		LockOnRegions.Region aimed = LockOnRegions.aimedRegion(target, source);
		if (aimed != null) {
			return aimed;
		}
		List<LockOnRegions.Region> has = LockOnRegions.regions(target);
		if (has.contains(LockOnRegions.Region.HEAD) && head(target, at)) {
			return LockOnRegions.Region.HEAD;
		}
		double up = (at.y - target.getY()) / Math.max(0.1, target.getBbHeight());
		return has.contains(LockOnRegions.Region.LEGS) && up <= LEGS_BELOW ? LockOnRegions.Region.LEGS : LockOnRegions.Region.TORSO;
	}

	/**
	 * Whether {@code at}, a point on {@code target}'s collision box, is at its head: as high as the head is, for one who stands
	 * upright (the box is wider than the head, so how far off the head's middle it is says little); near it, for any other.
	 */
	private static boolean head(LivingEntity target, Vec3 at) {
		Vec3 middle = LockOnRegions.point(target, LockOnRegions.Region.HEAD, at);
		double near = Math.max(FACE_NEAR, target.getBbWidth() * FACE_WIDE);
		if (BodyPlan.of(target) != BodyPlan.HUMANOID) {
			return middle.distanceTo(at) < near;
		}
		return Math.abs(at.y - middle.y) <= target.getBbHeight() * HEAD_SHARE && at.subtract(middle).horizontalDistance() < near + target.getBbWidth() * 0.5;
	}

	/** Where a shot at {@code from} moving {@code way} meets {@code target}'s body. */
	static Vec3 meets(LivingEntity target, Vec3 from, Vec3 way) {
		AABB body = target.getBoundingBox();
		// (from a little behind, since it may already be inside)
		Vec3 back = way.lengthSqr() < 1.0E-6 ? from : from.subtract(way);
		return body.clip(back, from.add(way)).orElse(new Vec3(from.x, Math.clamp(from.y, body.minY, body.maxY), from.z));
	}

	/** A shot struck {@code target} at {@code at}, charged {@code charge}: its feet or its eyes are webbed if that's where. */
	static void land(ServerLevel level, LivingEntity target, DamageSource source, Vec3 at, float charge, boolean dark) {
		if (!target.isAlive() || Mortality.boss(target) || Webbed.emberborn(target) || target.isOnFire()) {
			return;
		}
		switch (region(target, source, at)) {
			case LEGS -> root(level, target, (int)(ROOT_MIN + (ROOT_MAX - ROOT_MIN) * charge), dark);
			case HEAD -> blind(level, target, (int)(BLIND_MIN + (BLIND_MAX - BLIND_MIN) * charge), dark);
			default -> {
			}
		}
	}

	/** Webbed down by the feet: one layer of web, so it's struggled, cut or burnt off as any is. */
	static boolean root(ServerLevel level, LivingEntity target, int ticks, boolean dark) {
		if (resting(ROOT_REST, target) || Webbed.layers(target) > 0) {
			return false;
		}
		ROOT_REST.put(target.getUUID(), clock + ticks + REST);
		WebTraps.ensnare(level, target, 0, ticks, dark, true);
		level.sendParticles(dark ? WebSymbiote.dust(1.2F) : ParticleTypes.ITEM_COBWEB, target.getX(), target.getY() + 0.15, target.getZ(), 14, target.getBbWidth() * 0.4, 0.05,
			target.getBbWidth() * 0.4, 0.02);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	/** A face full of web: a player can't see, and anything else can't find whoever it was after. */
	static boolean blind(ServerLevel level, LivingEntity target, int ticks, boolean dark) {
		if (resting(BLIND_REST, target)) {
			return false;
		}
		BLIND_REST.put(target.getUUID(), clock + ticks + REST);
		target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0, false, false, true));
		if (target instanceof Mob mob) {
			BLIND.put(target.getUUID(), clock + ticks);
			lose(mob);
			mob.getNavigation().stop();
		}
		level.sendParticles(dark ? WebSymbiote.dust(1.0F) : ParticleTypes.ITEM_COBWEB, target.getX(), target.getEyeY(), target.getZ(), 12, 0.15, 0.12, 0.15, 0.02);
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.8F, 1.5F);
		return true;
	}

	/** Whether {@code body}'s eyes are webbed over. */
	static boolean blinded(LivingEntity body) {
		Long until = BLIND.get(body.getUUID());
		return until != null && clock < until;
	}

	private static boolean resting(Map<UUID, Long> rests, LivingEntity target) {
		Long until = rests.get(target.getUUID());
		return until != null && clock < until;
	}

	static void lose(Mob mob) {
		if (mob.getTarget() != null) {
			mob.setTarget(null);
		}
		mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
	}

	// ---- thrown -------------------------------------------------------------------------------------------------------

	/** Whether a full shot of {@code owner}'s can throw {@code target}: not a boss, not too big or heavy, and theirs to fight. */
	static boolean throwable(@Nullable Entity owner, LivingEntity target) {
		return target.isAlive() && WebHaul.haulable(target) && !KitchenCompat.isHeavy(target) && !(target instanceof Player other
			&& owner instanceof Player player && !player.canHarmPlayer(other));
	}

	/** A full shot moving {@code motion} sends {@code target} flying. False if it can't. */
	static boolean fling(ServerLevel level, LivingEntity target, Vec3 motion, @Nullable Entity owner, boolean dark) {
		Vec3 flat = new Vec3(motion.x, 0.0, motion.z);
		if (flat.lengthSqr() < 1.0E-4 || !throwable(owner, target)) {
			return false;
		}
		Vec3 way = flat.normalize();
		// (off any hold it was in: a pinned foe comes off its wall)
		WebStrength.unbind(target);
		if (target.isPassenger()) {
			target.stopRiding();
		}
		WebHaul.push(target, way.scale(THROW).add(0.0, LIFT, 0.0));
		THROWN.put(target.getUUID(), new Thrown(level.dimension(), owner == null ? null : owner.getUUID(), way, clock, dark, new HashSet<>()));
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SLIME_BLOCK_HIT, SoundSource.PLAYERS, 1.2F, 0.6F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		clock++;
		if (clock % 200 == 0) {
			ROOT_REST.values().removeIf(until -> clock >= until);
			BLIND_REST.values().removeIf(until -> clock >= until);
		}
		if (!BLIND.isEmpty()) {
			BLIND.values().removeIf(until -> clock >= until);
			for (UUID id : BLIND.keySet()) {
				for (ServerLevel level : server.getAllLevels()) {
					if (level.getEntity(id) instanceof Mob mob) {
						// (hurt meanwhile, it still can't tell by whom)
						lose(mob);
						break;
					}
				}
			}
		}
		if (THROWN.isEmpty()) {
			return;
		}
		// (landing webs others, which may take their web off this list's bodies: work on a copy)
		for (Map.Entry<UUID, Thrown> entry : new ArrayList<>(THROWN.entrySet())) {
			ServerLevel level = server.getLevel(entry.getValue().dimension());
			if (level == null || !(level.getEntity(entry.getKey()) instanceof LivingEntity target) || !target.isAlive() || fly(level, target, entry.getValue())) {
				THROWN.remove(entry.getKey());
			}
		}
	}

	/** One tick of the flight; true when it's over. */
	private static boolean fly(ServerLevel level, LivingEntity target, Thrown thrown) {
		long t = clock - thrown.start();
		target.resetFallDistance();
		Vec3 middle = target.getBoundingBox().getCenter();
		double half = target.getBbWidth() * 0.5;
		// a wall just ahead: stuck to it
		BlockHitResult wall = level.clip(new ClipContext(middle, middle.add(thrown.way().scale(half + Math.max(0.5, target.getDeltaMovement().horizontalDistance()))),
			ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
		if (wall.getType() == HitResult.Type.BLOCK) {
			Vec3 at = wall.getLocation().subtract(thrown.way().scale(half + 0.05));
			WebStrength.pinAt(level, target, new Vec3(at.x, target.getY(), at.z), WALL_TICKS, thrown.dark());
			level.sendParticles(thrown.dark() ? WebSymbiote.dust(1.4F) : ParticleTypes.ITEM_COBWEB, middle.x, middle.y, middle.z, 22, half, target.getBbHeight() * 0.4, half, 0.05);
			level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.SLIME_BLOCK_FALL, SoundSource.PLAYERS, 1.2F, 0.6F);
			com.jaymospowers.core.Shakes.around(level, middle, 8.0, 0.35F);
			return true;
		}
		Entity by = thrown.by() == null ? null : level.getEntity(thrown.by());
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(0.35),
			e -> e != target && e.isAlive() && !e.isSpectator() && !e.getUUID().equals(thrown.by()) && !thrown.met().contains(e.getUUID()))) {
			thrown.met().add(other.getUUID());
			if (by instanceof Player player && (other instanceof Player hit && !player.canHarmPlayer(hit)
				|| other instanceof OwnableEntity pet && pet.getOwner() == player)) {
				continue;
			}
			WebTraps.ensnare(level, other, 0, CRASH_TICKS, thrown.dark());
			WebHaul.push(other, thrown.way().scale(0.45).add(0.0, 0.15, 0.0));
		}
		if (t > 4 && target.onGround()) {
			// no wall in reach: webbed where it comes down
			WebStrength.cocoon(level, target, GROUND_TICKS, by, thrown.dark());
			return true;
		}
		if (t % 2 == 0) {
			level.sendParticles(thrown.dark() ? WebSymbiote.dust(1.0F) : ParticleTypes.ITEM_COBWEB, middle.x, middle.y, middle.z, 2, 0.15, 0.15, 0.15, 0.0);
		}
		return t >= FLIGHT;
	}

	/** Whether {@code body} is in the air off a full shot. */
	static boolean flying(LivingEntity body) {
		return THROWN.containsKey(body.getUUID());
	}
}
