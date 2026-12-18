package com.jaymoskingdoms;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * (siege-ladder) A siege ladder (our own): one long ladder, carried as a single item and stood against a wall's face in
 * one go, from the ground at its foot to a rung past the wall's top (at most {@link #MOST} rungs). It stands on its foot,
 * not on the wall: knock out its foot, or any rung, and what's above falls. Whoever breaks a rung gets the whole ladder
 * back (one item). From the top of the wall, a defender can use it with an empty hand to push it over (it falls whole and
 * can be picked up below).
 */
public final class SiegeLadder {
	/** The most rungs one ladder has, the fewest walls it's worth standing against, how far down it looks for its foot. */
	public static final int MOST = 12, FEWEST = 2, FOOT_DROP = 4;

	public static Block BLOCK;
	public static Item ITEM;

	private SiegeLadder() {
	}

	static void register() {
		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("siege_ladder"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, blockKey, new Rung(BlockBehaviour.Properties.of().strength(0.6F).sound(SoundType.LADDER)
			.noOcclusion().pushReaction(PushReaction.DESTROY).ignitedByLava().setId(blockKey)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("siege_ladder"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new Carried(new Item.Properties().stacksTo(4).setId(itemKey)));
	}

	/**
	 * Where a ladder would stand against the wall whose face {@code face} looks out at {@code at}: the rungs from its foot
	 * up, or null if there's no footing, no wall worth climbing, or the wall's too tall for it.
	 */
	public static @Nullable BlockPos[] fit(LevelReader level, BlockPos at, Direction face) {
		if (!face.getAxis().isHorizontal()) {
			return null;
		}
		BlockPos foot = at;
		for (int i = 0; i < FOOT_DROP && free(level, foot.below()); i++) {
			foot = foot.below();
		}
		if (!free(level, foot) || !level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) {
			return null;
		}
		int walls = 0;
		for (int n = 0; n < MOST; n++) {
			BlockPos rung = foot.above(n);
			if (!free(level, rung)) {
				return null;
			}
			BlockPos behind = rung.relative(face.getOpposite());
			if (level.getBlockState(behind).isFaceSturdy(level, behind, face)) {
				walls++;
				continue;
			}
			// past the wall's top: this is the last rung, if the wall was worth it
			if (walls < FEWEST) {
				return null;
			}
			BlockPos[] rungs = new BlockPos[n + 1];
			for (int i = 0; i <= n; i++) {
				rungs[i] = foot.above(i);
			}
			return rungs;
		}
		return null;
	}

	/** Stands a ladder against the wall facing {@code face} at {@code at}. True if it went up. */
	public static boolean raise(Level level, BlockPos at, Direction face) {
		BlockPos[] rungs = fit(level, at, face);
		if (rungs == null) {
			return false;
		}
		BlockState rung = BLOCK.defaultBlockState().setValue(LadderBlock.FACING, face);
		for (BlockPos pos : rungs) {
			level.setBlock(pos, rung.setValue(LadderBlock.WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER)), Block.UPDATE_ALL);
		}
		level.playSound(null, rungs[0], SoundEvents.LADDER_PLACE, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.playSound(null, rungs[rungs.length - 1], SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 1.0F, 0.8F);
		return true;
	}

	/** Takes the whole ladder that {@code pos} is a rung of down, and leaves it (one item) at its foot. */
	public static void takeDown(Level level, BlockPos pos, boolean drop) {
		BlockPos foot = pos;
		while (level.getBlockState(foot.below()).is(BLOCK)) {
			foot = foot.below();
		}
		BlockPos top = top(level, pos);
		// from the top down, so no rung is left standing on a missing one for a tick
		for (BlockPos p = top; p.getY() >= foot.getY(); p = p.below()) {
			level.setBlock(p, level.getFluidState(p).createLegacyBlock(), Block.UPDATE_ALL);
		}
		if (drop) {
			Block.popResource(level, foot, new ItemStack(ITEM));
		}
	}

	/** The top rung of the ladder {@code pos} is a rung of. */
	static BlockPos top(LevelReader level, BlockPos pos) {
		BlockPos top = pos;
		while (level.getBlockState(top.above()).is(BLOCK)) {
			top = top.above();
		}
		return top;
	}

	private static boolean free(LevelReader level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.canBeReplaced() && (state.getFluidState().isEmpty() || state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource());
	}

	/** A rung of a standing siege ladder. */
	static final class Rung extends LadderBlock {
		Rung(BlockBehaviour.Properties properties) {
			super(properties);
		}

		/** It stands on the rung below it, or on the ground at its foot. */
		@Override
		protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
			BlockState below = level.getBlockState(pos.below());
			return below.is(this) && below.getValue(FACING) == state.getValue(FACING) || below.isFaceSturdy(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
			BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
			if (state.getValue(WATERLOGGED)) {
				ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
			}
			if (direction == Direction.DOWN && !this.canSurvive(state, level, pos)) {
				ticks.scheduleTick(pos, this, 1);
			}
			return state;
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			if (!this.canSurvive(state, level, pos)) {
				// the rungs above follow, a tick apart
				level.destroyBlock(pos, false);
			}
		}

		/** Broken by a player: the whole ladder comes down, and they get it back. */
		@Override
		public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
			if (!level.isClientSide()) {
				// the rest of it, above and below; this rung goes as the player breaks it
				for (BlockPos p = top(level, pos); p.getY() > pos.getY(); p = p.below()) {
					level.setBlock(p, level.getFluidState(p).createLegacyBlock(), Block.UPDATE_ALL);
				}
				for (BlockPos p = pos.below(); level.getBlockState(p).is(this); p = p.below()) {
					level.setBlock(p, level.getFluidState(p).createLegacyBlock(), Block.UPDATE_ALL);
				}
				if (!player.isCreative()) {
					Block.popResource(level, pos, new ItemStack(ITEM));
				}
			}
			return super.playerWillDestroy(level, pos, state, player);
		}

		/** From the wall's top (above its last rung, off it): pushed over, it falls whole. */
		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			BlockPos top = top(level, pos);
			if (player.onClimbable() || player.getY() < top.getY() + 0.5) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide()) {
				takeDown(level, pos, true);
				level.playSound(null, top, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.7F);
			}
			return InteractionResult.SUCCESS;
		}
	}

	/** The ladder carried: used on a wall's face, it stands there. */
	static final class Carried extends Item {
		Carried(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			Level level = context.getLevel();
			BlockPos at = context.getClickedPos().relative(context.getClickedFace());
			if (fit(level, at, context.getClickedFace()) == null) {
				if (context.getPlayer() != null && !level.isClientSide()) {
					context.getPlayer().sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.siege_ladder.no_fit").withStyle(ChatFormatting.GRAY));
				}
				return InteractionResult.FAIL;
			}
			if (!level.isClientSide()) {
				raise(level, at, context.getClickedFace());
				context.getItemInHand().consume(1, context.getPlayer());
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
			tooltip.accept(Component.translatable("item.jaymoskingdoms.siege_ladder.tip").withStyle(ChatFormatting.GRAY));
		}
	}
}
