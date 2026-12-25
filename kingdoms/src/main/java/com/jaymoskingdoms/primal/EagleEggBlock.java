package com.jaymoskingdoms.primal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Primal's eagle eggs, one or two, set down out of a nest: they hatch all the same, unless they're trodden on. */
public class EagleEggBlock extends Block {
	public static final IntegerProperty EGGS = IntegerProperty.create("eggs", 1, 2);
	public static final IntegerProperty HATCH = BlockStateProperties.HATCH;
	/** Walked over, one breaks one time in this many; landed on, one in this many (Primal's). */
	static final int TRODDEN = 100, LANDED_ON = 3;
	private static final VoxelShape ONE = Block.box(3.0, 0.0, 2.0, 9.0, 6.0, 8.0), TWO = Block.box(3.0, 0.0, 2.0, 14.0, 6.0, 14.0);

	final EagleBreed breed;

	public EagleEggBlock(Properties properties, EagleBreed breed) {
		super(properties);
		this.breed = breed;
		this.registerDefaultState(this.stateDefinition.any().setValue(EGGS, 1).setValue(HATCH, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(EGGS, HATCH);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(EGGS) > 1 ? TWO : ONE;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState there = context.getLevel().getBlockState(context.getClickedPos());
		return there.is(this) ? there.setValue(EGGS, 2) : this.defaultBlockState();
	}

	@Override
	protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
		return !context.isSecondaryUseActive() && context.getItemInHand().is(this.asItem()) && state.getValue(EGGS) < 2 || super.canBeReplaced(state, context);
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		if (!entity.isSteppingCarefully()) {
			this.tread(level, state, pos, entity, TRODDEN);
		}
		super.stepOn(level, pos, state, entity);
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double distance) {
		this.tread(level, state, pos, entity, LANDED_ON);
		super.fallOn(level, state, pos, entity, distance);
	}

	private void tread(Level level, BlockState state, BlockPos pos, Entity entity, int odds) {
		if (level instanceof ServerLevel server && entity instanceof LivingEntity living && !EagleNests.eagle(living) && level.getRandom().nextInt(odds) == 0
			&& (entity instanceof Player || server.getGameRules().get(GameRules.MOB_GRIEFING))) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_BREAK, SoundSource.BLOCKS, 0.7F, 0.9F + level.getRandom().nextFloat() * 0.2F);
			this.fewer(server, pos, state);
		}
	}

	/** One less. */
	private void fewer(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.getValue(EGGS) <= 1) {
			level.destroyBlock(pos, false);
		} else {
			level.setBlock(pos, state.setValue(EGGS, 1), Block.UPDATE_CLIENTS);
			level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
		}
	}

	/** Dug up one at a time. */
	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
		super.playerDestroy(level, player, pos, state, entity, tool);
		if (state.getValue(EGGS) > 1) {
			level.setBlock(pos, state.setValue(EGGS, 1), Block.UPDATE_ALL);
		}
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(EagleNest.HATCH_ODDS) != 0) {
			return;
		}
		if (state.getValue(HATCH) < 2) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.7F, 0.9F + random.nextFloat() * 0.2F);
			level.setBlock(pos, state.setValue(HATCH, state.getValue(HATCH) + 1), Block.UPDATE_CLIENTS);
			return;
		}
		level.removeBlock(pos, false);
		EagleNest.hatch(level, pos, 0.0, this.breed, state.getValue(EGGS), null, random);
	}
}
