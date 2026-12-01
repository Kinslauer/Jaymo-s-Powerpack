package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy, 2026-12-01: a guard went on "burying the dead" in the rain, and fires spread far too easily: "in most cases they
 * should ACTUALLY bury the dead anyway") The pit the dead who aren't the town's own go into: a monster a guard, a sexton or an
 * iron golem clears away ({@link Undertakers}), an enemy's body a bearer takes up ({@link Bearers}). Close to where the body
 * lay, on soft ground (not a field, a path or a grave), the one carrying it lays it down, digs a hole two blocks deep, takes
 * it up again and drops it in, and shovels the soil back over it, leaving a patch of turned earth. The body is in the ground for
 * good, as it was in ash before; what it wore and carried was taken off it first (a bearer's {@link Salvage}, or left at the
 * graveside). Burning is only for where no hole can be dug, and only in the dry.
 */
public final class Pits {
	/** How far from a body a pit may be dug; close enough to the pit's mouth to dig it. */
	static final int REACH = 10;
	static final double GRAVESIDE = 2.0;
	/** Ticks each spit of soil takes to dig out, the body to settle in the hole, and the hole to be filled. */
	static final int DIG_TICKS = 40, LAY_TICKS = 15, FILL_TICKS = 40, SWING_EVERY = 10;
	/** How long the digger may take to take the body up again from where it was laid before it's pushed in from the edge. */
	static final int TAKE_UP_TICKS = 200;

	enum Stage { SET_DOWN, DIG_TOP, DIG_BOTTOM, TAKE_UP, LAY, FILL }

	enum Result { WORKING, DONE, FAILED }

	/** One pit being dug: its mouth ({@code top}, the air over the first spit), where the work is, and till when. */
	static final class Dig {
		final BlockPos top;
		Stage stage = Stage.SET_DOWN;
		long stageEnd = -1L;

		Dig(BlockPos top) {
			this.top = top;
		}
	}

	/** Pits being dug (their mouths), and by whom, so no two diggers take the same ground. */
	private static final Map<Long, UUID> TAKEN = new HashMap<>();

	private Pits() {
	}

	static void clear() {
		TAKEN.clear();
	}

	static void reserve(BlockPos top, Entity by) {
		TAKEN.put(top.asLong(), by.getUUID());
	}

	static void release(@Nullable BlockPos top) {
		if (top != null) {
			TAKEN.remove(top.asLong());
		}
	}

	/** Rain falls on {@code pos} (or the block over it): nothing set alight there stays lit, a corpse least of all. */
	static boolean wet(ServerLevel level, BlockPos pos) {
		return level.isRainingAt(pos) || level.isRainingAt(pos.above());
	}

