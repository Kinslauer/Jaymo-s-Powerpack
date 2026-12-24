package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.Loaded;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The bounding run (Andy's pick de_leap, after Primal's deer): a shy deer on the run, or stealing in to a field, clears a
 * fence, a log or a wall up to {@link #RISE_MOST} blocks high, and a stream up to {@link #STREAM_MOST} blocks across, where
 * there's room to land. Asked every tick, but only for the few deer that are running ({@code ShyDeer}'s runs); each look
 * reads a dozen blocks at most.
 */
public final class DeerLeap {
	/** What it steps up without a leap, and the highest it clears (blocks; a fence is one and a half). */
	static final double RISE_LEAST = 1.01, RISE_MOST = 2.05;
	static final int STREAM_MOST = 3;
	/** A leap's upward push over a wall (some two and a half blocks high) and over a stream, and how long each is in the air (ticks). */
	static final double UP = 0.66, UP_STREAM = 0.46;
	static final int STREAM_AIR = 11, AIR_MOST = 30;
	/** How fast it goes forward over a wall (blocks a tick). */
	static final double FORWARD = 0.3;

	/** A leap under way: which way, how fast, and when it began (game time). */
	private record Leap(Vec3 way, double pace, long since) {
	}

	private static final Map<Mob, Leap> LEAPS = new WeakHashMap<>();

	private DeerLeap() {
	}

	public static void clear() {
		LEAPS.clear();
	}

	/** Every tick: the deer in the air on a leap in {@code level} are carried on, or land. */
	public static void tick(ServerLevel level, long now) {
		if (LEAPS.isEmpty()) {
			return;
		}
		for (Mob deer : List.copyOf(LEAPS.keySet())) {
			if (deer.level() == level) {
				carry(deer, now);
			}
		}
	}

	/** Whether {@code deer} is in the air on a leap. */
	public static boolean leaping(Mob deer) {
		return LEAPS.containsKey(deer);
	}

	private static void carry(Mob deer, long now) {
		Leap leap = LEAPS.get(deer);
		if (leap == null) {
			return;
		}
		long age = now - leap.since;
		if (age > 2 && deer.onGround() || age > AIR_MOST || deer.isInWater() || !deer.isAlive()) {
			LEAPS.remove(deer);
			if (deer instanceof BreedDeer breed) {
				breed.setLeaping(false);
			}
			return;
		}
		// (held to its way: brushing the fence on the way up would otherwise stop it dead)
		deer.setDeltaMovement(leap.way.x * leap.pace, deer.getDeltaMovement().y, leap.way.z * leap.pace);
		deer.needsSync = true;
	}

	/** {@code deer}, on its way to {@code goal}, leaps what's in front of it if it can. True if it did. */
	public static boolean leap(ServerLevel level, Mob deer, Vec3 goal, long now) {
		if (!deer.onGround() || deer.isInWater() || deer.isBaby()) {
			return false;
		}
		Vec3 way = goal.subtract(deer.position()).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0) {
			return false;
		}
		way = way.normalize();
		int feet = Mth.floor(deer.getY() + 0.2);
		BlockPos here = BlockPos.containing(deer.getX(), feet, deer.getZ());
		double half = deer.getBbWidth() / 2.0;
		if (!Loaded.made(level, here.getX() - 6, here.getZ() - 6, here.getX() + 6, here.getZ() + 6)) {
			return false;
		}
		for (double out = half + 0.35; out <= half + 1.35; out += 0.5) {
			BlockPos at = BlockPos.containing(deer.getX() + way.x * out, feet, deer.getZ() + way.z * out);
			if (at.equals(here)) {
				continue;
			}
			double top = top(level, at) - deer.getY();
			if (top > RISE_LEAST && top <= RISE_MOST) {
				return clear(level, here, 2, 4) && landing(level, deer, way, out, feet) && go(deer, way, UP, FORWARD, now);
			}
			if (top > RISE_MOST) {
				return false;
			}
			if (top < 0.5 && level.getFluidState(at.below()).is(FluidTags.WATER) || level.getFluidState(at).is(FluidTags.WATER)) {
				return stream(level, deer, way, out, feet, now);
			}
		}
		return false;
	}

	/** The far bank within {@link #STREAM_MOST} blocks: over it goes. */
	private static boolean stream(ServerLevel level, Mob deer, Vec3 way, double out, int feet, long now) {
		for (double far = out + 1.0; far <= out + STREAM_MOST + 0.5; far += 0.5) {
			BlockPos at = BlockPos.containing(deer.getX() + way.x * far, feet, deer.getZ() + way.z * far);
			if (level.getFluidState(at).isEmpty() && level.getFluidState(at.below()).isEmpty() && Math.abs(top(level, at) - deer.getY()) <= 1.0
				&& clear(level, at, 1, 3)) {
				return go(deer, way, UP_STREAM, (far + 0.6) / STREAM_AIR, now);
			}
		}
		return false;
	}

	/** Room over the thing, and dry ground no more than four blocks down behind it. */
	private static boolean landing(ServerLevel level, Mob deer, Vec3 way, double out, int feet) {
		if (!clear(level, BlockPos.containing(deer.getX() + way.x * out, feet, deer.getZ() + way.z * out), 2, 4)) {
			return false;
		}
		BlockPos behind = BlockPos.containing(deer.getX() + way.x * (out + 1.2), feet, deer.getZ() + way.z * (out + 1.2));
		if (!clear(level, behind, 2, 4)) {
			return false;
		}
		for (int down = 2; down >= -4; down--) {
			BlockPos p = behind.above(down);
			if (level.getFluidState(p).is(FluidTags.LAVA)) {
				return false;
			}
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static boolean clear(ServerLevel level, BlockPos feet, int from, int to) {
		for (int y = from; y < to; y++) {
			BlockPos p = feet.above(y);
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** The height of what stands in {@code at}'s column, from the block under it to two over it (well below: nothing there). */
	private static double top(ServerLevel level, BlockPos at) {
		for (int y = 2; y >= -1; y--) {
			BlockPos p = at.above(y);
			VoxelShape shape = level.getBlockState(p).getCollisionShape(level, p);
			if (!shape.isEmpty()) {
				return p.getY() + shape.max(Direction.Axis.Y);
			}
		}
		return at.getY() - 4.0;
	}

	private static boolean go(Mob deer, Vec3 way, double up, double pace, long now) {
		LEAPS.put(deer, new Leap(way, pace, now));
		deer.setYRot((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F);
		deer.setDeltaMovement(way.x * pace, up, way.z * pace);
		deer.needsSync = true;
		if (deer instanceof BreedDeer breed) {
			breed.setLeaping(true);
		}
		return true;
	}
}
