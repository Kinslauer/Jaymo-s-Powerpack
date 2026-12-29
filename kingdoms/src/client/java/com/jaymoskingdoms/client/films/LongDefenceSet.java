package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.films.LongDefenceGround;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * The ground The Long Defence is fought on, as the drawn film of it has it (Andy chose that film's staging for the game's:
 * "Staged: the same shots and timing as the drawn films, acted by the game's real models, animations and effects"): the
 * Keep on its hill behind you, the road down from its gate past a line of torches, the shallow ford where the road
 * crosses the stream, and beyond the water the wood, tree for tree, with the sorcerer's ground at its far end. All of it
 * is in the stage's measure: {@code f} blocks ahead of where you stand, {@code s} to the side (the camera's side is
 * {@code s > 0}).
 * Its shape is {@link LongDefenceGround}, which the night itself, for whoever goes back to it, has too.
 * <p>
 * It is laid on this screen only, in real blocks ({@link LoreFilmClient#lay} levels the world's own ground first and
 * calls this for each column's height and top, then for the trees, the torches and the Keep), and taken away when the
 * film ends. A column's own number ({@link #roll}) is the same every time, so the place is the same every time.
 */
final class LongDefenceSet extends LongDefenceGround {
	/** A trunk's body (blocks from its middle: nobody walks nearer), one block thick and two; a tree this near the camera's path has a thin trunk, and none stands this near. */
	static final double TRUNK = 0.8, GREAT_TRUNK = 1.55, CAMERA_THIN = 9.0, CAMERA_BARE = 1.7;

	private LongDefenceSet() {
	}

	/**
	 * What grows on a column topped with {@code top}: 0 nothing, 1 short grass, 2 a fern, 3 tall grass. Thin by the road
	 * and thinner still where the fighting is (it would hide the fighters' feet), none where a hero stands, and nothing
	 * tall between the camera and what it looks at ({@link LongDefenceTake#grownBy}).
	 */
	static int grows(double fw, double s, BlockState top) {
		if (!top.is(Blocks.GRASS_BLOCK) && !top.is(Blocks.PODZOL) || fw * fw + s * s < 12.0) {
			return 0;
		}
		for (double[] hearth : LongDefenceTake.HEARTHS) {
			if (LoreFilmClient.distance(fw, s, hearth[0] + 1.5, hearth[1] + 1.5) < 5.0) {
				return 0;
			}
		}
		double n2 = roll(fw, s);
		boolean near = Math.abs(s) < 12.0;
		if (n2 >= (near ? fw > 14.0 && fw < 92.0 && s > -5.0 && s < 9.0 ? 0.03 : 0.15 : 0.34)) {
			return 0;
		}
		int may = LongDefenceTake.grownBy(fw, s);
		return may == 0 ? 0 : may == 2 && n2 < 0.03 && !near ? 3 : may == 2 && top.is(Blocks.PODZOL) && n2 < 0.2 ? 2 : 1;
	}

	// ---- what stands on it ---------------------------------------------------------------------------------------------------

	/** The world's column under the stage's {@code (fw, s)}. */
	private static BlockPos.MutableBlockPos column(LoreFilmClient.Film f, double fw, double s, BlockPos.MutableBlockPos pos) {
		return pos.set(Mth.floor(f.origin.x + f.fwd.x * fw + f.right.x * s), 0, Mth.floor(f.origin.z + f.fwd.z * fw + f.right.z * s));
	}

	/**
	 * The wood: every tree of {@link #TREES} that has laid ground to stand on, built of logs and leaves where it stands
	 * (a spruce in tiers, an oak in a few round boughs; one tall spruce in two has a trunk two blocks thick), and noted on
	 * the film for whoever must walk round it, hang from it or set it alight: {f, s, where its crown starts over the
	 * ground, where it tops out, how far out it reaches, the tick it catches fire, its trunk's middle (f, s), how thick
	 * that is, its number}. None stands in the camera's way, and one whose boughs would hang in it has them start higher
	 * ({@link LongDefenceTake#camera}).
	 */
	static void wood(LoreFilmClient.Film f) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int n = 0; n < TREES.length; n++) {
			Tree tree = TREES[n];
			column(f, tree.f(), tree.s(), pos);
			int x = pos.getX(), z = pos.getZ();
			double ground = f.laid(x, z);
			double[] camera = LongDefenceTake.camera(tree.f(), tree.s());
			int base = (int)ground, tall = tree.tall(), lift = camera[0] < 6.5 ? (int)Math.ceil(camera[1] + 2.4) : 0;
			if (Double.isNaN(ground) || ground != Math.floor(ground) || wet(tree.f(), tree.s()) || tree.f() * tree.f() + tree.s() * tree.s() < 16.0
				|| f.onSeat && LoreFilmClient.seatClear(tree.f(), tree.s()) < 1.0 || camera[0] < CAMERA_BARE || lift > tall - (tree.spruce() ? 4 : 6)) {
				continue;
			}
			Random rnd = new Random(n * 7_919L + 13L);
			// (the first two are the pair the fifth slings himself from: plain tall spruces, their boughs starting high)
			boolean sling = n < 2, big = tall > 15 && rnd.nextBoolean() && !sling && camera[0] > CAMERA_THIN;
			BlockState log = (tree.spruce() ? Blocks.SPRUCE_LOG : rnd.nextBoolean() ? Blocks.DARK_OAK_LOG : Blocks.OAK_LOG).defaultBlockState();
			int wide = big ? 2 : 1, low = grow(tree, big, log, sling ? -Math.max(lift, 5) : lift, rnd, (dx, y, dz, state) -> {
				pos.set(x + dx, base + y, z + dz);
				if (state.getBlock() instanceof LeavesBlock) {
					leaf(f, pos, state);
				} else {
					LoreFilmClient.put(f, pos, state);
				}
			});
			float[] trunk = f.staged(new Vec3(x + wide / 2.0, base, z + wide / 2.0));
			f.trees.add(new double[] {tree.f(), tree.s(), low, tall + (tree.spruce() ? 2.0 : 1.5), tree.spruce() ? 3.0 : 3.6, tree.lit(), trunk[0], trunk[1],
				big ? GREAT_TRUNK : TRUNK, n});
		}
	}

	private static void leaf(LoreFilmClient.Film f, BlockPos pos, BlockState leaves) {
		BlockState there = f.level.getBlockState(pos);
		if (there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty()) {
			LoreFilmClient.put(f, pos, leaves);
		}
	}

	/** The torches up the road from the ford to the gate: a post and a flame on it. */
	static void posts(LoreFilmClient.Film f) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (double[] post : POSTS) {
			double s = road(post[0]) + post[1] * POST_OFF;
			column(f, post[0], s, pos);
			double ground = f.laid(pos.getX(), pos.getZ());
			if (Double.isNaN(ground) || f.onSeat && LoreFilmClient.seatClear(post[0], s) < 1.0) {
				continue;
			}
			int y = Mth.floor(ground);
			LoreFilmClient.put(f, pos.setY(y), Blocks.SPRUCE_FENCE.defaultBlockState());
			LoreFilmClient.put(f, pos.setY(y + 1), Blocks.TORCH.defaultBlockState());
		}
	}

	/** The Keep. Only where the stage lies square to the world (it is turned to, where the film isn't set on a kingdom's own seat, which has a castle already). {@code base}: the height you stand at. */
	static void keep(LoreFilmClient.Film f, int base) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		keep((fw, y, s, state) -> {
			column(f, fw + 0.5, s + 0.5, pos);
			if (f.level.hasChunkAt(pos)) {
				LoreFilmClient.put(f, pos.setY(base + y), state);
			}
		});
	}

	/** Tall grass on {@code pos} and the block over it. */
	static void tallGrass(LoreFilmClient.Film f, BlockPos.MutableBlockPos pos) {
		BlockState low = Blocks.TALL_GRASS.defaultBlockState();
		LoreFilmClient.put(f, pos, low.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
		LoreFilmClient.put(f, pos.move(0, 1, 0), low.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
	}
}
