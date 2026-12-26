package com.jaymospowers.power.zfighter.pod;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * How the ships nobody is at the helm of are flown (raiders' hunters, the Patrol's cutters, the Solmeri's outriders): with the
 * same {@link ShipHandling} as yours, so they have a nose that has to come round before they can shoot, and slide in their turns.
 * Each comes in at what it's after, shooting while its nose is on it, breaks off past it before they touch, runs out, and comes
 * round again. Get behind one and it jinks.
 */
final class SpaceFlyer {
	// ---- tuning ----
	static final ShipHandling.Feel HUNTER = new ShipHandling.Feel(4.8, 3.8, 0.7, 0.85, 0.55, 48.0, 0.07, 0.17, 0.6, 0.07, 0.12, 0.12, 0.010);
	/** It breaks off this near what it's after (blocks), runs out for so long (ticks, a base and a spread) and this far past and to one side of it. */
	static final double BREAK_AT = 42.0, RUN_PAST = 110.0, RUN_WIDE = 90.0;
	static final int RUN_FOR = 34, RUN_SPREAD = 26;
	/** Its nose must be this near what it shoots at (cosine). */
	static final double ON_NOSE = 0.955;
	/** A ship behind it this near, with its nose on it, has it jink, so often (ticks) and so hard (share of straight ahead). */
	static final double CHASED = 170.0, JINK = 0.9;
	static final int JINK_EVERY = 24;
	/** Far from what it's after it goes this much faster; how near another of its own is too near (blocks). */
	static final double HURRY = 1.35, HURRY_FROM = 230.0, APART = 34.0;

	private SpaceFlyer() {
	}

	private static ShipHandling handling(SpaceBody b) {
		if (b.fly == null) {
			b.fly = new ShipHandling(HUNTER);
			b.fly.vx = b.vx;
			b.fly.vy = b.vy;
			b.fly.vz = b.vz;
		}
		return b.fly;
	}

	/** Turns {@code b} toward {@code want} and pushes it on at {@code pace}. */
	static void go(SpaceBody b, Vec3 want, double pace) {
		ShipHandling fly = handling(b);
		if (want.lengthSqr() > 1.0E-6) {
			Vec3 way = want.normalize();
			fly.steer(Math.toDegrees(Math.atan2(way.x, way.z)), Math.toDegrees(Math.asin(Mth.clamp(way.y, -1.0, 1.0))), 80.0, Math.max(0.3, pace));
		}
		boolean slowing = fly.speed() > pace;
		fly.engine(pace, slowing ? HUNTER.push() * 2.0 : HUNTER.boostPush(), HUNTER.boostGrip());
		b.vx = fly.vx;
		b.vy = fly.vy;
		b.vz = fly.vz;
		b.x += b.vx;
		b.y += b.vy;
		b.z += b.vz;
	}

	static Vec3 nose(SpaceBody b) {
		ShipHandling fly = handling(b);
		return new Vec3(fly.nose(0), fly.nose(1), fly.nose(2));
	}

	/**
	 * One tick after what is at {@code aimed}, going {@code going} a tick, {@code itsNose} the way it points ({@code Vec3.ZERO}: no
	 * matter). Whether {@code b}'s nose is on it, near enough to shoot.
	 */
	static boolean chase(SpaceField field, SpaceBody b, Vec3 aimed, Vec3 going, Vec3 itsNose, double pace) {
		Vec3 at = b.pos(), rel = aimed.subtract(at);
		double d = Math.max(0.01, rel.length());
		Vec3 nose = nose(b), want;
		if (b.running > 0) {
			b.running--;
			want = b.runTo == null ? nose : b.runTo.add(going.scale(RUN_FOR)).subtract(at);
		} else if (d < BREAK_AT) {
			b.running = RUN_FOR + field.random.nextInt(RUN_SPREAD);
			Vec3 side = nose.cross(new Vec3(0.0, 1.0, 0.0));
			side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
			double a = field.random.nextDouble() * Math.PI * 2.0;
			b.runTo = aimed.add(nose.scale(RUN_PAST)).add(side.scale(Math.cos(a) * RUN_WIDE)).add(0.0, Math.sin(a) * RUN_WIDE * 0.7, 0.0);
			want = b.runTo.subtract(at);
		} else {
			// where it will be when a bolt gets there
			want = aimed.add(going.scale(d / PodSpace.BOLT_SPEED)).subtract(at);
		}
		if (itsNose != Vec3.ZERO && d < CHASED && itsNose.dot(rel) / d < -0.93 && nose.dot(rel) < 0.0) {
			// somebody on its tail
			if (b.jinkFor-- <= 0) {
				b.jinkFor = JINK_EVERY;
				b.jink = new Vec3(field.random.nextDouble() - 0.5, (field.random.nextDouble() - 0.5) * 0.7, field.random.nextDouble() - 0.5).normalize();
			}
			want = want.normalize().add(b.jink.scale(JINK));
		}
		want = want.normalize();
		for (SpaceBody other : field.bodies) {
			if (other != b && !other.done && other.flies()) {
				Vec3 off = at.subtract(other.pos());
				double gap = off.length();
				if (gap > 0.01 && gap < APART) {
					want = want.add(off.scale((1.0 - gap / APART) / gap));
				}
			}
		}
		go(b, want, d > HURRY_FROM ? pace * HURRY : pace);
		return b.running <= 0 && nose(b).dot(rel) / d > ON_NOSE;
	}

	/** Where a flying ship points and leans, in one number for the client ({@code look}: 0 to 15; yaw, pitch and lean a byte each). */
	static int packed(SpaceBody b, int look) {
		ShipHandling fly = handling(b);
		return look & 15 | (Mth.floor(-fly.yaw * 256.0 / 360.0) & 255) << 4 | (Mth.floor(-fly.pitch * 256.0 / 360.0) & 255) << 12
			| (Mth.floor(Mth.clamp(fly.bank, -90.0, 90.0) * 256.0 / 360.0) & 255) << 20;
	}
}
