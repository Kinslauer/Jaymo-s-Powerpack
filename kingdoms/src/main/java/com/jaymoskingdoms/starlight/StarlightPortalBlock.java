package com.jaymoskingdoms.starlight;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The Starlight Portal (upstream's {@code ESPortalBlock}): the inside of an upright diamond of portal-frame blocks
 * ({@link Starlight#PORTAL_FRAME}, chiseled voidstone), from 2 to 10 blocks from centre to tip, lit with the Orb of
 * Prophecy. Stand in it for four seconds (at once in creative) and it takes you to the Starlight, or from the Starlight
 * back to the overworld, to a portal there ({@link StarlightGate}) or a new one it builds. Break any of the frame and the
 * portal goes out.
 * <p>
 * Upstream draws the portal with its own starfield shader; here it is a still, glowing pane with upstream's animated
 * texture.
 */
public class StarlightPortalBlock extends Block implements Portal {
	/** How bright the portal glows. */
	public static final int LIGHT = 11;
	/** Ticks a player stands in the portal before it takes them (creative players go at once). */
	public static final int WAIT = 80;
	/** The frame's size, centre to tip: smallest and largest the orb lights. */
	public static final int MIN_SIZE = 2, MAX_SIZE = 10;

	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	/** The middle block of a portal: the one a new arrival is sent to. */
	public static final BooleanProperty CENTER = BooleanProperty.create("center");
	public static final IntegerProperty SIZE = IntegerProperty.create("size", 0, 20);
	private static final VoxelShape X_SHAPE = Block.box(0.0, 0.0, 6.0, 16.0, 16.0, 10.0);
	private static final VoxelShape Z_SHAPE = Block.box(6.0, 0.0, 0.0, 10.0, 16.0, 16.0);

	public StarlightPortalBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(CENTER, false).setValue(SIZE, MIN_SIZE));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, CENTER, SIZE);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? X_SHAPE : Z_SHAPE;
	}

	/** The two ways along the portal's face, for its axis. */
	private static Direction[] sides(Direction.Axis axis) {
		return axis == Direction.Axis.X ? new Direction[] {Direction.EAST, Direction.WEST} : new Direction[] {Direction.NORTH, Direction.SOUTH};
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction,
		BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		Direction.Axis axis = state.getValue(AXIS);
		Direction[] sides = sides(axis);
		for (Direction d : new Direction[] {sides[0], sides[1], Direction.UP, Direction.DOWN}) {
			BlockState next = level.getBlockState(pos.relative(d));
			if (!next.is(Starlight.PORTAL_FRAME) && !(next.is(this) && next.getValue(AXIS) == axis)) {
				return Blocks.AIR.defaultBlockState();
			}
		}
		return state;
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean intersects) {
		if (entity.canUsePortal(false)) {
			entity.setAsInsidePortal(this, pos);
		}
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(100) == 0) {
			level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, net.minecraft.sounds.SoundEvents.PORTAL_AMBIENT,
				net.minecraft.sounds.SoundSource.BLOCKS, 0.5F, random.nextFloat() * 0.4F + 0.8F, false);
		}
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return ItemStack.EMPTY;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
			return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
		}
		return state;
	}

	@Override
	public int getPortalTransitionTime(ServerLevel level, Entity entity) {
		return entity instanceof Player player ? (player.isCreative() ? 1 : WAIT) : 0;
	}

	@Override
	public @Nullable TeleportTransition getPortalDestination(ServerLevel level, Entity entity, BlockPos pos) {
		return StarlightGate.destination(level, entity, pos);
	}

	// ---- the diamond -------------------------------------------------------------------------------------------------

	/** A diamond's frame and inside, relative to its bottom tip (frame first; the inside, row by row). */
	private record Diamond(List<BlockPos> frame, List<BlockPos> inside) {
		static Diamond of(Direction.Axis axis, int size) {
			Direction[] sides = sides(axis);
			List<BlockPos> frame = new ArrayList<>(), inside = new ArrayList<>();
			for (int h = -size; h <= size; h++) {
				int hollow = size - Math.abs(h);
				BlockPos row = new BlockPos(0, h + size, 0);
				frame.add(row.relative(sides[0], hollow));
				if (hollow > 0) {
					frame.add(row.relative(sides[1], hollow));
				}
				for (int i = 0; i < hollow; i++) {
					inside.add(row.relative(sides[0], i));
					if (i > 0) {
						inside.add(row.relative(sides[1], i));
					}
				}
			}
			return new Diamond(frame, inside);
		}
	}

	/** Lights the portal in the diamond of frame blocks that {@code framePos} is part of, if there is one: true if it did. */
	public static boolean light(LevelAccessor level, BlockPos framePos) {
		for (Direction.Axis axis : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
			for (int size = MIN_SIZE; size <= MAX_SIZE; size++) {
				Diamond d = Diamond.of(axis, size);
				for (BlockPos f : d.frame()) {
					// suppose the clicked block is this frame block: where would the bottom tip be?
					BlockPos bottom = framePos.subtract(f);
					if (fits(level, d, bottom)) {
						fill(level, d, bottom, axis, size);
						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean fits(LevelAccessor level, Diamond d, BlockPos bottom) {
		for (BlockPos f : d.frame()) {
			if (!level.getBlockState(bottom.offset(f)).is(Starlight.PORTAL_FRAME)) {
				return false;
			}
		}
		for (BlockPos i : d.inside()) {
			BlockState state = level.getBlockState(bottom.offset(i));
			if (!state.isAir() && !state.is(Starlight.STARLIGHT_PORTAL)) {
				return false;
			}
		}
		return true;
	}

	private static void fill(LevelAccessor level, Diamond d, BlockPos bottom, Direction.Axis axis, int size) {
		BlockPos center = bottom.above(size);
		BlockState portal = Starlight.STARLIGHT_PORTAL.defaultBlockState().setValue(AXIS, axis).setValue(SIZE, size);
		// the frame stands first, so no portal block sees a gap beside it and goes out while the rest is placed
		for (BlockPos i : d.inside()) {
			level.setBlock(bottom.offset(i), Starlight.CHISELED_VOIDSTONE.defaultBlockState(), Block.UPDATE_ALL);
		}
		for (BlockPos i : d.inside()) {
			BlockPos at = bottom.offset(i);
			level.setBlock(at, portal.setValue(CENTER, at.equals(center)), Block.UPDATE_ALL);
		}
	}

	/** Builds a new size-2 portal, frame and all, with its bottom tip at {@code bottom}, if the space is all air there: true if it did. */
	public static boolean build(LevelAccessor level, BlockPos bottom, Direction.Axis axis) {
		Diamond d = Diamond.of(axis, MIN_SIZE);
		for (List<BlockPos> part : List.of(d.frame(), d.inside())) {
			for (BlockPos p : part) {
				BlockPos at = bottom.offset(p);
				if (!level.isEmptyBlock(at) || !level.getWorldBorder().isWithinBounds(at)) {
					return false;
				}
			}
		}
		for (BlockPos f : d.frame()) {
			level.setBlock(bottom.offset(f), Starlight.CHISELED_VOIDSTONE.defaultBlockState(), Block.UPDATE_ALL);
		}
		fill(level, d, bottom, axis, MIN_SIZE);
		return true;
	}
}
