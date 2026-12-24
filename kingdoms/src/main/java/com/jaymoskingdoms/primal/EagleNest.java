package com.jaymoskingdoms.primal;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Primal's nest: sticks heaped up, joining into one with those beside it, with up to two eggs in it that crack and hatch in
 * their own time. An empty hand takes an egg out and an egg in hand is laid in; its birds see to a thief
 * ({@link EagleNests#robbed}).
 */
public class EagleNest extends Block {
	static final Map<Direction, BooleanProperty> SIDES = Map.of(Direction.NORTH, PipeBlock.NORTH, Direction.EAST, PipeBlock.EAST,
		Direction.SOUTH, PipeBlock.SOUTH, Direction.WEST, PipeBlock.WEST);
	public static final IntegerProperty EGGS = IntegerProperty.create("eggs", 0, 2);
	public static final IntegerProperty HATCH = BlockStateProperties.HATCH;
	public static final EnumProperty<EagleBreed> BIRD = EnumProperty.create("bird", EagleBreed.class);
	/** How deep it is (blocks). */
	static final double DEEP = 0.25;
	/** An egg moves on a step at one random tick in this many (Primal's; three steps, about half an hour in all). */
	static final int HATCH_ODDS = 10;

	private static final VoxelShape EMPTY = Block.box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);
	private static final VoxelShape ONE = Shapes.or(EMPTY, Block.box(4.0, 4.0, 3.0, 8.0, 10.0, 7.0));
	private static final VoxelShape TWO = Shapes.or(ONE, Block.box(9.0, 4.0, 9.0, 13.0, 10.0, 13.0));

	public EagleNest(Properties properties) {
		super(properties);
		BlockState state = this.stateDefinition.any().setValue(EGGS, 0).setValue(HATCH, 0).setValue(BIRD, EagleBreed.HARPY);
		for (BooleanProperty side : SIDES.values()) {
			state = state.setValue(side, true);
		}
		this.registerDefaultState(state);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST, EGGS, HATCH, BIRD);
	}

	/** Whether a nest at {@code pos} shows its rim toward {@code d}: not against another nest, nor a wall. */
	static boolean rim(LevelReader level, BlockPos pos, Direction d) {
		BlockPos beside = pos.relative(d);
		BlockState there = level.getBlockState(beside);
		return !there.is(PrimalEagles.NEST) && !there.isFaceSturdy(level, beside, d.getOpposite());
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return EagleNests.sides(context.getLevel(), context.getClickedPos(), this.defaultBlockState());
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos under = pos.below();
		BlockState on = level.getBlockState(under);
		return on.isFaceSturdy(level, under, Direction.UP, SupportType.CENTER) || on.is(net.minecraft.tags.BlockTags.LEAVES);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighbour,
		BlockState neighbourState, RandomSource random) {
		if (direction == Direction.DOWN && !state.canSurvive(level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		return direction.getAxis().isHorizontal() ? state.setValue(SIDES.get(direction), rim(level, pos, direction)) : state;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		BlockState out = state;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			out = out.setValue(SIDES.get(rotation.rotate(d)), state.getValue(SIDES.get(d)));
		}
		return out;
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		BlockState out = state;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			out = out.setValue(SIDES.get(mirror.mirror(d)), state.getValue(SIDES.get(d)));
		}
		return out;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(EGGS)) {
			case 0 -> EMPTY;
			case 1 -> ONE;
			default -> TWO;
		};
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return EMPTY;
	}

	// ---- eggs ------------------------------------------------------------------------------------------------------------

	static void lay(ServerLevel level, BlockPos pos, EagleBreed breed, int eggs) {
		level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(EGGS, eggs).setValue(HATCH, 0).setValue(BIRD, breed));
		level.playSound(null, pos, SoundEvents.CHICKEN_EGG, SoundSource.BLOCKS, 1.0F, 0.8F);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		EagleBreed breed = PrimalEagles.breedOf(stack);
		int eggs = state.getValue(EGGS);
		if (breed == null || eggs >= 2 || eggs == 1 && state.getValue(BIRD) != breed) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level instanceof ServerLevel server) {
			// (a second egg starts the clutch over)
			lay(server, pos, breed, eggs + 1);
			stack.consume(1, player);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		int eggs = state.getValue(EGGS);
		if (eggs == 0 || !player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			ItemStack egg = new ItemStack(PrimalEagles.egg(state.getValue(BIRD)));
			server.setBlockAndUpdate(pos, state.setValue(EGGS, eggs - 1).setValue(HATCH, eggs == 1 ? 0 : state.getValue(HATCH)));
			server.playSound(null, pos, SoundEvents.CHICKEN_EGG, SoundSource.BLOCKS, 1.0F, 0.4F);
			player.getInventory().placeItemBackInInventory(egg, net.minecraft.util.Prediction.SERVER_ONLY);
			EagleNests.robbed(server, pos, player);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, @Nullable BlockEntity entity, ItemStack tool) {
		super.playerDestroy(level, player, pos, state, entity, tool);
		EagleNests.robbed(level, pos, player);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return state.getValue(EGGS) > 0;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (random.nextInt(HATCH_ODDS) != 0) {
			return;
		}
		int step = state.getValue(HATCH);
		if (step < 2) {
			level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.7F, 0.9F + random.nextFloat() * 0.2F);
			level.setBlock(pos, state.setValue(HATCH, step + 1), Block.UPDATE_CLIENTS);
			return;
		}
		level.setBlockAndUpdate(pos, state.setValue(EGGS, 0).setValue(HATCH, 0));
		hatch(level, pos, DEEP, state.getValue(BIRD), state.getValue(EGGS), pos, random);
	}

	/** {@code eggs} of them open at {@code pos}, {@code up} over its floor. Their nest is {@code nest}, if they're in one. */
	static void hatch(ServerLevel level, BlockPos pos, double up, EagleBreed breed, int eggs, @Nullable BlockPos nest, RandomSource random) {
		level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 0.7F, 0.9F + random.nextFloat() * 0.2F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, PrimalEagles.egg(breed).defaultBlockState()), pos.getX() + 0.5, pos.getY() + up + 0.2,
			pos.getZ() + 0.5, 12, 0.2, 0.1, 0.2, 0.05);
		EntityType<?> type = breed.type();
		for (int i = 0; i < eggs; i++) {
			if (type != null && type.create(level, EntitySpawnReason.BREEDING) instanceof Mob chick) {
				chick.setBaby(true);
				chick.snapTo(pos.getX() + 0.35 + i * 0.3, pos.getY() + up, pos.getZ() + 0.35 + i * 0.3, random.nextFloat() * 360.0F, 0.0F);
				EagleNests.own(chick, nest);
				level.addFreshEntity(chick);
			}
		}
	}
}
