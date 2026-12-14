package com.jaymoskingdoms.bomd;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import com.jaymoskingdoms.Fx;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The Staff of Suppression (Bosses of Mass Destruction's {@code MobWardBlock} and {@code TripleBlockPart}; LGPL-3.0,
 * miyo6032): a staff three blocks tall, set as one and broken as one, with a blue flame curling round its head. No mob
 * spawns of itself within 64 blocks of it ({@link EndArena#wardTurnsAway}). It drops itself from its foot.
 */
public class MobWardBlock extends Block {
	public static final MapCodec<MobWardBlock> CODEC = simpleCodec(MobWardBlock::new);
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<Part> PART = EnumProperty.create("triple_part", Part.class);
	static final VoxelShape TOP_SHAPE = Block.box(5, 0, 5, 11, 16, 11);
	static final VoxelShape SHAFT = Block.box(6, 0, 6, 10, 16, 10);

	public enum Part implements StringRepresentable {
		TOP, MIDDLE, BOTTOM;

		@Override
		public String getSerializedName() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	public MobWardBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, Part.BOTTOM));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART);
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		Level level = context.getLevel();
		if (pos.getY() < level.getMaxY() - 2 && level.getBlockState(pos.above()).canBeReplaced(context)
			&& level.getBlockState(pos.above(2)).canBeReplaced(context)) {
			return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection()).setValue(PART, Part.BOTTOM);
		}
		return null;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		level.setBlock(pos.above(), state.setValue(PART, Part.MIDDLE), 3);
		level.setBlock(pos.above(2), state.setValue(PART, Part.TOP), 3);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		Part part = state.getValue(PART);
		BlockState air = Blocks.AIR.defaultBlockState();
		boolean same = neighbour.is(this);
		if (direction == Direction.UP && part != Part.TOP) {
			Part want = part == Part.BOTTOM ? Part.MIDDLE : Part.TOP;
			return same && neighbour.getValue(PART) == want ? state.setValue(FACING, neighbour.getValue(FACING)) : air;
		}
		if (direction == Direction.DOWN && part != Part.BOTTOM) {
			Part want = part == Part.TOP ? Part.MIDDLE : Part.BOTTOM;
			return same && neighbour.getValue(PART) == want ? state.setValue(FACING, neighbour.getValue(FACING)) : air;
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos below = pos.below();
		BlockState under = level.getBlockState(below);
		return state.getValue(PART) == Part.BOTTOM ? under.isFaceSturdy(level, below, Direction.UP) : under.is(this);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(PART) == Part.TOP ? TOP_SHAPE : SHAFT;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(PART) == Part.TOP && random.nextInt(3) == 0) {
			double a = random.nextDouble() * Math.PI * 2.0, r = 0.3 + random.nextDouble() * 0.1;
			level.addParticle(Fx.mote(0x5AA0FF, 0.6F), pos.getX() + 0.5 + Math.sin(a) * r, pos.getY() + 0.25 + random.nextDouble() * 0.25,
				pos.getZ() + 0.5 + Math.cos(a) * r, 0.0, 0.03, 0.0);
		}
	}
}
