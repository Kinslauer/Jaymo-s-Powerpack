package com.jaymospowers.core.wounds;

import com.jaymospowers.core.Carry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-03, of a heap of the fallen lying through each other): "dead bodies still seem to be clipping, can they
 * ALL have collision?". The downed lie their length along the ground ({@code LimbBoxes}: the head ahead and the feet
 * behind, or the other way on their back), well past the narrow standing box the game pushes people apart by, so two
 * who went down side by side lay one through the other. Each tick a downed mob lying across another downed body is eased
 * off it, sideways along the ground, until their lengths only touch: half the way each, or all the way if the other is a
 * player (whose own client moves them). Jaymo's Kitchen's bodies (corpses, the limp) lie on top of the downed instead.
 */
final class DownedSpacing {
	/** How far from where they stand the head lies, and the feet the other way (of the standing height, as LimbBoxes). */
	private static final double HEAD = 0.32, FEET = 0.5;
	/** How wide a lying body is to either side of its length (of the standing height: the shoulders). */
	private static final double HALF_WIDTH = 0.125;
	/** The most a body is eased in one tick (blocks), and how far off others are looked for. */
	private static final double MAX_EASE = 0.06, REACH = 2.5;
	/** Bodies further apart than this up or down (blocks) are on different floors. */
	private static final double FLOOR_GAP = 0.6;

	private DownedSpacing() {
	}

	/** Whether {@code entity} is someone downed lying their length on the ground. */
	static boolean lying(Entity entity) {
		return entity instanceof LivingEntity living && living.isAlive() && Downed.isDowned(living) && !Carry.isCarried(living)
			&& !DownedLie.satAgainst(living) && !living.isPassenger();
	}

	/** {@code mob}, downed, is eased off any other downed body it lies across. */
	static void step(ServerLevel level, Mob mob) {
		if (!lying(mob)) {
			return;
		}
		double[] me = length(mob);
		double ex = 0.0, ez = 0.0;
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(REACH, FLOOR_GAP, REACH),
			e -> e != mob && lying(e))) {
			if (Math.abs(other.getY() - mob.getY()) > FLOOR_GAP) {
				continue;
			}
			double[] them = length(other);
			double[] gap = gap(me, them);
			double need = me[4] + them[4];
			double apart = Math.sqrt(gap[0] * gap[0] + gap[1] * gap[1]);
			if (apart >= need) {
				continue;
			}
			double dx, dz;
			if (apart < 1.0E-4) {
				// (lying exactly one on the other: off to the side, the one made first stays)
				double side = mob.getId() > other.getId() ? 1.0 : -1.0;
				dx = -(me[3] - me[1]) * side;
				dz = (me[2] - me[0]) * side;
				double l = Math.sqrt(dx * dx + dz * dz);
				if (l < 1.0E-6) {
					dx = side;
					dz = 0.0;
				} else {
					dx /= l;
					dz /= l;
				}
			} else {
				dx = gap[0] / apart;
				dz = gap[1] / apart;
			}
			double share = other instanceof Player || !(other instanceof Mob) ? 1.0 : 0.5;
			ex += dx * (need - apart) * share;
			ez += dz * (need - apart) * share;
		}
		double ease = Math.sqrt(ex * ex + ez * ez);
		if (ease < 1.0E-3) {
			return;
		}
		if (ease > MAX_EASE) {
			ex *= MAX_EASE / ease;
			ez *= MAX_EASE / ease;
		}
		mob.move(MoverType.SELF, new Vec3(ex, 0.0, ez));
	}

	/** Where {@code body} lies along the ground: head end x z, feet end x z, and how wide either side. */
	private static double[] length(LivingEntity body) {
		double tall = body.getDimensions(Pose.STANDING).height();
		double yaw = Math.toRadians(body.yBodyRot);
		double sign = Downed.crawls(body) ? 1.0 : -1.0;
		double ax = -Math.sin(yaw) * sign, az = Math.cos(yaw) * sign;
		double head = HEAD * tall, feet = FEET * tall;
		return new double[] {body.getX() + ax * head, body.getZ() + az * head, body.getX() - ax * feet, body.getZ() - az * feet,
			HALF_WIDTH * tall};
	}

	/** From the nearest point of {@code b}'s length to the nearest of {@code a}'s (x, z), along the ground. */
	private static double[] gap(double[] a, double[] b) {
		// nearest points between two segments (a0-a1, b0-b1) on the ground
		double ux = a[2] - a[0], uz = a[3] - a[1], vx = b[2] - b[0], vz = b[3] - b[1];
		double wx = a[0] - b[0], wz = a[1] - b[1];
		double aa = ux * ux + uz * uz, bb = ux * vx + uz * vz, cc = vx * vx + vz * vz, dd = ux * wx + uz * wz, ee = vx * wx + vz * wz;
		double den = aa * cc - bb * bb;
		double s = den < 1.0E-9 ? 0.0 : clamp((bb * ee - cc * dd) / den);
		double t = cc < 1.0E-9 ? 0.0 : (bb * s + ee) / cc;
		if (t < 0.0 || t > 1.0) {
			t = clamp(t);
			s = aa < 1.0E-9 ? 0.0 : clamp((bb * t - dd) / aa);
		}
		double px = a[0] + ux * s, pz = a[1] + uz * s, qx = b[0] + vx * t, qz = b[1] + vz * t;
		return new double[] {px - qx, pz - qz};
	}

	private static double clamp(double v) {
		return v < 0.0 ? 0.0 : v > 1.0 ? 1.0 : v;
	}
}
