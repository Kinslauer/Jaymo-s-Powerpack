package com.jaymoskingdoms.bomd;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The geometry and small helpers Bosses of Mass Destruction's bosses use, after Maelstrom's {@code MathUtils},
 * {@code VecUtils}, {@code RandomUtils}, {@code ProjectileThrower} and {@code VanillaCopies} (LGPL-3.0, miyo6032; Maelstrom
 * is bundled in that mod), rewritten for 26.3.
 */
public final class BomdMath {
	public static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1), UNIT = new Vec3(1, 1, 1);

	private BomdMath() {
	}

	/** {@code v} turned {@code degrees} about {@code axis} (Rodrigues' rotation). */
	public static Vec3 rotate(Vec3 v, Vec3 axis, double degrees) {
		Vec3 k = axis.normalize();
		double a = Math.toRadians(degrees), cos = Math.cos(a), sin = Math.sin(a);
		return v.scale(cos).add(k.cross(v).scale(sin)).add(k.scale(k.dot(v) * (1 - cos)));
	}

	/** {@code v} with its part along {@code normal} taken out. */
	public static Vec3 flat(Vec3 v, Vec3 normal) {
		double len = normal.lengthSqr();
		return len == 0 ? v : v.subtract(normal.scale(v.dot(normal) / len));
	}

	/** {@code points} points on a circle of {@code radius} about {@code axis} (through the origin). */
	public static List<Vec3> circle(double radius, int points, Vec3 axis) {
		Vec3 n = axis.normalize();
		Vec3 side = n.cross(Math.abs(n.y) > 0.99 ? X : Y).normalize().scale(radius);
		List<Vec3> out = new ArrayList<>(points);
		for (int i = 0; i < points; i++) {
			out.add(rotate(side, n, 360.0 * i / points));
		}
		return out;
	}

	public static void circle(double radius, int points, Vec3 axis, Consumer<Vec3> each) {
		circle(radius, points, axis).forEach(each);
	}

	/** {@code points} points evenly from {@code from} to {@code to}, with their index. */
	public static void line(Vec3 from, Vec3 to, int points, BiConsumer<Vec3, Integer> each) {
		if (points <= 1) {
			each.accept(from, 0);
			return;
		}
		Vec3 step = to.subtract(from).scale(1.0 / (points - 1));
		for (int i = 0; i < points; i++) {
			each.accept(from.add(step.scale(i)), i);
		}
	}

	/** The block offsets of a flat disc of {@code radius} (y 0). */
	public static List<Vec3> blockCircle(double radius) {
		int r = (int) radius;
		double sq = radius * radius;
		List<Vec3> out = new ArrayList<>();
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				if (x * x + z * z <= sq) {
					out.add(new Vec3(x, 0, z));
				}
			}
		}
		return out;
	}

	/** The blocks on a straight line from {@code from} to {@code to}, both ends in. */
	public static List<BlockPos> blocksInLine(BlockPos from, BlockPos to) {
		int dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
		int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
		List<BlockPos> out = new ArrayList<>(steps + 1);
		for (int i = 0; i <= steps; i++) {
			double t = steps == 0 ? 0 : (double) i / steps;
			BlockPos p = BlockPos.containing(from.getX() + 0.5 + dx * t, from.getY() + 0.5 + dy * t, from.getZ() + 0.5 + dz * t);
			if (out.isEmpty() || !out.get(out.size() - 1).equals(p)) {
				out.add(p);
			}
		}
		return out;
	}

	/** A random vector each of whose parts is in -1..1. */
	public static Vec3 randVec(RandomSource random) {
		return new Vec3(random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1, random.nextDouble() * 2 - 1);
	}

	public static double range(RandomSource random, double min, double max) {
		return min + random.nextDouble() * (max - min);
	}

	public static int sign(RandomSource random) {
		return random.nextBoolean() ? 1 : -1;
	}

	public static float pitch(RandomSource random) {
		return 0.8F + random.nextFloat() * 0.4F;
	}

	/** The smallest of {@code steps} above {@code n} (or the last). */
	public static float step(float n, float[] steps) {
		float best = Float.MAX_VALUE;
		float last = Float.MIN_VALUE;
		for (float s : steps) {
			if (s > n && s < best) {
				best = s;
			}
			last = Math.max(last, s);
		}
		return best == Float.MAX_VALUE ? last : best;
	}

	/** Heals {@code mob} by up to {@code amount} but never past the next of its health milestones (so a stage it passed stays passed). */
	public static void cappedHeal(LivingEntity mob, float[] milestones, float amount) {
		if (!mob.isAlive()) {
			return;
		}
		float target = step(mob.getHealth() / mob.getMaxHealth(), milestones);
		float heal = Mth.clamp(target * mob.getMaxHealth() - mob.getHealth() - 1.0F, 0.0F, amount);
		if (heal > 0) {
			mob.heal(heal);
		}
	}

	/** Throws {@code projectile} (already placed) at {@code target}, aiming a little high to make up for its fall. */
	public static void shoot(Projectile projectile, Vec3 target, float speed, float divergence, double lift) {
		Vec3 d = target.subtract(projectile.position());
		double h = Math.sqrt(d.x * d.x + d.z * d.z) * lift;
		projectile.shoot(d.x, d.y + h, d.z, speed, divergence);
		projectile.level().addFreshEntity(projectile);
	}

	/** Where a player will be soon, from where they've been (the last ten ticks, {@link MoveHistory}). */
	public static Vec3 predict(List<Vec3> past, Vec3 now) {
		if (past.isEmpty()) {
			return now;
		}
		Vec3 sum = Vec3.ZERO;
		for (Vec3 p : past) {
			sum = sum.add(flat(p.subtract(now), Y));
		}
		return sum.scale(-0.5).add(now);
	}

	/** The first block at or below {@code from} (down to {@code depth}) that {@code ground} takes, or {@code from} if none. */
	public static BlockPos groundBelow(Level level, BlockPos from, int depth, Predicate<BlockPos> ground) {
		BlockPos.MutableBlockPos at = from.mutable();
		for (int i = 0; i < depth && at.getY() > level.getMinY(); i++) {
			if (ground.test(at)) {
				return at.immutable();
			}
			at.move(0, -1, 0);
		}
		return from;
	}

	/** Whether {@code box} moved by {@code offset} is clear of blocks. */
	public static boolean fits(Level level, AABB box, Vec3 offset) {
		return level.noCollision(box.move(offset));
	}

	/** Drops {@code total} experience over {@code ticks} ticks, starting {@code delay} ticks from now, each orb where {@code at} says. */
	public static void dripXp(ServerLevel level, Events events, int total, int delay, int ticks, java.util.function.Supplier<Vec3> at) {
		int each = Math.max(1, total / Math.max(1, ticks));
		events.add(delay, ticks, () -> ExperienceOrb.award(level, at.get(), each), () -> false);
	}

	/** The yaw (degrees) that faces along {@code dir}. */
	public static float yaw(Vec3 dir) {
		return (float) Math.toDegrees(Math.atan2(dir.z, dir.x)) - 90.0F;
	}
}
