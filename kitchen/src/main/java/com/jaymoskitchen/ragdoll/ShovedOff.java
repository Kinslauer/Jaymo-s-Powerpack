package com.jaymoskitchen.ragdoll;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * A mob shoved off a height doesn't fall standing up: once it's in the air with a real drop under it, it goes limp and
 * tumbles, comes down about where it would have, and the landing hurts it as it would have. Shoved about on the flat, or down a step or
 * two, it still only staggers. Players aren't watched: what floors them is {@link LivingRagdolls}' say.
 */
final class ShovedOff {
	/** How far down (blocks) is a fall, not a step: where a fall starts to hurt. */
	static final double DROP = 3.0;
	/** How long after a shove (ticks) a body that leaves the ground is still taken to have been shoved off. */
	private static final int WATCH = 12;
	/** What a body on its feet keeps of its speed along the ground each tick in the air. A limp one is hardly slowed at all. */
	private static final double KEEPS = 0.91;
	/** How far ahead (ticks) the fall is followed. */
	private static final int AHEAD = 40;

	/** Shoved mobs, and the last game tick each may leave the ground on. */
	private static final Map<Mob, Long> SHOVED = new WeakHashMap<>();

	private ShovedOff() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Iterator<Map.Entry<Mob, Long>> it = SHOVED.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<Mob, Long> e = it.next();
				if (watched(e.getKey(), e.getValue())) {
					continue;
				}
				it.remove();
			}
		});
	}

	/** {@code mob} was just shoved, and reels for {@code ticks}. */
	static void watch(Mob mob, int ticks) {
		if (!mob.getType().builtInRegistryHolder().is(EntityTypeTags.FALL_DAMAGE_IMMUNE)) {
			SHOVED.merge(mob, mob.level().getGameTime() + Math.max(WATCH, ticks), Math::max);
		}
	}

	/** One tick of {@code mob}, which may leave the ground till {@code until}. False once there's nothing more to watch for. */
	private static boolean watched(Mob mob, long until) {
		if (mob.isRemoved() || !mob.isAlive() || MobRagdolls.isLimp(mob)) {
			return false;
		}
		if (mob.onGround()) {
			return mob.level().getGameTime() < until;
		}
		if (mob.isInWater() || mob.isInLava() || mob.isPassenger() || mob.isNoGravity() || mob.onClimbable() || mob.isFallFlying()
			|| mob.hasEffect(MobEffects.SLOW_FALLING) || mob.hasEffect(MobEffects.LEVITATION)) {
			return false;
		}
		Vec3 feet = mob.position();
		Landing down = landing(mob.level(), feet, mob.getDeltaMovement(), mob.getGravity());
		if (feet.y + Math.max(0.0, mob.fallDistance) - down.y >= DROP) {
			// (slowed at once by what the air would have taken off it on the way: as far, in as long)
			MobRagdolls.tumble(mob, (1.0 - Math.pow(KEEPS, down.ticks)) / ((1.0 - KEEPS) * down.ticks));
			return false;
		}
		// (still in the air: another shove, or a slide off an edge, may yet send it down)
		return true;
	}

	/** Where a fall ends: how high, and in how many ticks. */
	record Landing(double y, int ticks) {
	}

	/** The ground a body at {@code feet}, going this fast, comes down on; as far as it was followed if that's further. */
	static Landing landing(Level level, Vec3 feet, Vec3 speed, double gravity) {
		Vec3 at = feet, going = speed;
		for (int i = 0; i < AHEAD; i++) {
			Vec3 next = at.add(going);
			if (!level.hasChunkAt(BlockPos.containing(next))) {
				return new Landing(feet.y, i + 1);
			}
			BlockHitResult hit = level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.MISS) {
				at = next;
			} else if (hit.getDirection() == net.minecraft.core.Direction.UP) {
				return new Landing(hit.getLocation().y, i + 1);
			} else {
				// (a wall or a ceiling: it goes on from there, straight down)
				at = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i()).scale(0.01));
				going = new Vec3(0.0, Math.min(0.0, going.y), 0.0);
			}
			going = new Vec3(going.x * KEEPS, (going.y - gravity) * 0.98, going.z * KEEPS);
		}
		return new Landing(at.y, AHEAD);
	}
}
