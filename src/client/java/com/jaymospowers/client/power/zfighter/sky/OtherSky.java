package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The sky by one of the other Overworlds' suns ({@link OtherSun}): the sun itself, and the one world by it, which is our own gone another way.
 * The Hush is green from end to end with nothing on it; the Wroth's seas are red and its land is ash; and the Spared has a burnt line down it
 * with what's left of the world that fell on it still going round.
 */
@Environment(EnvType.CLIENT)
final class OtherSky {
	// ---- tuning ----
	/** The world's ball and the sun's face are laid in this many rings of this many pieces (few, when it's only a speck). */
	private static final int RINGS = 18, PIECES = 48;
	private static final double SPECK = Math.toRadians(1.5);
	/** How far the world turns in a tick (radians): once a day. */
	private static final double SPINS = Math.PI * 2.0 / 24000.0;
	/** How big the sun's boiling is and how fast it changes, and its glow (this many times its size on the sky). */
	private static final double GRAIN = 3.8, BOIL = 0.0009, GLOWS = 1.7;
	private static final int NIGHT = 0x06070E, GONE = 0x2A2220, WHITE = 0xFFFFFF, BLACK = 0x000000;
	/** What's left going round the Spared: how many pieces, how far out (its own sizes), how flat a ring, how big each is (blocks) and how fast it goes round (radians a tick). */
	private static final int LEFT = 90;
	private static final double NEAREST = 1.35, FARTHEST = 1.95, FLAT = 0.09, ROUND = 0.0009;

	private OtherSky() {
	}

	/** Its sun and the glow of it, on the sky round {@code camera}. */
	static void sun(VertexConsumer buffer, PoseStack.Pose pose, OtherSun over, Vec3 camera, float time) {
		sun(buffer, pose, over.sun, over.sunRadius(), over.rgb(), camera, time);
	}

	/** Any sun with nothing of its own to its face: where it is, how big, and its colour. */
	static void sun(VertexConsumer buffer, PoseStack.Pose pose, Vec3 sun, double radius, int rgb, Vec3 camera, float time) {
		HighSkyClient.Disc disc = HighSkyClient.disc(sun, radius, camera, HighSkyClient.BODY_R);
		double most = Math.toRadians(86.0);
		double[] out = {disc.half() * 0.96, Math.min(most, disc.half() * 1.12 + 0.004), Math.min(most, disc.half() * GLOWS + 0.03)};
		int[] thick = {0x90, 0x38, 0x00};
		for (int r = 0; r < 2; r++) {
			double in = Math.tan(out[r]), past = Math.tan(out[r + 1]);
			for (int g = 0; g < PIECES; g++) {
				double a = Math.PI * 2.0 * g / PIECES, b = Math.PI * 2.0 * (g + 1) / PIECES;
				quad(buffer, pose, on(disc, a, in, disc.at() + 0.6F), thick[r] << 24 | rgb, on(disc, b, in, disc.at() + 0.6F), thick[r] << 24 | rgb,
					on(disc, b, past, disc.at() + 0.6F), thick[r + 1] << 24 | rgb, on(disc, a, past, disc.at() + 0.6F), thick[r + 1] << 24 | rgb);
			}
		}
		if (disc.to().length() > radius) {
			int bright = HighSkyClient.mix(rgb, WHITE, 0.6F), dark = HighSkyClient.mix(rgb, BLACK, 0.45F);
			ball(buffer, pose, disc, radius, (facing, look) -> {
				float n = HighSkyClient.cloudNoise(facing.x * GRAIN, facing.y * GRAIN + time * BOIL, facing.z * GRAIN), edge = 1.0F - (float) Mth.clamp(-facing.dot(look), 0.0, 1.0);
				return HighSkyClient.mix(HighSkyClient.mix(rgb, bright, n), dark, edge * edge * 0.6F);
			});
		}
	}

