package com.jaymospowers.power.nanite.seed;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Seed Nanites: a pinch of nanites you put into a block (one each) or into a pond (one for the whole body of water, up
 * to {@link #MOST_WATER} blocks of it). Seeded blocks next to each other are one mass. Anyone can put them in; only the
 * one who did, if they have nanites in them too, can then move it: lift it (it follows where you look), set it down or
 * pour it somewhere else, throw it, or send it back. Your own seeded walls and floors open to let you through, and you
 * can walk on your own seeded water.
 */
public final class SeedRules {
	private SeedRules() {
	}

	/** Blocks that can't take seeds even though nothing else here rules them out (a pack can add its own). */
	public static final TagKey<Block> NO_SEEDS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "no_seeds"));

	/** The most water one seed fills (blocks), the most of a mass lifted at once, and how far away you can reach it. */
	public static final int MOST_WATER = 256;
	public static final int MOST_LIFTED = 64;
	public static final double REACH = 24.0;
	/** How close or far a carried mass floats in front of you (blocks), and where it starts. */
	public static final float NEAREST = 2.0F;
	public static final float FARTHEST = 14.0F;
	public static final float CARRY = 4.0F;

	/** Can this player move seeded things at all (nanites of their own, and the power switched on)? */
	public static boolean canControl(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.feature(NanoFeatures.SEEDS) && !player.isSpectator();
	}

	/** Water you can seed: plain water, still (a source block), not water inside another block. */
	public static boolean seedableWater(final BlockState state) {
		return state.is(Blocks.WATER) && state.getFluidState().isSource();
	}

	/**
	 * Can a seed go into this block? Not air or a liquid, nothing that stores things (a chest, a furnace, a sign), nothing
	 * two blocks tall (doors, beds, tall flowers), no pistons, nothing unbreakable, and none of the mod's own blocks.
	 */
	public static boolean seedableBlock(final BlockGetter level, final BlockPos pos, final BlockState state) {
		if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(NanoBlocks.NANITE) || state.hasBlockEntity() || state.is(NO_SEEDS)) {
			return false;
		}
		final Block block = state.getBlock();
		if (block instanceof DoorBlock || block instanceof BedBlock || block instanceof DoublePlantBlock || block instanceof PistonBaseBlock
			|| block instanceof PistonHeadBlock || block instanceof MovingPistonBlock || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
			return false;
		}
		return state.getDestroySpeed(level, pos) >= 0.0F;
	}

	/** A block as it'll sit somewhere else: in water, a block that can hold water does (and out of it, doesn't). */
	public static BlockState settled(final BlockState state, final boolean intoWater) {
		return state.hasProperty(BlockStateProperties.WATERLOGGED) ? state.setValue(BlockStateProperties.WATERLOGGED, intoWater) : state;
	}

	/** What's left where a block was lifted out: the water it was holding, if any, otherwise nothing. */
	public static BlockState leftBehind(final BlockState state) {
		return state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)
			? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
	}

	/**
	 * What a player is looking at from {@code from} to {@code to}, the way the crosshair finds it, except for a block
	 * their head is inside of that they can slip through (leaves, bars, a fence: going through a tree, say). That one
	 * doesn't count, or it would always be the one they're "looking at": the look goes on past it.
	 */
	public static net.minecraft.world.phys.BlockHitResult aim(final net.minecraft.world.level.Level level, final Player player,
		final net.minecraft.world.phys.Vec3 from, final net.minecraft.world.phys.Vec3 to, final net.minecraft.world.level.ClipContext.Fluid fluid) {
		final BlockPos head = BlockPos.containing(from);
		if (!level.getBlockState(head).is(com.jaymospowers.power.nanite.form.SlipRules.THROUGH)) {
			return level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.OUTLINE, fluid, player));
		}
		return level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.OUTLINE, fluid, player) {
			@Override
			public net.minecraft.world.phys.shapes.VoxelShape getBlockShape(final BlockState state, final BlockGetter getter, final BlockPos pos) {
				return pos.equals(head) ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getBlockShape(state, getter, pos);
			}
		});
	}

	/** Can a lifted block (or water) go here: an empty space, water, or something like grass or flowers? */
	public static boolean roomAt(final BlockGetter level, final BlockPos pos) {
		final BlockState there = level.getBlockState(pos);
		return there.isAir() || there.canBeReplaced() && !there.is(NanoBlocks.NANITE);
	}

	/**
	 * Hook for walking on your own seeded water: your own game answers "is this water seeded, and mine?" (the world
	 * leaves it to your game; see BlockStateSlipMixin). Nobody's, until a game sets it.
	 */
	public static volatile java.util.function.BiPredicate<Player, BlockPos> mineWater = (player, pos) -> false;
}
