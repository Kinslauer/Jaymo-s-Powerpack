package com.jaymospowers.combat.strings;

import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a blow of the string goes (Andy's Spirit of Fight picks m4 and q5, 2026-12-18: "i like the realistic hitbox
 * approach", "build it for every weapon now"): instead of a cone in front, a blow takes in only what its weapon passes
 * through, read from the swing it's drawn with.
 * <ul>
 * <li><b>A thrust</b> (a stab, a lunge, a jab, the hammer's ram) goes along where you look: what's within
 * {@link #THRUST_HALF} of that line.</li>
 * <li><b>A chop</b> (an overhead, a slam, a vertical cut, an uppercut) comes down or up in a narrow upright plane ahead:
 * what's within {@link #CHOP_HALF} either side of it, at any height down to the ground.</li>
 * <li><b>A sweep</b> (a horizontal cut, a swipe, a hook; anything else) goes round in front, {@link #SWEEP_ARC} degrees each
 * way, at body height ({@link #SWEEP_LOW} to {@link #SWEEP_HIGH} above your feet): it reaches whoever is on the side it
 * starts from first and the far side last, over {@link #SWEEP_TICKS} ticks ({@link #delay}).</li>
 * </ul>
 * A swing that misses on screen misses, and the lock-on no longer pulls a blow onto its foe: the foe must be in its path.
 * Turning blows (the whirlwind's turns) still take in everyone round about. NPCs' own swings are as they were.
 */
public final class SwingPath {
	// ===== the knobs ================================================================================================
	/** A thrust: how far either side of the line it reaches (blocks, from the body's edge). */
	public static final double THRUST_HALF = 0.55;
	/** A chop: how far either side of its plane (blocks, from the body's edge). */
	public static final double CHOP_HALF = 0.75;
	/** A sweep: how far round either side of ahead (degrees), and how high it goes (blocks above your feet). */
	public static final double SWEEP_ARC = 80.0, SWEEP_LOW = 0.4, SWEEP_HIGH = 2.1;
	/**
	 * How long a sweep takes from one side of its arc to the other (ticks): the far side is reached this much later. Long
	 * enough that the blade is seen coming across the view ({@link SwingArc}).
	 */
	public static final int SWEEP_TICKS = 6;
	// ================================================================================================================

	/** The way a blow goes. */
	public enum Shape {
		THRUST, CHOP, SWEEP
	}

	/** A blow's path: its shape, and for a sweep which way round it goes (+1 from your right to your left, -1 the other way). */
	public record Path(Shape shape, int way) {
	}

	private SwingPath() {
	}

	/** The path of the blow {@code player} is throwing now, from the swing it's drawn with (or a bare fist's jab, or a sweep). */
	public static Path of(ServerPlayer player) {
		String drawn = com.jaymospowers.compat.BetterCombatClash.drawn(player);
		int hand = player.getMainArm() == HumanoidArm.LEFT ? -1 : 1;
		if (drawn == null) {
			return new Path(player.getMainHandItem().isEmpty() ? Shape.THRUST : Shape.SWEEP, hand);
		}
		String name = drawn.toLowerCase(Locale.ROOT);
		if (has(name, "stab", "thrust", "pierce", "jab", "lunge", "_ram", "poke", "cross", "straight", "impale")) {
			return new Path(Shape.THRUST, hand);
		}
		if (has(name, "vertical", "chop", "slam", "overhead", "smash", "downward", "upper", "rising", "cleave", "hammer_fist", "stomp")) {
			return new Path(Shape.CHOP, hand);
		}
		// (a sweep named for its side goes toward that side)
		int way = name.contains("left") ? 1 : name.contains("right") ? -1 : hand;
		return new Path(Shape.SWEEP, way);
	}

	private static boolean has(String name, String... words) {
		for (String word : words) {
			if (name.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code target}, within reach, lies on {@code path} from {@code player}'s eye looking {@code look}. */
	public static boolean on(ServerPlayer player, LivingEntity target, Path path, Vec3 eye, Vec3 look) {
		AABB box = target.getBoundingBox();
		Vec3 centre = box.getCenter();
		double half = (box.getXsize() + box.getZsize()) * 0.25;
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();
		double tx = centre.x - eye.x, tz = centre.z - eye.z;
		double along = tx * flat.x + tz * flat.z;
		// (sideways off the line ahead, flat on the ground)
		double side = Math.abs(tx * flat.z - tz * flat.x) - half;
		return switch (path.shape()) {
			case THRUST -> along > -half && thrustOff(box, eye, look) <= THRUST_HALF;
			case CHOP -> along > -half && side <= CHOP_HALF;
			case SWEEP -> {
				double feet = player.getY();
				if (box.maxY < feet + SWEEP_LOW || box.minY > feet + SWEEP_HIGH) {
					yield false;
				}
				yield Math.abs(angle(flat, tx, tz, half)) <= SWEEP_ARC;
			}
		};
	}

	/** How far {@code box} lies off the line from {@code eye} along {@code look} (blocks, 0 if the line goes through it). */
	private static double thrustOff(AABB box, Vec3 eye, Vec3 look) {
		Vec3 centre = box.getCenter();
		double t = Math.max(0.0, centre.subtract(eye).dot(look));
		Vec3 onLine = eye.add(look.scale(t));
		Vec3 nearest = new Vec3(Mth.clamp(onLine.x, box.minX, box.maxX), Mth.clamp(onLine.y, box.minY, box.maxY),
			Mth.clamp(onLine.z, box.minZ, box.maxZ));
		return nearest.distanceTo(onLine);
	}

	/** How far round from ahead {@code (tx, tz)} lies (degrees; to the right is plus), its body's width allowed for. */
	private static double angle(Vec3 flat, double tx, double tz, double half) {
		double along = tx * flat.x + tz * flat.z;
		double right = -tx * flat.z + tz * flat.x;
		double distance = Math.hypot(along, right);
		double angle = Math.toDegrees(Math.atan2(right, along));
		double allow = distance < 1.0E-3 ? 180.0 : Math.toDegrees(Math.atan(half / distance));
		return Math.signum(angle) * Math.max(0.0, Math.abs(angle) - allow);
	}

	/**
	 * The ticks after the first of them that a sweep reaches {@code target} ({@code firstShare}: how far round the sweep the
	 * first one it reaches stands, 0 to 1). 0 for a thrust or a chop: they land on all at once.
	 */
	public static int delay(ServerPlayer player, LivingEntity target, Path path, Vec3 look, double firstShare) {
		if (path.shape() != Shape.SWEEP) {
			return 0;
		}
		return (int) Math.round(Math.max(0.0, share(player, target, path, look) - firstShare) * SWEEP_TICKS);
	}

	/** How far round its sweep {@code target} stands, 0 (where it starts) to 1 (where it ends). */
	public static double share(ServerPlayer player, LivingEntity target, Path path, Vec3 look) {
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : flat.normalize();
		Vec3 centre = target.getBoundingBox().getCenter();
		Vec3 eye = player.getEyePosition();
		double tx = centre.x - eye.x, tz = centre.z - eye.z;
		double along = tx * flat.x + tz * flat.z;
		double right = -tx * flat.z + tz * flat.x;
		double angle = Math.toDegrees(Math.atan2(right, along));
		// (a sweep toward the left starts on the right: plus angles first)
		double from = path.way() > 0 ? SWEEP_ARC : -SWEEP_ARC;
		return Mth.clamp(Math.abs(angle - from) / (2.0 * SWEEP_ARC), 0.0, 1.0);
	}

	/** The one of {@code a} and {@code b} a sweep reaches first, for sorting (null-safe on neither). */
	static int order(ServerPlayer player, Path path, Vec3 look, @Nullable LivingEntity a, @Nullable LivingEntity b) {
		if (a == null || b == null) {
			return 0;
		}
		return Double.compare(share(player, a, path, look), share(player, b, path, look));
	}
}
