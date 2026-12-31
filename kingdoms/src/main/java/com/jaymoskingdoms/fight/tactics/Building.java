package com.jaymoskingdoms.fight.tactics;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * Mobs that build their own way: a horde's builders ({@link HordeKinds}) and every mob that finds a way ({@link FindAWay}).
 * With no way to where it's going a mob makes one: up under itself for a target above it or a wall in its way (it jumps,
 * and lays the block it left at the top of the jump), a step ahead for a target higher and further off (and up onto it),
 * or the floor ahead over a gap. Only what it carries, and only where the caller has checked mob griefing.
 *
 * <p>What it carries is a {@link Supply}: a horde's builder keeps its blocks in the off hand where they can be seen
 * ({@link #offHand}); the humanoids that find a way carry theirs unseen ({@link FindAWay#carry}). What's built stays.
 */
public final class Building {
	/** It lays a block no more often than this (ticks). */
	public static final int BUILD_EVERY = 10;
	/** It builds up when where it's going is this much higher; it pillars rather than stairs when that's this near (flat). */
	public static final double BUILD_RISE = 1.5, PILLAR_NEAR = 2.0;
	/** A jump that hasn't topped out in this long (ticks) is given up. */
	public static final int PILLAR_TICKS = 16;

	/** Where a builder's blocks come from. */
	public interface Supply {
		/** The block it lays next, or null when it has none left. */
		@Nullable BlockState peek();

		/** One of them is laid. */
		void take();

		/** The hand it swings as it lays one. */
		default InteractionHand hand() {
			return InteractionHand.OFF_HAND;
		}
	}

	/** A pillaring builder: the block it jumped from (to lay under itself at the top of the jump), when it jumped, and (if the caller ticks it) what it lays. */
	private record Pillar(BlockPos from, long at, @Nullable Supply supply) {
	}

	/** Each builder's next block may be laid at this tick. */
	private static final Map<Mob, Long> NEXT_BUILD = new WeakHashMap<>();
	private static final Map<Mob, Pillar> PILLAR = new WeakHashMap<>();

	private Building() {
	}

	/** Forgets every builder (a server stopping). */
	public static void clear() {
		NEXT_BUILD.clear();
		PILLAR.clear();
	}

	/** {@code mob}'s blocks are the stack in its off hand. */
	public static Supply offHand(Mob mob) {
		return new Supply() {
			@Override
			public @Nullable BlockState peek() {
				ItemStack blocks = mob.getOffhandItem();
				Block block = Block.byItem(blocks.getItem());
				return blocks.isEmpty() || block == Blocks.AIR ? null : block.defaultBlockState();
			}

			@Override
			public void take() {
				ItemStack blocks = mob.getOffhandItem();
				blocks.shrink(1);
				if (blocks.isEmpty()) {
					mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
				}
			}
		};
	}

	/** Nothing to stand on or bump into there. */
	public static boolean open(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** It's mid-jump, laying a block at the top of it. */
	public static boolean pillaring(Mob mob) {
		return PILLAR.containsKey(mob);
	}

	/**
	 * A builder with no way to where it's going (its path doesn't reach, or it has none) makes one. {@code force}: the caller
	 * has already seen it has no way (or makes no headway along one), so its path isn't looked at again; and a pillar it
	 * starts is finished by {@link #finishPillars} every tick, not by another call of this. True when it did something (began
	 * a jump or laid a block).
	 */
	public static boolean build(ServerLevel level, Mob mob, Vec3 goal, Supply supply, long now, boolean force) {
		BlockState state = supply.peek();
		if (state == null) {
			PILLAR.remove(mob);
			return false;
		}
		// mid-jump: at the top, the block under its feet
		Pillar pillar = PILLAR.get(mob);
		if (pillar != null) {
			if (pillar.supply() != null) {
				// (finished by finishPillars)
				return true;
			}
			if (now - pillar.at() > PILLAR_TICKS || mob.getY() >= pillar.from().getY() + 1.0 && place(level, mob, pillar.from(), state, supply, now)) {
				PILLAR.remove(mob);
			}
			return false;
		}
		if (now < NEXT_BUILD.getOrDefault(mob, 0L) || !mob.onGround() || mob.isInWater()) {
			return false;
		}
		LivingEntity target = mob.getTarget();
		if ((target == null || !target.isAlive()) && !mob.horizontalCollision && !force) {
			// only for someone it's after, or (marching) when it has walked into something
			return false;
		}
		Vec3 to = target != null && target.isAlive() ? target.position() : goal;
		Vec3 here = mob.position();
		double rise = to.y - here.y, flat = Math.hypot(to.x - here.x, to.z - here.z);
		if (flat < 1.5 && rise < BUILD_RISE) {
			return false;
		}
		if (!force) {
			Path path = mob.getNavigation().getPath();
			if (path != null && !path.isDone() && path.canReach()) {
				return false;
			}
		}
		BlockPos feet = mob.blockPosition();
		Direction dir = Direction.getApproximateNearest(to.x - here.x, 0.0, to.z - here.z);
		BlockPos ahead = feet.relative(dir);
		if (rise >= BUILD_RISE) {
			boolean wall = !level.getBlockState(ahead).canBeReplaced();
			if (flat < PILLAR_NEAR || wall) {
				// up: jump straight, and lay the block it left at the top of the jump
				if (level.getBlockState(feet).canBeReplaced() && open(level, feet.above(2))) {
					mob.getNavigation().stop();
					mob.jumpFromGround();
					mob.setDeltaMovement(0.0, mob.getDeltaMovement().y, 0.0);
					PILLAR.put(mob, new Pillar(feet.immutable(), now, force ? supply : null));
					return true;
				}
			} else if (open(level, ahead.above()) && open(level, ahead.above(2)) && place(level, mob, ahead, state, supply, now)) {
				// a step, and up onto it
				mob.jumpFromGround();
				mob.setDeltaMovement(dir.getStepX() * 0.15, mob.getDeltaMovement().y, dir.getStepZ() * 0.15);
				return true;
			}
		} else if (rise > -BUILD_RISE && open(level, ahead) && open(level, ahead.above()) && open(level, ahead.below(2))
			&& level.getBlockState(ahead.below()).canBeReplaced()) {
			// the floor ahead, over a gap
			return place(level, mob, ahead.below(), state, supply, now);
		}
		return false;
	}

	/** Every tick, for the pillars that {@link #build} was called on with {@code force}: the block at the top of the jump. */
	public static void finishPillars(ServerLevel level) {
		if (PILLAR.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		PILLAR.entrySet().removeIf(entry -> {
			Mob mob = entry.getKey();
			Pillar pillar = entry.getValue();
			if (pillar.supply() == null || mob.level() != level) {
				return mob.isRemoved() || !mob.isAlive();
			}
			BlockState state = pillar.supply().peek();
			if (mob.isRemoved() || !mob.isAlive() || state == null || now - pillar.at() > PILLAR_TICKS) {
				return true;
			}
			return mob.getY() >= pillar.from().getY() + 1.0 && place(level, mob, pillar.from(), state, pillar.supply(), now);
		});
	}

	/** Lays one of the blocks it carries at {@code pos}, if there's room. */
	private static boolean place(ServerLevel level, Mob mob, BlockPos pos, BlockState state, Supply supply, long now) {
		if (!level.getBlockState(pos).canBeReplaced() || !level.isUnobstructed(state, pos, CollisionContext.empty())) {
			return false;
		}
		level.setBlock(pos, state, Block.UPDATE_ALL);
		level.gameEvent(mob, GameEvent.BLOCK_PLACE, pos);
		SoundType sound = state.getSoundType();
		level.playSound(null, pos, sound.getPlaceSound(), SoundSource.HOSTILE, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
		mob.swing(supply.hand(), SwingAnimation.DEFAULT, true);
		supply.take();
		NEXT_BUILD.put(mob, now + BUILD_EVERY);
		return true;
	}
}