	/** Its world, solid. */
	static void world(VertexConsumer buffer, PoseStack.Pose pose, OtherSun over, Vec3 camera, float time) {
		HighSkyClient.Disc disc = HighSkyClient.disc(over.centre, OtherSun.RADIUS, camera, HighSkyClient.FAR_NEAR);
		if (disc.to().length() <= OtherSun.RADIUS) {
			return;
		}
		boolean gone = LostWorlds.seen(over.dest());
		Vec3 sun = over.sun.subtract(over.centre).normalize();
		double turn = time * SPINS, c = Math.cos(turn), s = Math.sin(turn);
		ball(buffer, pose, disc, OtherSun.RADIUS, (facing, look) -> {
			Vec3 own = new Vec3(facing.x * c - facing.z * s, facing.y, facing.x * s + facing.z * c);
			float lit = (float) Mth.clamp(facing.dot(sun) * 1.5 + 0.22, 0.06, 1.0);
			return HighSkyClient.mix(NIGHT, gone ? GONE : face(over, own), lit);
		});
	}

	/** The colour of the part of it that faces {@code own} (its own way round): the same land and sea on each, gone another way. */
	private static int face(OtherSun over, Vec3 own) {
		float land = HighSkyClient.cloudNoise(own.x * 2.6 + 3.0, own.y * 2.6, own.z * 2.6), rough = HighSkyClient.cloudNoise(own.x * 7.0, own.y * 7.0 + 9.0, own.z * 7.0),
			cloud = HighSkyClient.cloudNoise(own.x * 4.2 - 5.0, own.y * 8.0, own.z * 4.2);
		boolean sea = land < 0.5F, ice = Math.abs(own.y) > 0.9 - rough * 0.08;
		int rgb = switch (over) {
			case HUSH -> ice ? 0xF2F8FA : sea ? HighSkyClient.mix(0x1D5C8C, 0x3C94B8, rough) : HighSkyClient.mix(0x1E5A28, 0x57933C, rough);
			case WROTH -> ice ? 0x6A5A60 : sea ? HighSkyClient.mix(0x4A0A12, 0x8E1C1E, rough) : HighSkyClient.mix(0x2A2428, 0x5A4A48, rough);
			case SPARED -> {
				// (the line it fell in, from one end of the land to the other, still hot in the middle)
				double off = Math.abs(own.x + 0.09 * Math.sin(own.y * 7.0) + 0.04 * (rough - 0.5F));
				int plain = ice ? 0xEAF2F6 : sea ? HighSkyClient.mix(0x1B4E86, 0x2F7CB4, rough) : HighSkyClient.mix(0x3F6E34, 0x8A8A4E, rough);
				yield own.z < 0.0 || off > 0.16 ? plain : off < 0.03 ? HighSkyClient.mix(0xC8501E, 0xFFB054, rough) : HighSkyClient.mix(0x241C1C, plain, (float) ((off - 0.03) / 0.13));
			}
		};
		return cloud > 0.62F ? HighSkyClient.mix(rgb, over == OtherSun.WROTH ? 0x3A2A30 : WHITE, Math.min(0.75F, (cloud - 0.62F) * 5.0F)) : rgb;
	}

	/** How far out whatever's falling on its world is laid: in front of the world, or behind it. */
	static float[] shells(OtherSun over, Vec3 camera) {
		double[] far = new double[FallingWorldClient.AT_ONCE];
		FallingWorldClient.far(camera, far, 0);
		double world = over.centre.distanceToSqr(camera) - OtherSun.RADIUS * OtherSun.RADIUS;
		float[] out = new float[far.length];
		for (int i = 0; i < far.length; i++) {
			out[i] = HighSkyClient.FAR_NEAR + (far[i] < world ? -3.0F - i : 3.0F + i);
		}
		return out;
	}

