package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The other galaxies, seen from this one ({@link Galaxy}): each a small tilted whirl of light out its own way. Fly out toward one and it
 * grows ahead, the stars of your own go out behind you, and your own shrinks to a whirl like the rest. Halfway over, the sky is the very same
 * from either side, so nothing shows of the crossing.
 */
@Environment(EnvType.CLIENT)
final class GalaxySky {
	// ---- tuning ----
	/** How big one looks from the middle of another (half, radians), how much faster than plain nearness it grows, and the most it fills. */
	private static final double FROM_AFAR = Math.toRadians(3.4), GROWS = 2.7, MOST = Math.toRadians(36.0);
	/** Its arms: how many, how far round each winds (radians), and how many clouds of light each is laid in. */
	private static final int ARMS = 2, CLOUDS = 13;
	private static final double WINDS = 5.4;
	/** Each cloud is a fan of this many pieces. */
	private static final int PIECES = 9;
	/** It's farther out than the sun and the worlds are laid. */
	private static final float AT = HighSkyClient.STAR_R + 0.5F;
	/** How thick its light is (alpha) in its arms, across all of it and in its middle. */
	private static final int ARM = 0x30, HAZE = 0x22, CORE = 0xB4;

	private GalaxySky() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Galaxy.Seen.TYPE, (payload, ctx) -> Galaxy.seen(payload.which()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Galaxy.seen(~(1 << Galaxy.REEF.ordinal())));
	}

	/** How far {@code camera} is from its own galaxy's edge to halfway to another, 0 to 1. */
	static float over(Vec3 camera) {
		float t = (float) Mth.clamp((Galaxy.out(camera) - Galaxy.EDGE) / (Galaxy.HALF - Galaxy.EDGE), 0.0, 1.0);
		return t * t * (3.0F - 2.0F * t);
	}

	/** How bright the stars are: out between the galaxies there are none. */
	static float stars(Vec3 camera) {
		return 1.0F - 0.94F * over(camera);
	}

	/** Every other galaxy that can be made out from {@code camera}, and its own once it's out past the edge of it. */
	static void draw(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float time) {
		Galaxy here = Galaxy.at(camera);
		float over = over(camera);
		Vec3 out = camera.subtract(here.centre());
		double far = out.length();
		for (Galaxy one : Galaxy.values()) {
			if (one == here) {
				if (over > 0.0F) {
					whirl(buffer, pose, one, out.scale(-1.0), over, time);
				}
			} else if (one.seen()) {
				// (once out in the dark, only the one ahead: the rest are where they'll be from the next)
				float ahead = far < 1.0 ? 0.0F : (float) Mth.clamp((out.dot(here.way(one)) / far - 0.55) / 0.3, 0.0, 1.0);
				whirl(buffer, pose, one, here.seems(one).subtract(camera), Mth.lerp(over, 1.0F, ahead), time);
			}
		}
	}

	/** One of them, {@code rel} from the camera, {@code share} of its light showing. */
	private static void whirl(VertexConsumer buffer, PoseStack.Pose pose, Galaxy one, Vec3 rel, float share, float time) {
		double far = rel.length();
		if (share <= 0.01F || far < 1.0) {
			return;
		}
		double half = Math.tan(Math.min(MOST, FROM_AFAR * Math.pow(Galaxy.HALF * 2.0 / far, GROWS)));
		Vec3 n = rel.scale(1.0 / far);
		Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(n).normalize();
		// (each lies over its own way, more or less edge on)
		double lean = one.ordinal() * 1.37 + 0.4, thin = 0.34 + 0.12 * (one.ordinal() * 7 % 4), c = Math.cos(lean), s = Math.sin(lean), turned = one.ordinal() * 2.1 + time * 0.00004;
		boolean plain = LowEndMode.on() || half < Math.tan(FROM_AFAR * 0.8);
		Laid laid = new Laid(buffer, pose, n, side, up, c, s, thin, half);
		laid.cloud(0.0, 0.0, 1.0, alpha(HAZE, share) | one.rgb(), 16);
		laid.cloud(0.0, 0.0, 0.6, alpha(HAZE, share) | HighSkyClient.mix(one.rgb(), one.core(), 0.5F), 12);
		int clouds = plain ? CLOUDS / 2 : CLOUDS;
		for (int arm = 0; arm < ARMS; arm++) {
			for (int i = 1; i <= clouds; i++) {
				double t = i / (double) clouds, a = turned + Math.PI * 2.0 * arm / ARMS + WINDS * Math.sqrt(t), r = 0.1 + 0.78 * t;
				laid.cloud(Math.cos(a) * r, Math.sin(a) * r, 0.24 - 0.1 * t, alpha(Math.round(ARM * (1.25F - 0.8F * (float) t)), share) | HighSkyClient.mix(one.core(), one.rgb(), (float) t), PIECES);
			}
		}
		laid.cloud(0.0, 0.0, 0.2, alpha(CORE, share) | one.core(), 12);
	}

	private static int alpha(int most, float share) {
		return Mth.clamp(Math.round(most * share), 0, 255) << 24;
	}

	/** One laid out on the sky: a flat round of light seen at a lean. */
	private record Laid(VertexConsumer buffer, PoseStack.Pose pose, Vec3 n, Vec3 side, Vec3 up, double c, double s, double thin, double half) {
		/** A cloud of light at ({@code x}, {@code y}) of it (each -1 to 1), {@code big} of it across, fading outward. */
		void cloud(double x, double y, double big, int colour, int pieces) {
			float[] middle = at(x, y);
			int none = colour & 0xFFFFFF;
			float[] last = at(x + big, y);
			for (int i = 1; i <= pieces; i++) {
				double a = Math.PI * 2.0 * i / pieces;
				float[] next = at(x + Math.cos(a) * big, y + Math.sin(a) * big);
				HighSkyClient.quad(this.buffer, this.pose, middle, colour, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, last, none, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					next, none, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, middle, colour, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
				last = next;
			}
		}

		private float[] at(double x, double y) {
			double flat = y * this.thin, a = (x * this.c - flat * this.s) * this.half, b = (x * this.s + flat * this.c) * this.half;
			return HighSkyClient.onPlane(this.n, this.side, this.up, a, b, AT);
		}
	}
}
