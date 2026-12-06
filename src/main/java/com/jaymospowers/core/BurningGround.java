package com.jaymospowers.core;

import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * A meteor's crater keeps burning (Andy, 2026-12-06, his gif: a desert at night strewn with fires on the sand and the lip,
 * smoke drifting up): {@link #light} turns patches of a crater's floor and rim into {@link SmoulderingGroundBlock smouldering
 * ground} and sets a fire on each, which burns there (and smokes, as fire does) for about ten minutes before the patch cools
 * to blackstone. Sand nearby is fused to glass here and there. No fire is set within reach of anything that catches
 * (wood, leaves, plants, wool, and whatever else Fabric's flammable registry names), so none of them can spread; vanilla
 * fire only ever spreads into blocks that catch. Called by the Gravity Meteor, the falling stars and (through
 * Kingdoms' {@code PowersCompat}) Kingdoms' Starfall.
 * <p>
 * Nothing is lit with {@code mobGriefing} off, on a kingdom's or settlement's land ({@link
 * com.jaymospowers.power.zfighter.ZFighterKingdoms#protectedLand}), or, for a player's meteor, where that player couldn't
 * break the block (spawn protection, claims; {@link com.jaymospowers.power.arsenal.ArsenalDamocles#mayBreak}).
 */
public final class BurningGround {
	// ---- tuning ----
	/** Spots tried for each fire wanted (most are turned down: not ground, or something that catches too near). */
	static final int TRIES_PER_FIRE = 4;
	/** No fire within this many blocks to the side, below or above anything that catches (fire spreads 1 out and 4 up, then catches a neighbour). */
	static final int SAFE_SIDE = 2, SAFE_BELOW = 2, SAFE_ABOVE = 5;
	/** Within this far (blocks, beyond the crater's own radius) of a settlement's seat, or on claimed land, nothing is lit. */
	static final double SETTLEMENT_RADIUS = 64.0;
	/** Each fire turns this share of the sand round it to glass, this far out (blocks). */
	static final float SAND_TO_GLASS = 0.35F;
	static final int GLASS_REACH = 1;
	/** The middle of a crater (this many blocks round the centre column) is never lit: a falling star's heart lies there. */
	static final int CLEAR_MIDDLE = 1;

	private BurningGround() {
	}

	/**
	 * Sets about {@code fires} fires on smouldering ground over the crater round {@code centre} (its floor and lip, within
	 * {@code radius} blocks to the side); {@code by} is the player whose meteor it was, or null for one that fell by itself.
	 * Only on loaded land. Returns how many were lit.
	 */
	public static int light(ServerLevel level, BlockPos centre, double radius, int fires, @Nullable ServerPlayer by) {
		if (fires <= 0 || SmoulderingGroundBlock.SMOULDERING_GROUND == null || !level.getGameRules().get(GameRules.MOB_GRIEFING)
			|| by != null && !by.mayBuild()
			|| com.jaymospowers.power.zfighter.ZFighterKingdoms.protectedLand(level, centre, SETTLEMENT_RADIUS + radius)) {
			return 0;
		}
		RandomSource random = level.getRandom();
		int lit = 0;
		for (int i = 0; i < fires * TRIES_PER_FIRE && lit < fires; i++) {
			// evenly over the disc, not bunched in the middle
			double r = radius * Math.sqrt(random.nextDouble());
			double a = random.nextDouble() * Math.PI * 2.0;
			int x = centre.getX() + Mth.floor(Math.cos(a) * r), z = centre.getZ() + Mth.floor(Math.sin(a) * r);
			if (Math.abs(x - centre.getX()) <= CLEAR_MIDDLE && Math.abs(z - centre.getZ()) <= CLEAR_MIDDLE
				|| !Loaded.made(level, x - SAFE_SIDE, z - SAFE_SIDE, x + SAFE_SIDE, z + SAFE_SIDE)) {
				continue;
			}
			BlockPos fire = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
			BlockPos ground = fire.below();
			BlockState state = level.getBlockState(ground);
			if (!level.getBlockState(fire).isAir() || !ground(level, ground, state) || !safe(level, fire)
				|| by != null && !com.jaymospowers.power.arsenal.ArsenalDamocles.mayBreak(by, level, ground, state)) {
				continue;
			}
			level.setBlock(ground, SmoulderingGroundBlock.SMOULDERING_GROUND.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(fire, Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
			glass(level, ground, random, by);
			lit++;
		}
		return lit;
	}

	/** Whether this is ground a fire can be set on: a solid, breakable top, not holding anything, not wet, not already smouldering. */
	private static boolean ground(ServerLevel level, BlockPos pos, BlockState state) {
		return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0.0F
			&& state.isFaceSturdy(level, pos, Direction.UP) && !state.is(SmoulderingGroundBlock.SMOULDERING_GROUND) && !state.is(BlockTags.ORES)
			&& !catches(state);
	}

	/** Whether nothing near {@code fire} could catch, so a fire there stays where it is. */
	private static boolean safe(ServerLevel level, BlockPos fire) {
		for (BlockPos pos : BlockPos.betweenClosed(fire.offset(-SAFE_SIDE, -SAFE_BELOW, -SAFE_SIDE), fire.offset(SAFE_SIDE, SAFE_ABOVE, SAFE_SIDE))) {
			if (catches(level.getBlockState(pos))) {
				return false;
			}
		}
		return true;
	}

	/** Whether fire can take hold of this block: vanilla's flammables, and anything a mod has made so. */
	private static boolean catches(BlockState state) {
		if (state.isAir()) {
			return false;
		}
		if (state.ignitedByLava()) {
			return true;
		}
		FlammableBlockRegistry.Entry entry = FlammableBlockRegistry.getDefaultInstance().get(state.getBlock());
		return entry != null && (entry.getIgniteOdds() > 0 || entry.getBurnOdds() > 0);
	}

	/** Sand round a fire, fused to glass by the heat here and there (only the top of the ground). */
	private static void glass(ServerLevel level, BlockPos ground, RandomSource random, @Nullable ServerPlayer by) {
		for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-GLASS_REACH, -1, -GLASS_REACH), ground.offset(GLASS_REACH, 1, GLASS_REACH))) {
			BlockState state = level.getBlockState(pos);
			if (random.nextFloat() >= SAND_TO_GLASS || !state.is(Blocks.SAND) && !state.is(Blocks.RED_SAND) || !level.getBlockState(pos.above()).isAir()
				|| by != null && !com.jaymospowers.power.arsenal.ArsenalDamocles.mayBreak(by, level, pos, state)) {
				continue;
			}
			level.setBlock(pos, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
		}
	}
}