	/** What's still going round the Spared of the world that fell on it. */
	static void left(VertexConsumer buffer, PoseStack.Pose pose, OtherSun over, Vec3 camera, float time) {
		if (over != OtherSun.SPARED) {
			return;
		}
		double near = camera.distanceTo(over.centre);
		for (int i = 0; i < LEFT; i++) {
			double out = OtherSun.RADIUS * Mth.lerp(jag(i * 3), NEAREST, FARTHEST), a = Math.PI * 2.0 * i / LEFT + jag(i * 3 + 1) * 0.5 + time * ROUND / (0.6 + jag(i * 3));
			Vec3 rel = over.centre.add(Math.cos(a) * out, (jag(i * 3 + 2) - 0.5) * 2.0 * OtherSun.RADIUS * FLAT + Math.sin(a) * out * 0.28, Math.sin(a) * out).subtract(camera);
			double far = rel.length();
			if (far < 4.0 || hidden(rel, far, over.centre.subtract(camera))) {
				continue;
			}
			// (nearer than the world or past it, as it is)
			Vec3 at = rel.scale((far < near ? HighSkyClient.FAR_NEAR - 1.5 : HighSkyClient.FAR_NEAR + 1.5) / far);
			float size = (float) Math.max(0.05, (2.0 + 5.0 * jag(i + 500)) * HighSkyClient.FAR_NEAR / far);
			int rock = HighSkyClient.mix(0x3A3230, 0x9A8878, (float) jag(i + 900));
			HighSkyClient.billboard(buffer, pose, (float) at.x, (float) at.y, (float) at.z, size, 0xFF000000 | rock, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
		}
	}

	/** Whether the world ({@code world} from the camera) stands in front of something {@code rel} from it. */
	private static boolean hidden(Vec3 rel, double far, Vec3 world) {
		Vec3 way = rel.scale(1.0 / far);
		double along = world.dot(way);
		return along > 0.0 && along < far && world.subtract(way.scale(along)).lengthSqr() < OtherSun.RADIUS * OtherSun.RADIUS;
	}

	private static double jag(int i) {
		int h = i * 0x5BD1E995 ^ 0x2F6B7C11;
		h = (h ^ h >>> 15) * 0x27D4EB2D;
		return (h >>> 16 & 0xFFFF) / 65535.0;
	}

	/** The colour of a ball where it faces {@code facing}, seen along {@code look}. */
	interface Shade {
		int at(Vec3 facing, Vec3 look);
	}

	static void ball(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc, double radius, Shade shade) {
		int rings = disc.half() < SPECK ? 3 : RINGS, pieces = disc.half() < SPECK ? 10 : PIECES;
		float[][][] at = new float[rings + 1][pieces + 1][];
		int[][] colour = new int[rings + 1][pieces + 1];
		for (int r = 0; r <= rings; r++) {
			double out = HighSkyClient.out(disc.half(), Math.sin(Math.PI / 2.0 * r / rings));
			for (int g = 0; g <= pieces; g++) {
				double round = Math.PI * 2.0 * g / pieces;
				Vec3 look = disc.n().add(disc.side().scale(out * Math.cos(round))).add(disc.up().scale(out * Math.sin(round))).normalize();
				Vec3 normal = HighSkyClient.surface(look, disc.to(), radius);
				at[r][g] = on(disc, round, out, disc.at());
				colour[r][g] = 0xFF000000 | shade.at(normal.lengthSqr() < 1.0E-9 ? disc.n().scale(-1.0) : normal.normalize(), look);
			}
		}
		for (int r = 0; r < rings; r++) {
			for (int g = 0; g < pieces; g++) {
				quad(buffer, pose, at[r][g], colour[r][g], at[r][g + 1], colour[r][g + 1], at[r + 1][g + 1], colour[r + 1][g + 1], at[r + 1][g], colour[r + 1][g]);
			}
		}
	}

	private static float[] on(HighSkyClient.Disc disc, double turn, double out, float at) {
		return HighSkyClient.onPlane(disc.n(), disc.side(), disc.up(), Math.cos(turn) * out, Math.sin(turn) * out, at);
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, float[] a, int ca, float[] b, int cb, float[] c, int cc, float[] d, int cd) {
		HighSkyClient.quad(buffer, pose, a, ca, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, b, cb, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, c, cc, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
			d, cd, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
	}
}
