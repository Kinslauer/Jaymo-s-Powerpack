package com.jaymospowers.aether.halcyon;

import net.minecraft.world.phys.Vec3;

public final class HalcyonBody {
	/**
	 * How many blocks one unit of her shape is. The shape below is drawn up for a 50 unit whale; at 2 she is 100 blocks nose
	 * to flukes (Andy: "the model for the whale is not large enough"). Every local position in blocks (deck, saddle, where
	 * Malgrin roots) comes out of these functions, so the deck, the rider and Malgrin all grow with her.
	 */
	public static final float SCALE = 2.0F;
	public static final float LENGTH = 50.0F * SCALE;
	public static final float HALF = 25.0F * SCALE;
	public static final float DECK_MIN_X = -14.0F * SCALE;
	public static final float DECK_MAX_X = 18.0F * SCALE;
	/** Her widest half-width (blocks), for searches over her back. */
	public static final float MAX_HALF_WIDTH = 8.0F * SCALE;
	public static final Vec3 PARASITE_ROOT = new Vec3(5.0 * SCALE, 0.0, 0.0);
	public static final Vec3 SADDLE = new Vec3(9.0 * SCALE, 0.0, 0.0);

	private HalcyonBody() {
	}

	private static float smooth(float a, float b, float t) {
		t = Math.max(0.0F, Math.min(1.0F, t));
		t = t * t * (3.0F - 2.0F * t);
		return a + (b - a) * t;
	}

	public static float s(float x) {
		return (x + HALF) / LENGTH;
	}

	public static float halfHeight(float x) {
		return SCALE * unitHalfHeight(s(x));
	}

	private static float unitHalfHeight(float s) {
		if (s < 0.0F || s > 1.0F) {
			return 0.0F;
		} else if (s < 0.1F) {
			return smooth(1.4F, 2.6F, s / 0.1F);
		} else if (s < 0.38F) {
			return smooth(2.6F, 6.0F, (s - 0.1F) / 0.28F);
		} else if (s < 0.8F) {
			return smooth(6.0F, 6.5F, (s - 0.38F) / 0.42F);
		} else {
			return s < 0.97F ? smooth(6.5F, 3.6F, (s - 0.8F) / 0.17F) : smooth(3.6F, 1.8F, (s - 0.97F) / 0.03F);
		}
	}

	public static float halfWidth(float x) {
		return SCALE * unitHalfWidth(s(x));
	}

	private static float unitHalfWidth(float s) {
		if (s < 0.0F || s > 1.0F) {
			return 0.0F;
		} else if (s < 0.1F) {
			return smooth(1.2F, 2.4F, s / 0.1F);
		} else if (s < 0.4F) {
			return smooth(2.4F, 7.6F, (s - 0.1F) / 0.3F);
		} else if (s < 0.78F) {
			return smooth(7.6F, 8.0F, (s - 0.4F) / 0.38F);
		} else {
			return s < 0.97F ? smooth(8.0F, 5.2F, (s - 0.78F) / 0.19F) : smooth(5.2F, 2.4F, (s - 0.97F) / 0.03F);
		}
	}

	public static float centerY(float x) {
		float s = s(x);
		return (s - 0.55F) * 1.6F * SCALE;
	}

	public static boolean inside(float x, float y, float z) {
		float hh = halfHeight(x);
		float hw = halfWidth(x);
		if (!(hh <= 0.1F * SCALE) && !(hw <= 0.1F * SCALE)) {
			float dy = (y - centerY(x)) / hh;
			float dz = z / hw;
			if (dy < 0.0F) {
				dy *= 1.12F;
			}

			return Math.pow(Math.abs(dy), 2.2) + Math.pow(Math.abs(dz), 2.2) <= 1.0;
		} else {
			return false;
		}
	}

	public static float backTop(float x, float z) {
		float hh = halfHeight(x);
		float hw = halfWidth(x);
		if (hw <= 0.0F) {
			return Float.NaN;
		} else {
			float dz = Math.abs(z) / hw;
			return dz >= 1.0F ? Float.NaN : centerY(x) + hh * (float)Math.pow(1.0 - Math.pow(dz, 2.2), 0.45454545454545453);
		}
	}

	public static boolean walkable(float x, float z) {
		return !(x < DECK_MIN_X) && !(x > DECK_MAX_X) ? Math.abs(z) < halfWidth(x) * 0.78F : false;
	}

	public static float deckHeight(float x, float z) {
		float t = backTop(x, z);
		return Float.isNaN(t) ? Float.NaN : (float)Math.floor(t * 2.0F + 0.5F) / 2.0F;
	}

	public static Vec3 toWorld(Vec3 origin, float yawDeg, double lx, double ly, double lz) {
		double yaw = Math.toRadians(yawDeg);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rx = -fz;
		return new Vec3(origin.x + fx * lx + rx * lz, origin.y + ly, origin.z + fz * lx + fx * lz);
	}

	public static Vec3 toWorld(Vec3 origin, float yawDeg, float pitchDeg, float rollDeg, double lx, double ly, double lz) {
		double r = Math.toRadians(rollDeg);
		double p = Math.toRadians(pitchDeg);
		double y1 = ly * Math.cos(r) - lz * Math.sin(r);
		double z1 = ly * Math.sin(r) + lz * Math.cos(r);
		double x2 = lx * Math.cos(p) + y1 * Math.sin(p);
		double y2 = -lx * Math.sin(p) + y1 * Math.cos(p);
		return toWorld(origin, yawDeg, x2, y2, z1);
	}

	public static Vec3 toLocal(Vec3 origin, float yawDeg, float pitchDeg, float rollDeg, Vec3 world) {
		Vec3 l = toLocal(origin, yawDeg, world);
		double r = Math.toRadians(rollDeg);
		double p = Math.toRadians(pitchDeg);
		double x = l.x * Math.cos(p) - l.y * Math.sin(p);
		double y1 = l.x * Math.sin(p) + l.y * Math.cos(p);
		double y = y1 * Math.cos(r) + l.z * Math.sin(r);
		double z = -y1 * Math.sin(r) + l.z * Math.cos(r);
		return new Vec3(x, y, z);
	}

	public static Vec3 toWorldNow(Halcyon w, double lx, double ly, double lz) {
		return toWorld(w.position(), w.getYRot(), w.getXRot(), w.clientRoll, lx, ly, lz);
	}

	public static Vec3 toLocalNow(Halcyon w, Vec3 world) {
		return toLocal(w.position(), w.getYRot(), w.getXRot(), w.clientRoll, world);
	}

	public static Vec3 toLocalBefore(Halcyon w, Vec3 world) {
		return toLocal(new Vec3(w.xo, w.yo, w.zo), w.yRotO, w.xRotO, w.clientRollO, world);
	}

	public static Vec3 toLocal(Vec3 origin, float yawDeg, Vec3 world) {
		double yaw = Math.toRadians(yawDeg);
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rx = -fz;
		double dx = world.x - origin.x;
		double dz = world.z - origin.z;
		return new Vec3(dx * fx + dz * fz, world.y - origin.y, dx * rx + dz * fx);
	}
}
