package com.jaymospowers.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Whether one can see, or speak to, another past the blocks between them, for hails. Andy (2026-12-18, a cell's iron
 * grate in his clip): "You should also be able to hail npcs behind walls or grates like this." Minecraft's own
 * {@code hasLineOfSight} counts iron bars, fences and glass panes as a wall, so nobody behind a grate could be held by the
 * social lock or hear you. His picks:
 * <ul>
 * <li>g1: anything you can see through doesn't stand between you: iron bars and other grates, fences and gates, chains, glass
 * and panes, leaves, open doors and trapdoors ({@link #seeThrough}). That is {@link #CLEAR}.</li>
 * <li>g2: through a wall one block thick, when they're within {@link #WALL_REACH} blocks, they still hear you and answer, but
 * you can't see them ({@link #WALL}: the dot on them is a hollow ring). Thicker walls stop it ({@link #NONE}).</li>
 * </ul>
 * Kingdoms asks the same of the server's hails through the object share {@link #SHARE}, so the dot and who hears you
 * always agree. Each look is two short walks through the blocks between eye and eye, and eye and body: only for the
 * one hailed, or while the hail key is held.
 */
public final class HailSight {
	/** Nothing but see-through blocks between: seen and heard. */
	public static final int CLEAR = 2;
	/** A thin wall between, close by: heard, not seen. */
	public static final int WALL = 1;
	/** Neither. */
	public static final int NONE = 0;
	/** A wall is heard through only this close (blocks, eye to eye). */
	public static final double WALL_REACH = 6.0;
	/**
	 * The most solid block a line may cross and still count as one block of wall: one block straight on is 1.0, and this
	 * lets a line slant through it by up to about 50 degrees; two blocks of wall are never under it.
	 */
	static final double THIN = 1.6;
	/** The key in Fabric's object share: a {@code ToIntBiFunction<Entity, Entity>} giving {@link #sight}. */
	public static final String SHARE = "jaymospowers:hail_sight";

	private HailSight() {
	}

	/** Puts {@link #sight} in the object share for Kingdoms. */
	public static void init() {
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(SHARE,
			(java.util.function.ToIntBiFunction<Entity, Entity>) HailSight::sight);
	}

	/** {@link #CLEAR}, {@link #WALL} or {@link #NONE}: how {@code from} and {@code to} stand for a hail. */
	public static int sight(Entity from, Entity to) {
		Level level = from.level();
		if (to.level() != level) {
			return NONE;
		}
		Vec3 eye = from.getEyePosition();
		double toEye = solid(level, eye, to.getEyePosition());
		if (toEye <= 0.0) {
			return CLEAR;
		}
		double toBody = solid(level, eye, to.getBoundingBox().getCenter());
		if (toBody <= 0.0) {
			return CLEAR;
		}
		return eye.distanceTo(to.getEyePosition()) <= WALL_REACH && Math.min(toEye, toBody) <= THIN ? WALL : NONE;
	}

	/** Whether {@code from} sees {@code to} past everything see-through between them. */
	public static boolean sees(Entity from, Entity to) {
		return sight(from, to) == CLEAR;
	}

	/** How far the line from {@code a} to {@code b} runs through blocks that stop sight (0 for none). */
	static double solid(BlockGetter level, Vec3 a, Vec3 b) {
		double[] length = {0.0};
		BlockGetter.traverseBlocks(a, b, length, (sum, pos) -> {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !seeThrough(state)) {
				VoxelShape shape = state.getShape(level, pos);
				if (!shape.isEmpty() && shape.clip(a, b, pos) != null) {
					sum[0] += inside(pos, a, b);
				}
			}
			// (null: walk on to the end; the sum is kept in the array)
			return null;
		}, sum -> null);
		return length[0];
	}

	/** How long a stretch of the line from {@code a} to {@code b} lies in block {@code pos}. */
	private static double inside(BlockPos pos, Vec3 a, Vec3 b) {
		AABB cell = new AABB(pos);
		Vec3 in = cell.contains(a) ? a : cell.clip(a, b).orElse(null);
		Vec3 out = cell.contains(b) ? b : cell.clip(b, a).orElse(null);
		return in == null || out == null ? 0.0 : in.distanceTo(out);
	}

	/** Whether a block doesn't stop sight or words (Andy's pick g1). */
	public static boolean seeThrough(BlockState state) {
		if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock) {
			return state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN);
		}
		// (bars, panes, glass, chains, leaves and their like don't occlude; fences and gates do, by their shape, but are open)
		return !state.canOcclude() || state.getBlock() instanceof FenceBlock || state.getBlock() instanceof FenceGateBlock;
	}
}
