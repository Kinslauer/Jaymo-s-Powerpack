package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Speech;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Quakes send folk outdoors (Andy's Disasterpiece picks, n-open; our own twist): the opposite of a tornado. At the jolt,
 * and while it shakes, the villagers round each player in a quake who are under a roof or against a wall run out into
 * the open, well clear of walls ({@link Frights#takeCover} to an open spot), crying out as they go. When it's over, a few
 * of them call out to their neighbours and go to see to the nearest. Anyone who didn't make it out is the rubble's
 * ({@code QuakeRescue}).
 */
public final class QuakeFolk {
	/** Villagers this near a player in a quake run out (blocks), looked at this often while it shakes (ticks), and stay out
	 * this long after (ticks). */
	static final double RANGE = 48.0;
	static final int EVERY = 40, STAY_OUT = 400;
	/** An open spot is looked for this near and far from them (blocks), this many tries; clear of walls this far round. */
	static final int SPOT_NEAREST = 6, SPOT_FARTHEST = 18, SPOT_TRIES = 16, CLEAR = 3;
	/** Lines when they run, and after (lang {@code talk.jaymoskingdoms.quake_out.<n>}, {@code .quake_after.<n>}), heard
	 * this far; the most who call out after. */
	static final int OUT_LINES = 4, AFTER_LINES = 4, AFTER_CALLERS = 3;
	static final double HEARD = 32.0;

	private QuakeFolk() {
	}

	/** The ground jolts or shakes round {@code p}: the folk indoors run out. */
	static void out(ServerLevel level, ServerPlayer p, long now, boolean jolt) {
		if (!jolt && (now + p.getId()) % EVERY != 0) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean cried = false;
		for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(RANGE, 16.0, RANGE),
			v -> v.isAlive() && !v.isSleeping() && !Downed.isDowned(v))) {
			if (!shut(level, v.blockPosition())) {
				continue;
			}
			BlockPos going = Frights.runningTo(v.getUUID());
			if (going != null && !going.equals(v.blockPosition()) && inTheOpen(level, going)) {
				// (on its way out already: a new spot each look would turn it back in its own doorway. One that can't get there
				// is given up by Frights, which has it stay where it is, and then it's sent somewhere else)
				continue;
			}
			BlockPos to = open(level, v.blockPosition(), random);
			if (to == null) {
				continue;
			}
			Frights.takeCover(level, v, to, now + STAY_OUT);
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, 0.9F, 1);
			if (!cried && !v.isBaby()) {
				cried = true;
				Speech.say(level, v, Component.translatable("talk.jaymoskingdoms.quake_out." + random.nextInt(OUT_LINES)), Speech.RED, HEARD);
			}
		}
	}

	/** The quake is over round {@code p}: a few folk call out to the neighbours and go to see to the nearest. */
	static void after(ServerLevel level, ServerPlayer p) {
		RandomSource random = level.getRandom();
		int called = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(RANGE, 16.0, RANGE),
			v -> v.isAlive() && !v.isBaby() && !Downed.isDowned(v))) {
			if (called >= AFTER_CALLERS) {
				break;
			}
			Villager neighbour = null;
			double best = RANGE * RANGE;
			for (Villager n : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(RANGE / 2.0), n -> n != v && n.isAlive())) {
				double d = n.distanceToSqr(v);
				if (d < best && d > 4.0) {
					best = d;
					neighbour = n;
				}
			}
			Speech.say(level, v, Component.translatable("talk.jaymoskingdoms.quake_after." + random.nextInt(AFTER_LINES)), Speech.GOLD, HEARD);
			if (neighbour != null) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, neighbour, 0.6F, 2);
			}
			called++;
		}
	}

	/** Whether someone at {@code pos} is shut in or against a wall: a roof over them, or a wall within reach at head height. */
	private static boolean shut(ServerLevel level, BlockPos pos) {
		if (!level.canSeeSky(pos.above())) {
			return true;
		}
		return !clear(level, pos, 2);
	}

	/** Whether nothing solid stands round {@code pos} within {@code reach}, at feet or head height. */
	private static boolean clear(ServerLevel level, BlockPos pos, int reach) {
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			for (int d = 1; d <= reach; d++) {
				BlockPos at = pos.relative(dir, d);
				if (solid(level, at.above()) || solid(level, at.above(2))) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean solid(ServerLevel level, BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** Whether {@code spot} is under the sky and clear of walls. */
	private static boolean inTheOpen(ServerLevel level, BlockPos spot) {
		return level.canSeeSky(spot) && clear(level, spot.below(), CLEAR);
	}

	/** An open spot near {@code from}: under the sky, on firm ground, clear of walls; null if none is found. */
	private static @Nullable BlockPos open(ServerLevel level, BlockPos from, RandomSource random) {
		for (int i = 0; i < SPOT_TRIES; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = Mth.nextInt(random, SPOT_NEAREST, SPOT_FARTHEST);
			int x = from.getX() + Mth.floor(Math.cos(a) * d), z = from.getZ() + Mth.floor(Math.sin(a) * d);
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos spot = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
			BlockState under = level.getBlockState(spot.below());
			if (Math.abs(spot.getY() - from.getY()) > 6 || !under.getFluidState().isEmpty() || !solid(level, spot.below())) {
				continue;
			}
			if (inTheOpen(level, spot)) {
				return spot;
			}
		}
		return null;
	}
}
