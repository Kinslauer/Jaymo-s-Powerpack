package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.sounds.AmbientLeavesBlockSoundPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jspecify.annotations.Nullable;

/**
 * Mohknee's broadleaf trees in winter (Andy's Mohknee pick mo-moss: "In winter the trees drop everything and stand
 * black"): the cherry, the oak, the birch, the maple and the ginkgo shed every leaf, a few at a time as the game's random
 * ticks reach them, and stand as bare black boughs till spring, when they leaf again the same way. The firs keep theirs.
 * Only a tree's own leaves (not one a player set down) and only on Mohknee; in a world with no seasons, never.
 * <p>
 * The boughs are a leaves block of their own, so a tree keeps its shape, its reach from the trunk and its decay, and
 * remember which tree they belong to ({@link #TREE}). They let the winter sun through to the ground.
 */
public class WinterBoughs extends LeavesBlock {
	public enum Tree implements StringRepresentable {
		CHERRY, OAK, BIRCH, MAPLE, GINKGO;

		@Override
		public String getSerializedName() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		/** The leaves it grows back, or null. */
		@Nullable Block leaves() {
			return switch (this) {
				case CHERRY -> Blocks.CHERRY_LEAVES;
				case OAK -> Blocks.OAK_LEAVES;
				case BIRCH -> Blocks.BIRCH_LEAVES;
				case MAPLE -> BlossomWilds.MAPLE_LEAVES;
				case GINKGO -> BlossomWilds.GINKGO_LEAVES;
			};
		}

		static @Nullable Tree of(Block leaves) {
			for (Tree t : values()) {
				if (t.leaves() == leaves) {
					return t;
				}
			}
			return null;
		}
	}

	public static final EnumProperty<Tree> TREE = EnumProperty.create("tree", Tree.class);

	WinterBoughs(Properties properties) {
		super(AmbientLeavesBlockSoundPlayer.noAmbientSound(), properties);
		this.registerDefaultState(this.defaultBlockState().setValue(TREE, Tree.CHERRY));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(TREE);
	}

	/** Bare in winter, in leaf the rest of the year; never bare in a world with no seasons. */
	static boolean bare(Level level) {
		return "winter".equals(KitchenCompat.season(level));
	}

	/** {@code state} is one of the leaves that shed (a tree's own, not set down by a player). */
	public static boolean sheds(BlockState state) {
		return state.getBlock() instanceof LeavesBlock && !(state.getBlock() instanceof WinterBoughs) && !state.getValue(PERSISTENT)
			&& Tree.of(state.getBlock()) != null;
	}

	/**
	 * A random tick on leaves that shed, or on bare boughs: they take the season's look, if it isn't theirs already and
	 * they're on Mohknee. Returns whether it changed them.
	 */
	public static boolean season(BlockState state, ServerLevel level, BlockPos pos) {
		if (level.dimension() != Level.OVERWORLD || !Mohknee.on(pos.getX(), pos.getZ())) {
			return false;
		}
		return turn(state, level, pos, bare(level));
	}

	/** Sheds the leaves at {@code pos}, or grows them back ({@code bare} false). Returns whether it changed them. */
	static boolean turn(BlockState state, ServerLevel level, BlockPos pos, boolean bare) {
		BlockState next = null;
		if (bare && sheds(state)) {
			next = BlossomWilds.WINTER_BOUGHS.defaultBlockState().setValue(TREE, Tree.of(state.getBlock()));
		} else if (!bare && state.getBlock() instanceof WinterBoughs) {
			Block leaves = state.getValue(TREE).leaves();
			next = leaves == null ? null : leaves.defaultBlockState();
		}
		if (next == null) {
			return false;
		}
		next = next.setValue(DISTANCE, state.getValue(DISTANCE)).setValue(PERSISTENT, state.getValue(PERSISTENT)).setValue(WATERLOGGED, state.getValue(WATERLOGGED));
		level.setBlock(pos, next, Block.UPDATE_CLIENTS);
		return true;
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return !state.getValue(PERSISTENT);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (this.decaying(state)) {
			super.randomTick(state, level, pos, random);
			return;
		}
		season(state, level, pos);
	}

	@Override
	protected int getLightDampening(BlockState state) {
		return 0;
	}
}
