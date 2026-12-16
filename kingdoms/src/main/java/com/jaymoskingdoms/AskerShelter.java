package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick d5 (after Mebahel's quest askers, who are kept safe through their own fight; ours are not made untouchable):
 * one who asked you to keep a watch with them ({@link QuestJobs}' defend work, a tale's defence) hangs back and hides while the
 * waves come, as people do in danger, so the work isn't lost to a stray blow. They make for cover near the place kept
 * (under a roof, away from the foes), crouch there once no foe is close, and run on when one comes near. They can still be
 * reached and downed: the watch then fails as before.
 */
public final class AskerShelter {
	/** How far from the place kept they look for cover (blocks), and how many spots they try. */
	static final int COVER_RANGE = 12, TRIES = 24;
	/** A foe this near (blocks) sends them on; with none this near they crouch where they are. */
	static final double TOO_NEAR = 10.0;
	/** Their pace, hurrying. */
	static final double PACE = 0.75;

	private AskerShelter() {
	}

	/** ({@code QuestJobs.defend}, while the waves are on) {@code who} keeps out of {@code foes}' way about {@code kept}. */
	static void keep(ServerLevel level, LivingEntity who, BlockPos kept, List<Mob> foes) {
		if (!(who instanceof PathfinderMob mob) || !mob.isAlive() || Downed.isDowned(mob) || mob.isPassenger()) {
			return;
		}
		Mob nearest = null;
		double best = Double.MAX_VALUE;
		for (Mob foe : foes) {
			if (foe.isAlive() && !Downed.isDowned(foe)) {
				double d = foe.distanceTo(mob);
				if (d < best) {
					best = d;
					nearest = foe;
				}
			}
		}
		boolean close = nearest != null && best <= TOO_NEAR;
		if (!close && covered(level, mob.blockPosition())) {
			// under a roof with nothing close: down low, and still
			mob.setShiftKeyDown(true);
			mob.getNavigation().stop();
			return;
		}
		mob.setShiftKeyDown(false);
		if (!close && !mob.getNavigation().isDone()) {
			// (on the way to cover already)
			return;
		}
		Vec3 spot = cover(level, mob, kept, foes);
		if (spot == null) {
			return;
		}
		if (mob instanceof Villager v) {
			// (a villager's brain walks it: its walk target, as a scene's are)
			v.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
			BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(spot), (float) PACE, 0);
		}
		mob.getNavigation().moveTo(spot.x, spot.y, spot.z, PACE);
	}

	/** Whether {@code at} is under a roof. */
	private static boolean covered(ServerLevel level, BlockPos at) {
		return !level.canSeeSky(at.above());
	}

	/** The best spot to hide near {@code kept}: under a roof if one is near, and as far from the foes as can be. */
	private static @Nullable Vec3 cover(ServerLevel level, PathfinderMob mob, BlockPos kept, List<Mob> foes) {
		Vec3 best = null;
		double bestScore = -Double.MAX_VALUE;
		for (int i = 0; i < TRIES; i++) {
			int x = kept.getX() + mob.getRandom().nextInt(COVER_RANGE * 2 + 1) - COVER_RANGE;
			int z = kept.getZ() + mob.getRandom().nextInt(COVER_RANGE * 2 + 1) - COVER_RANGE;
			BlockPos ground = BlockPos.containing(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			// (indoors: the floor under a roof, searched down from the top of the column a little way)
			BlockPos at = ground;
			for (int dy = 1; dy <= 6; dy++) {
				BlockPos below = ground.below(dy);
				if (level.getBlockState(below).isAir() && level.getBlockState(below.above()).isAir() && level.getBlockState(below.below()).isSolid()) {
					at = below;
					break;
				}
			}
			if (Math.abs(at.getY() - mob.getBlockY()) > 6) {
				continue;
			}
			double score = covered(level, at) ? 20.0 : 0.0;
			double nearestFoe = Double.MAX_VALUE;
			for (Mob foe : foes) {
				nearestFoe = Math.min(nearestFoe, Math.sqrt(foe.distanceToSqr(Vec3.atCenterOf(at))));
			}
			score += Math.min(nearestFoe, 30.0) - 0.3 * Math.sqrt(mob.distanceToSqr(Vec3.atCenterOf(at)));
			if (score > bestScore) {
				bestScore = score;
				best = Vec3.atBottomCenterOf(at);
			}
		}
		return best;
	}
}
