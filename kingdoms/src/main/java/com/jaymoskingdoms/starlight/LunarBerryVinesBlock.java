package com.jaymoskingdoms.starlight;

import java.util.function.Supplier;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.CaveVinesPlantBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Upstream's berry vines: vanilla's cave vines that bear lunar berries in place of glow berries (picked by hand, as glow
 * berries are; the berries plant them again). This is the growing tip; {@link Plant} is the stem.
 */
public class LunarBerryVinesBlock extends CaveVinesBlock {
	private final Supplier<Block> body;

	public LunarBerryVinesBlock(Supplier<Block> body, BlockBehaviour.Properties properties) {
		super(properties);
		this.body = body;
	}

	@Override
	protected Block getBodyBlock() {
		return this.body.get();
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		return pick(state, level, pos, player);
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return new ItemStack(Starlight.LUNAR_BERRIES);
	}

	/** As vanilla's picking of glow berries, with lunar berries. */
	static InteractionResult pick(BlockState state, Level level, BlockPos pos, Player player) {
		if (!state.getValue(CaveVines.BERRIES)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel) {
			Block.popResource(level, pos, new ItemStack(Starlight.LUNAR_BERRIES));
			BlockState picked = state.setValue(CaveVines.BERRIES, false);
			level.setBlock(pos, picked, Block.UPDATE_CLIENTS);
			level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, picked));
			level.playSound(null, pos, SoundEvents.CAVE_VINES_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 0.8F + level.getRandom().nextFloat() * 0.4F);
		}
		return InteractionResult.SUCCESS;
	}

	/** The stem. */
	public static class Plant extends CaveVinesPlantBlock {
		private final Supplier<Block> head;

		public Plant(Supplier<Block> head, BlockBehaviour.Properties properties) {
			super(properties);
			this.head = head;
		}

		@Override
		protected GrowingPlantHeadBlock getHeadBlock() {
			return (GrowingPlantHeadBlock) this.head.get();
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			return pick(state, level, pos, player);
		}

		@Override
		protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
			return new ItemStack(Starlight.LUNAR_BERRIES);
		}
	}
}