	/**
	 * The mouth of the nearest pit that can be dug within {@link #REACH} of {@code at}: open ground under the sky or not, two
	 * blocks of soft soil walled in under it, solid footing under those, and nobody else digging there. Null if there's none.
	 */
	static @Nullable BlockPos site(ServerLevel level, BlockPos at) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -REACH; dx <= REACH; dx++) {
			for (int dz = -REACH; dz <= REACH; dz++) {
				int x = at.getX() + dx, z = at.getZ() + dz;
				double d = (double) dx * dx + dz * dz;
				if (d >= bestD || d > REACH * REACH || !Loaded.made(level, x, z)) {
					continue;
				}
				BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				if (Math.abs(top.getY() - at.getY()) > 3 || TAKEN.containsKey(top.asLong()) || !diggable(level, top)) {
					continue;
				}
				bestD = d;
				best = top;
			}
		}
		return best;
	}

	/**
	 * {@code top} is open (air, or grass and flowers that give way) with room over it, and the two blocks under it are soft
	 * soil walled in and dry, on solid footing. Never a tilled field, a trodden path or a grave already there.
	 */
	static boolean diggable(ServerLevel level, BlockPos top) {
		BlockState over = level.getBlockState(top);
		if (!(over.isAir() || over.canBeReplaced()) || !over.getFluidState().isEmpty() || level.getBlockEntity(top) != null
			|| !level.getBlockState(top.above()).isAir()) {
			return false;
		}
		for (BlockPos pos : new BlockPos[] {top.below(), top.below(2)}) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !state.is(BlockTags.MINEABLE_WITH_SHOVEL) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH)
				|| state.is(Graves.GRAVE) || level.getBlockEntity(pos) != null || !state.getFluidState().isEmpty()
				|| state.getDestroySpeed(level, pos) < 0.0F || !Graves.walled(level, pos)) {
				return false;
			}
			for (Direction side : Direction.Plane.HORIZONTAL) {
				if (!level.getFluidState(pos.relative(side)).isEmpty()) {
					return false;
				}
			}
		}
		BlockPos floor = top.below(3);
		return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
	}

	/** Swings {@code mob}'s arms at the work: a golem's both come down, anyone else's hand. */
	static void swing(ServerLevel level, PathfinderMob mob) {
		if (mob instanceof IronGolem) {
			level.broadcastEntityEvent(mob, EntityEvent.START_ATTACKING);
		} else {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
	}

	/**
	 * One step of {@code mob} burying {@code corpse} in {@code dig}, standing at its mouth with the body in its arms. It's laid
	 * on the ground at their feet while they dig (Andy, 2026-12-01: "humanoids would leave the body on the ground while they
	 * dig, then pick it up or throw it in"), taken up again once the hole is deep enough, and dropped in; the soil goes back
	 * over it. {@link Result#DONE} once the body is in the ground; {@link Result#FAILED} if the ground turned out not to take a
	 * hole (whatever was dug is put back) or someone else took the body.
	 */
	static Result work(ServerLevel level, PathfinderMob mob, Entity corpse, Dig dig, long now) {
		BlockPos top = dig.top, upper = top.below(), lower = top.below(2);
		Entity carrier = KitchenCompat.carrier(corpse);
		if (carrier != null && carrier != mob) {
			return Result.FAILED;
		}
		boolean holding = carrier == mob;
		switch (dig.stage) {
			case SET_DOWN -> {
				// the body is laid down beside the hole, out of the way of the spade
				mob.getNavigation().stop();
				if (holding) {
					KitchenCompat.throwAt(corpse, mob.position());
				}
				dig.stage = Stage.DIG_TOP;
				dig.stageEnd = now + DIG_TICKS;
				return Result.WORKING;
			}
			case TAKE_UP -> {
				if (!holding) {
					if (now > dig.stageEnd) {
						if (corpse.distanceToSqr(Vec3.atBottomCenterOf(lower)) <= 9.0) {
							// it can't be taken up (wedged at the edge): pushed in from there instead
							dig.stage = Stage.FILL;
							dig.stageEnd = now + FILL_TICKS;
							return Result.WORKING;
						}
						// it can't be got at: the hole is filled back in, and the body seen to again
						level.setBlockAndUpdate(lower, Graves.soilAround(level, lower));
						level.setBlockAndUpdate(upper, Graves.soilAround(level, upper));
						return Result.FAILED;
					}
					if (mob.distanceToSqr(corpse) > Undertakers.REACH * Undertakers.REACH) {
						Undertakers.walk(mob, corpse.blockPosition());
						return Result.WORKING;
					}
					mob.getNavigation().stop();
					mob.getLookControl().setLookAt(corpse);
					if (!KitchenCompat.carry(corpse, mob)) {
						// still settling from being put down: taken up next time round
						return Result.WORKING;
					}
					swing(level, mob);
					return Result.WORKING;
				}
				if (!atMouth(mob, top)) {
					Undertakers.walk(mob, approach(mob, top));
					return Result.WORKING;
				}
				// in it goes from their arms
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(top.getX() + 0.5, top.getY() - 1.0, top.getZ() + 0.5);
				swing(level, mob);
				KitchenCompat.throwAt(corpse, Vec3.atBottomCenterOf(lower));
				level.playSound(null, lower, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 0.7F);
				dig.stage = Stage.LAY;
				dig.stageEnd = now + LAY_TICKS;
				return Result.WORKING;
			}
			default -> {
			}
		}
		if (holding && dig.stage != Stage.LAY) {
			// (picked up again somehow mid-dig: put down once more)
			KitchenCompat.throwAt(corpse, mob.position());
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(top.getX() + 0.5, top.getY() - 0.5, top.getZ() + 0.5);
		if (now % SWING_EVERY < Undertakers.STEP && dig.stage != Stage.LAY) {
			swing(level, mob);
			BlockState soil = level.getBlockState(dig.stage == Stage.DIG_BOTTOM ? lower : upper);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, soil.isAir() ? Blocks.DIRT.defaultBlockState() : soil),
				top.getX() + 0.5, top.getY() + 0.1, top.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.1);
			level.playSound(null, top, dig.stage == Stage.FILL ? SoundEvents.GRAVEL_PLACE : SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL,
				0.8F, 0.8F + level.getRandom().nextFloat() * 0.3F);
		}
		if (now < dig.stageEnd) {
			return Result.WORKING;
		}
		switch (dig.stage) {
			case DIG_TOP -> {
				if (!diggable(level, top)) {
					return Result.FAILED;
				}
				if (!level.getBlockState(top).isAir()) {
					// (the grass over it is pulled up first)
					level.destroyBlock(top, false);
				}
				level.destroyBlock(upper, false);
				dig.stage = Stage.DIG_BOTTOM;
				dig.stageEnd = now + DIG_TICKS;
			}
			case DIG_BOTTOM -> {
				if (level.getBlockState(lower).isAir() || !level.getBlockState(lower).is(BlockTags.MINEABLE_WITH_SHOVEL)) {
					// (no second spit of soil here: the first goes back in)
					level.setBlockAndUpdate(upper, Graves.soilAround(level, upper));
					return Result.FAILED;
				}
				level.destroyBlock(lower, false);
				dig.stage = Stage.TAKE_UP;
				dig.stageEnd = now + TAKE_UP_TICKS;
			}
			case LAY -> {
				dig.stage = Stage.FILL;
				dig.stageEnd = now + FILL_TICKS;
			}
			case FILL -> {
				// the soil back over it, and the body's in the ground for good
				level.setBlockAndUpdate(lower, Graves.soilAround(level, lower));
				corpse.discard();
				level.setBlockAndUpdate(upper, Blocks.COARSE_DIRT.defaultBlockState());
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COARSE_DIRT.defaultBlockState()),
					top.getX() + 0.5, top.getY() + 0.1, top.getZ() + 0.5, 16, 0.35, 0.1, 0.35, 0.1);
				level.playSound(null, top, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.NEUTRAL, 1.0F, 0.8F);
				return Result.DONE;
			}
			default -> {
			}
		}
		return Result.WORKING;
	}

	/** {@code mob} is near enough the pit's mouth to dig, without standing on it (it would fall in). */
	static boolean atMouth(PathfinderMob mob, BlockPos top) {
		double d = Bearers.horizontalDistSqr(mob, top);
		return d <= GRAVESIDE * GRAVESIDE && d >= 0.6 * 0.6;
	}

	/** Where to walk to dig at {@code top}: the mouth itself from afar, a block beside it once standing on it. */
	static BlockPos approach(PathfinderMob mob, BlockPos top) {
		if (Bearers.horizontalDistSqr(mob, top) < 0.6 * 0.6) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos by = top.relative(side);
				BlockState there = mob.level().getBlockState(by);
				if (there.isAir() || there.canBeReplaced()) {
					return by;
				}
			}
		}
		return top;
	}
}
