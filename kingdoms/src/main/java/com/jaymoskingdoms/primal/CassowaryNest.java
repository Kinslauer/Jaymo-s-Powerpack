package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** The cassowary's nest: Primal's heap of sticks on the ground, with room for one green egg. Its bird sees to whoever takes it. */
public class CassowaryNest extends HeapedNest {
	public static final BooleanProperty EGG = BooleanProperty.create("egg");
	public static final IntegerProperty HATCH = BlockStateProperties.HATCH;
	private static final VoxelShape FULL = Shapes.or(EMPTY, Block.box(4.0, 4.0, 4.0, 12.0, 14.0, 12.0));

	public CassowaryNest(Properties properties) {
		super(properties);
		this.registerDefaultState(this.rimmed().setValue(EGG, false).setValue(HATCH, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(EGG, HATCH);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(EGG) ? FULL : EMPTY;
	}

	static void lay(ServerLevel level, BlockPos pos) {
		level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(EGG, true).setValue(HATCH, 0));
		level.playSound(null, pos, SoundEvents.CHICKEN_EGG, SoundSource.BLOCKS, 1.0F, 0.6F);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!stack.is(PrimalCassowary.EGG.asItem()) || state.getValue(EGG)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server) {
			lay(server, pos);
			stack.consume(1, player);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!state.getValue(EGG) || !player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			server.setBlockAndUpdate(pos, state.setValue(EGG, false).setValue(HATCH, 0));
			server.playSound(null, pos, SoundEvents.CHICKEN_EGG, SoundSource.BLOCKS, 1.0F, 0.4F);
			player.getInventory().placeItemBackInInventory(new ItemStack(PrimalCassowary.EGG), Prediction.SERVER_ONLY);
			Cassowary.robbed(server, pos, player);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
		super.playerDestroy(level, player, pos, state, entity, tool);
		Cassowary.robbed(level, pos, player);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return state.getValue(EGG);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(EagleNest.HATCH_ODDS) != 0) {
			return;
		}
		int step = state.getValue(HATCH);
		if (step < 2) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.7F, 0.7F + random.nextFloat() * 0.2F);
			level.setBlock(pos, state.setValue(HATCH, step + 1), Block.UPDATE_CLIENTS);
			return;
		}
		level.setBlockAndUpdate(pos, state.setValue(EGG, false).setValue(HATCH, 0));
		CassowaryEgg.hatch(level, pos, DEEP, pos, random);
	}
}
