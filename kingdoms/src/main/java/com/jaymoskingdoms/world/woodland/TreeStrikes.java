package com.jaymoskingdoms.world.woodland;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What lightning and blasts do to trees, from Sable Trees' ideas (Snissac, MIT; none of its code):
 * <ul>
 * <li>Lightning that strikes a natural tree cracks it at the foot (a stump is left) and brings it down with its crown on
 * fire ({@link #struck}), unless a lightning rod stands within {@link #ROD_REACH} of it. Felled's own lying trees take
 * lightning their own way.</li>
 * <li>A blast throws the fallen trees lying round it, those settled as blocks too ({@link #blast}): away from its heart and
 * up, harder the nearer and the lighter the tree. Felled's lying trees are shoved by its own blast handling.</li>
 * </ul>
 */
public final class TreeStrikes {
	/** A lightning rod this near (blocks) keeps a struck tree standing. */
	static final int ROD_REACH = 32;
	/** How far (blocks) down from where a bolt struck, and round it, a tree's wood is looked for. */
	static final int BOLT_DOWN = 12, BOLT_ROUND = 2;
	/**
	 * A blast throws lying trees out to {@link #THROW_REACH} times its radius (at most {@link #THROW_REACH_MOST} blocks), at
	 * most {@link #THROW_MOST} of them: at the heart of a blast of radius 4 a tree of {@link #THROW_LOGS} logs leaves at
	 * {@link #THROW_SPEED} blocks a tick (faster for a bigger blast or a lighter tree), a little up ({@link #THROW_UP}),
	 * tumbling {@link #THROW_TUMBLE} degrees a tick.
	 */
	static final float THROW_REACH = 2.0F, THROW_REACH_MOST = 12.0F;
	static final int THROW_MOST = 6, THROW_LOGS = 6;
	static final double THROW_SPEED = 0.9, THROW_UP = 0.45, THROW_FASTEST = 1.6;
	static final float THROW_TUMBLE = 5.0F;

	private TreeStrikes() {
	}

	/** (LightningBoltMixin) A bolt (not a visual one) struck at {@code at}: a natural tree there comes down burning. */
	public static void struck(ServerLevel level, BlockPos at) {
		BlockPos log = woodUnder(level, at);
		if (log == null) {
			return;
		}
		BlockState state = level.getBlockState(log);
		if (state.hasProperty(BlockStateProperties.AXIS) && state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) {
			log = Trees.trunkOf(level, log);
			if (log == null) {
				return;
			}
		}
		if (Trees.fallen(level, log, level.getBlockState(log)) || SettledTrees.settled(level, log)) {
			return;
		}
		BlockPos foot = Trees.foot(level, log);
		if (rodNear(level, foot)) {
			return;
		}
		List<BlockPos> whole = Trees.trunk(level, foot);
		if (whole.size() < 2 || whole.size() > Trees.FELL_MOST || whole.stream().noneMatch(p -> Trees.natural(level, p))) {
			return;
		}
		// cracked at the foot: what stood on it comes down, a stump left where it stood
		BlockState footLog = level.getBlockState(foot);
		BlockPos above = foot.above();
		if (!level.getBlockState(above).is(BlockTags.LOGS)) {
			return;
		}
		TreeStump.place(level, foot, footLog, new WoodVolume());
		List<BlockPos> logs = Trees.trunk(level, above);
		if (logs.isEmpty()) {
			return;
		}
		List<BlockPos> leaves = Trees.leavesOf(level, logs);
		logs.sort(java.util.Comparator.comparingInt(BlockPos::getY));
		leaves.addAll(FallingTree.hives(level, logs, null));
		float heading = level.getRandom().nextInt(4) * Mth.HALF_PI;
		FallingTree tree = FallingTree.topple(level, above, logs, leaves, heading, null, ItemStack.EMPTY, null);
		if (tree == null) {
			return;
		}
		tree.ignite();
		TreeDeeds.struck(level, foot);
		level.playSound(null, foot, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.4F);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, foot.getX() + 0.5, foot.getY() + 1.0, foot.getZ() + 0.5, 12, 0.3, 0.4, 0.3, 0.02);
	}

	/** The nearest log under (or just round) where a bolt struck, within {@link #BOLT_DOWN}; null if none. */
	private static @Nullable BlockPos woodUnder(ServerLevel level, BlockPos at) {
		for (int dy = 0; dy <= BOLT_DOWN; dy++) {
			BlockPos best = null;
			int bestD = Integer.MAX_VALUE;
			for (int dx = -BOLT_ROUND; dx <= BOLT_ROUND; dx++) {
				for (int dz = -BOLT_ROUND; dz <= BOLT_ROUND; dz++) {
					BlockPos q = at.offset(dx, -dy, dz);
					if (level.getBlockState(q).is(BlockTags.LOGS) && Math.abs(dx) + Math.abs(dz) < bestD) {
						bestD = Math.abs(dx) + Math.abs(dz);
						best = q;
					}
				}
			}
			if (best != null) {
				return best;
			}
			BlockState s = level.getBlockState(at.below(dy));
			if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.canBeReplaced()) {
				// (struck something solid that isn't a tree: the ground, a roof)
				return null;
			}
		}
		return null;
	}

	/** Whether a lightning rod stands within {@link #ROD_REACH} of {@code pos}. */
	static boolean rodNear(ServerLevel level, BlockPos pos) {
		return level.getPoiManager().findClosest(h -> h.is(PoiTypes.LIGHTNING_ROD), pos, ROD_REACH, PoiManager.Occupancy.ANY).isPresent();
	}

	/** (TreeBlastMixin) A blast of {@code radius} at {@code center} throws the fallen trees lying round it. */
	public static void blast(ServerLevel level, Vec3 center, float radius) {
		if (radius < Trees.BLAST_SMALLEST) {
			return;
		}
		double reach = Math.min(THROW_REACH_MOST, radius * THROW_REACH);
		int thrown = 0;
		// those settled as blocks wake first, to be thrown with the rest
		for (int i = 0; i < THROW_MOST; i++) {
			BlockPos settled = SettledTrees.near(level, center, reach, Trees.FELL_MOST);
			if (settled == null || SettledTrees.wake(level, settled) == null) {
				break;
			}
		}
		for (FallingTree tree : FallingTree.lyingNear(level, center, reach)) {
			if (thrown >= THROW_MOST) {
				return;
			}
			Vec3 at = tree.getBoundingBox().getCenter();
			Vec3 off = new Vec3(at.x - center.x, 0.0, at.z - center.z);
			double d = Math.sqrt(tree.getBoundingBox().distanceToSqr(center));
			if (d > reach) {
				continue;
			}
			Vec3 way = off.lengthSqr() < 1.0E-4 ? new Vec3(level.getRandom().nextDouble() - 0.5, 0.0, level.getRandom().nextDouble() - 0.5).normalize()
				: off.normalize();
			int logs = Math.max(1, FallingTree.logs(tree));
			double speed = Math.min(THROW_FASTEST, THROW_SPEED * (radius / 4.0) * (1.0 - d / reach) * Math.sqrt((double)THROW_LOGS / logs));
			if (speed < 0.05) {
				continue;
			}
			FallingTree.hurl(tree, way.scale(speed).add(0.0, THROW_UP * speed + 0.1, 0.0), THROW_TUMBLE, null);
			if (thrown++ == 0) {
				TreeDeeds.thrown(level, center);
			}
		}
	}
}
