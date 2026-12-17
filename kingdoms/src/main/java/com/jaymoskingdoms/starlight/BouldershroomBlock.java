package com.jaymoskingdoms.starlight;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Upstream's bouldershroom: a small pink mushroom that grows on any face of a cave's rock (not on a huge mushroom). Bone meal
 * may grow it into a huge bouldershroom: a winding stem out from the rock, turning up to a broad domed cap, with roots hanging
 * from stem and cap ({@link #grow}, which the caves' worldgen uses too).
 */
public class BouldershroomBlock extends AmethystClusterBlock implements BonemealableBlock {
	/** Its size (height and inset, in pixels), as upstream's six-pixel cube. */
	static final float HEIGHT = 6.0F, INSET = 5.0F;
	/** Bone meal's odds of growing it huge, as upstream. */
	static final float GROW_CHANCE = 0.4F;
	/** The huge one's stem length and cap radius (both kept as {@code [min, max)}), and the odds of roots under stem and cap. */
	static final int STEM_MIN = 6, STEM_MAX = 12, CAP_MIN = 4, CAP_MAX = 7, STEM_ROOT_ODDS = 8, CAP_ROOT_ODDS = 5, KNOB_ODDS = 8;

	public BouldershroomBlock(BlockBehaviour.Properties properties) {
		super(HEIGHT, INSET, properties);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		Direction facing = state.getValue(FACING);
		BlockPos on = pos.relative(facing.getOpposite());
		BlockState onState = level.getBlockState(on);
		return onState.isFaceSturdy(level, on, facing) && !(onState.getBlock() instanceof HugeMushroomBlock);
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		return random.nextFloat() < GROW_CHANCE;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state, BonemealSource source) {
		level.removeBlock(pos, false);
		if (!grow(level, random, pos, state.getValue(FACING))) {
			level.setBlock(pos, state, Block.UPDATE_ALL);
		}
	}

	private static boolean free(BlockState state) {
		return (state.isAir() || state.canBeReplaced()) && !(state.getBlock() instanceof LiquidBlock);
	}

	private static int between(RandomSource random, int min, int max) {
		return min + random.nextInt(max - min);
	}

	/**
	 * Grows a huge bouldershroom from {@code origin} outward ({@code facing}) from the rock behind it, as upstream; nothing if
	 * anything is in the way.
	 */
	public static boolean grow(LevelAccessor level, RandomSource random, BlockPos origin, Direction facing) {
		BlockPos on = origin.relative(facing.getOpposite());
		if (!level.getBlockState(on).isFaceSturdy(level, on, facing)) {
			return false;
		}
		Set<BlockPos> stem = new HashSet<>();
		List<BlockPos> stemOrder = new ArrayList<>();
		List<Direction> sideways = new ArrayList<>();
		for (Direction d : Direction.values()) {
			if (d.getAxis() != facing.getAxis()) {
				sideways.add(d);
			}
		}
		int height = between(random, STEM_MIN, STEM_MAX);
		int toTurn = random.nextInt(height / 3) + 2;
		BlockPos.MutableBlockPos pos = origin.mutable();
		for (int i = 0; i < height; i++) {
			if (!free(level.getBlockState(pos))) {
				return false;
			}
			if (stem.add(pos.immutable())) {
				stemOrder.add(pos.immutable());
			}
			if (toTurn <= 0) {
				Direction turn = sideways.get(random.nextInt(sideways.size()));
				int length = random.nextInt(height / 3) + 2;
				for (int j = 0; j < length; j++) {
					pos.move(turn);
					if (!free(level.getBlockState(pos))) {
						return false;
					}
					if (stem.add(pos.immutable())) {
						stemOrder.add(pos.immutable());
					}
				}
				toTurn = random.nextInt(height / 3) + 2;
			}
			pos.move(facing);
			toTurn--;
		}
		pos.move(facing.getOpposite());
		int radius = between(random, CAP_MIN, CAP_MAX);
		Direction capFacing = facing != Direction.DOWN ? Direction.UP : Direction.DOWN;
		// a stem growing out sideways turns up until its cap is clear of it
		if (capFacing == Direction.UP && facing != Direction.UP) {
			boolean clear = false;
			for (int h = 0; h < height && !clear; h++) {
				pos.move(Direction.UP);
				clear = true;
				for (int i = -radius; i <= radius && clear; i++) {
					for (int j = -radius; j <= radius; j++) {
						if (i * i + j * j <= radius * radius && stem.contains(pos.offset(i, 0, j))) {
							clear = false;
							break;
						}
					}
				}
				if (!free(level.getBlockState(pos))) {
					return false;
				}
				if (stem.add(pos.immutable())) {
					stemOrder.add(pos.immutable());
				}
			}
			if (!clear) {
				return false;
			}
		}
		Set<BlockPos> cap = new HashSet<>(), fullCap = new HashSet<>();
		List<BlockPos> capOrder = new ArrayList<>();
		for (int layer = radius; layer > 0; layer -= 2) {
			for (int i = -layer; i <= layer; i++) {
				for (int j = -layer; j <= layer; j++) {
					if (i * i + j * j > layer * layer) {
						continue;
					}
					BlockPos at = pos.offset(i, 0, j);
					boolean hollow = layer == radius && i * i + j * j <= (layer - 2) * (layer - 2);
					if (!hollow) {
						if (!free(level.getBlockState(at))) {
							return false;
						}
						if (cap.add(at)) {
							capOrder.add(at);
						}
						if (layer != radius) {
							for (Direction d : Direction.values()) {
								BlockPos knob = at.relative(d);
								if (random.nextInt(KNOB_ODDS) == 0 && d != capFacing.getOpposite() && free(level.getBlockState(knob))
									&& !stem.contains(knob) && cap.add(knob)) {
									capOrder.add(knob);
								}
							}
						}
					}
					fullCap.add(at);
				}
			}
			pos.move(capFacing);
		}
		for (BlockPos at : stemOrder) {
			BlockState state = Starlight.BOULDERSHROOM_STEM.defaultBlockState();
			for (Direction d : Direction.values()) {
				if (stem.contains(at.relative(d)) || cap.contains(at.relative(d))) {
					state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), false);
				}
			}
			level.setBlock(at, state, Block.UPDATE_ALL);
			if (random.nextInt(STEM_ROOT_ODDS) == 0) {
				roots(level, at, between(random, 1, 4), stem, cap);
			}
		}
		for (BlockPos at : capOrder) {
			BlockState state = Starlight.BOULDERSHROOM_BLOCK.defaultBlockState()
				.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(capFacing.getOpposite()), false);
			for (Direction d : Direction.values()) {
				BlockPos next = at.relative(d);
				if (stem.contains(next) || cap.contains(next) || fullCap.contains(next)) {
					state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d), false);
				}
			}
			level.setBlock(at, state, Block.UPDATE_ALL);
			if (random.nextInt(CAP_ROOT_ODDS) == 0) {
				roots(level, at, between(random, 2, 7), stem, cap);
			}
		}
		return true;
	}

	/** Hangs roots up to {@code length} long under {@code from}, as far as there's room. */
	private static void roots(LevelAccessor level, BlockPos from, int length, Set<BlockPos> stem, Set<BlockPos> cap) {
		int room = 0;
		for (int i = 1; i <= length; i++) {
			BlockPos below = from.below(i);
			if (stem.contains(below) || cap.contains(below) || !free(level.getBlockState(below))) {
				break;
			}
			room++;
		}
		for (int i = 1; i <= room; i++) {
			level.setBlock(from.below(i), (i == room ? Starlight.BOULDERSHROOM_ROOTS : Starlight.BOULDERSHROOM_ROOTS_PLANT).defaultBlockState(),
				Block.UPDATE_ALL);
		}
	}
}
