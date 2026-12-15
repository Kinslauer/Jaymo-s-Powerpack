package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.KMth;

import com.jaymoskitchen.KitchenBlood;
import com.jaymoskitchen.corpse.CorpseEntity;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * What bodies do with the blood about them, all on the client: whoever walks through fresh blood leaves
 * {@link #PRINTS} footprints after, left and right, fading; a mob below half its health drips, the more the more hurt;
 * and a fresh body ({@link CorpseEntity}) bleeds a pool under it for its first {@link #POOL_TICKS} ticks.
 *
 * <p>Cost: every {@link #EVERY} ticks, a look at each entity within {@link #RANGE} blocks (a few sums each; a short ray
 * down for a footprint or a pool spot).
 */
final class Bodies {
	static final int EVERY = 2;
	static final double RANGE = 24.0, RANGE_REDUCED = 16.0;
	/** Footprints left after stepping in blood, and how far apart (blocks). */
	static final int PRINTS = 8;
	static final double STRIDE = 0.55;
	/** How far a footprint sits to the side of the middle (blocks, for a grown player). */
	static final double FOOT_ASIDE = 0.11;
	/** A body pools blood for this long after death (ticks), the pool reaching this far (blocks). */
	static final int POOL_TICKS = 800;
	static final double POOL_REACH = 1.1;

	/** What a walker has on their feet. */
	private static final class Walker {
		double lastX, lastZ;
		int wet, color;
		boolean left;
		long seen;
	}

	private static final Map<Integer, Walker> WALKERS = new HashMap<>();
	private static final RandomSource RANDOM = RandomSource.create();
	private static int ticks;

	private Bodies() {
	}

	static void clear() {
		WALKERS.clear();
	}

	static void tick(ClientLevel level, Vec3 camera) {
		if (++ticks % EVERY != 0) {
			return;
		}
		long now = level.getGameTime();
		double range = BloodSettings.reduced() ? RANGE_REDUCED : RANGE;
		for (Entity entity : level.entitiesForRendering()) {
			if (entity.isRemoved() || entity.distanceToSqr(camera) > range * range) {
				continue;
			}
			if (entity instanceof CorpseEntity corpse) {
				pool(level, corpse);
			} else if (entity instanceof LivingEntity living && living.isAlive() && !(living instanceof ArmorStand) && !living.isSpectator()) {
				feet(level, living, now);
				wounds(living);
			}
		}
		if (ticks % 100 == 0) {
			for (Iterator<Walker> it = WALKERS.values().iterator(); it.hasNext();) {
				if (now - it.next().seen > 100) {
					it.remove();
				}
			}
		}
	}

	/** Steps in fresh blood wet the feet; wet feet leave prints as they go. */
	private static void feet(ClientLevel level, LivingEntity living, long now) {
		if (!living.onGround()) {
			return;
		}
		Vec3 feet = living.position();
		BlockPos under = BlockPos.containing(feet.x, feet.y - 0.2, feet.z);
		int color = Stains.wetAt(level, under, feet);
		Walker walker = WALKERS.get(living.getId());
		if (color != -1) {
			if (walker == null) {
				walker = new Walker();
				walker.lastX = feet.x;
				walker.lastZ = feet.z;
				WALKERS.put(living.getId(), walker);
			}
			walker.wet = PRINTS;
			walker.color = color;
		}
		if (walker == null) {
			return;
		}
		walker.seen = now;
		double dx = feet.x - walker.lastX, dz = feet.z - walker.lastZ;
		double moved = Math.sqrt(dx * dx + dz * dz);
		if (moved < STRIDE * Math.max(0.6, living.getBbWidth() / 0.6)) {
			return;
		}
		walker.lastX = feet.x;
		walker.lastZ = feet.z;
		if (walker.wet <= 0 || moved > 3.0) {
			return;
		}
		float size = KMth.clamp(living.getBbWidth() / 0.6F, 0.5F, 2.0F);
		double fx = dx / moved, fz = dz / moved;
		double aside = (walker.left ? -1 : 1) * FOOT_ASIDE * size;
		walker.left = !walker.left;
		Vec3 at = new Vec3(feet.x - fz * aside, feet.y, feet.z + fx * aside);
		BlockHitResult hit = down(level, at, 0.6);
		if (hit != null) {
			float strength = 0.3F + 0.6F * walker.wet / (float) PRINTS;
			Stains.print(level, hit.getBlockPos(), hit.getLocation(), (float) fx, (float) fz, walker.color, strength, size);
		}
		walker.wet--;
	}

	/** A mob below half its health drips now and then, the more the more hurt. */
	private static void wounds(LivingEntity living) {
		float half = living.getMaxHealth() / 2.0F;
		if (living.getHealth() >= half || living.isInvisible() || living.isInWater()) {
			return;
		}
		float hurt = 1.0F - living.getHealth() / half;
		if (RANDOM.nextFloat() >= 0.03F + 0.15F * hurt) {
			return;
		}
		int color = KitchenBlood.of(living);
		if (color == KitchenBlood.NONE) {
			return;
		}
		double w = living.getBbWidth() * 0.35;
		Vec3 v = living.getDeltaMovement();
		Drops.add(living.getX() + (RANDOM.nextDouble() - 0.5) * 2 * w, living.getY() + living.getBbHeight() * (0.35 + 0.35 * RANDOM.nextDouble()),
			living.getZ() + (RANDOM.nextDouble() - 0.5) * 2 * w, v.x * 0.5, 0.0, v.z * 0.5, color, 0.35F + 0.35F * RANDOM.nextFloat());
	}

	/** A fresh body bleeds a pool under it, spreading over its first {@link #POOL_TICKS} ticks. */
	private static void pool(ClientLevel level, CorpseEntity corpse) {
		long since = corpse.sinceDeath();
		if (since > POOL_TICKS || corpse.isInWater() || RANDOM.nextInt(3) != 0) {
			return;
		}
		EntityType<?> type = corpse.sourceType();
		int color = type == null ? KitchenBlood.RED : KitchenBlood.kind(type);
		if (color == KitchenBlood.NONE) {
			return;
		}
		double reach = 0.25 + POOL_REACH * Math.sqrt(since / (double) POOL_TICKS);
		double angle = RANDOM.nextDouble() * Math.PI * 2, far = reach * Math.sqrt(RANDOM.nextDouble());
		Vec3 at = new Vec3(corpse.getX() + Math.cos(angle) * far, corpse.getY() + 0.3, corpse.getZ() + Math.sin(angle) * far);
		BlockHitResult hit = down(level, at, 1.0);
		if (hit != null) {
			Stains.pool(level, hit.getBlockPos(), hit.getLocation(), color, 1.6F + 1.4F * RANDOM.nextFloat());
		}
	}

	/** The top of whatever is under {@code from}, up to {@code depth} below it (and a little above), or null. */
	private static BlockHitResult down(ClientLevel level, Vec3 from, double depth) {
		BlockHitResult hit = level.clip(new ClipContext(from.add(0.0, 0.3, 0.0), from.subtract(0.0, depth, 0.0), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.ANY, CollisionContext.empty()));
		if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != net.minecraft.core.Direction.UP
			|| !level.getFluidState(hit.getBlockPos()).isEmpty()) {
			return null;
		}
		return hit;
	}
}
