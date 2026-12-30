package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.web.ReefHeart;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.web.reef.ReefShape;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What's to see of the Hollow ({@link Hollow}) and past it: the hole itself, black, with what it has caught going round it and its light
 * bent up over the top; and on the other side a sky with no star in it, only a few galaxies too far off to be more than smudges, and
 * the Black Reef, huge, split red over the star in its belly, its veins lighting with every beat of its heart ({@link ReefHeart}). The
 * Reef's pictures are {@code tools/gen_black_reef_sky.py}'s. All of it drawn here; it costs the server nothing.
 */
@Environment(EnvType.CLIENT)
final class HollowSky {
	// ---- tuning ----
	private static final Identifier HIDE = JaymosPowers.id("textures/environment/black_reef.png"), CRACKS = JaymosPowers.id("textures/environment/black_reef_cracks.png"),
		VEINS = JaymosPowers.id("textures/environment/black_reef_veins.png");
	/** The Reef's ball is laid in this many rings of this many pieces, this far out (blocks), and how far across its pictures it reaches at its rim. */
	private static final int RINGS = 22, PIECES = 56;
	private static final float REEF_AT = 56.0F, REACHES = 0.492F;
	/** How bright its cracks are between beats, and how much a beat adds. */
	private static final float CRACKS_LEAST = 0.72F, CRACKS_BEAT = 0.28F;
	/** The far galaxies: a way (x, y, z), how long and how wide (blocks on the sky), how far each leans (radians), a colour, and how thick its middle is. */
	private static final float[][] FAR = {{0.5F, 0.42F, 0.75F, 5.2F, 1.7F, 0.6F, 0xC8D4FF, 0x1A}, {-0.7F, 0.15F, 0.68F, 3.4F, 2.4F, -0.9F, 0xFFE2C4, 0x16},
		{-0.35F, -0.5F, -0.8F, 6.4F, 1.5F, 1.9F, 0xD8CCFF, 0x14}, {0.86F, -0.18F, -0.48F, 2.6F, 1.1F, 0.2F, 0xFFF0E0, 0x1C}, {0.1F, 0.93F, -0.34F, 4.0F, 2.8F, 1.2F, 0xC4DCFF, 0x12},
		{-0.93F, 0.3F, -0.2F, 2.2F, 0.8F, 2.6F, 0xFFD8D0, 0x18}, {0.3F, -0.9F, 0.3F, 3.0F, 1.0F, 0.9F, 0xDCE4FF, 0x14}};
	/** The hole: how far out what goes round it begins and ends (each in its own size), how it's tipped, and how fast its inner edge goes round (radians a tick). */
	private static final double INNER = 1.45, OUTER = 3.5, TURNS = 0.035;
	private static final Vec3 TIPPED = new Vec3(0.26, 0.93, 0.18).normalize();
	/** From farther than this it's drawn bigger than it is, so it still shows (blocks), and it's laid this share of the way out to the sky at the most. */
	private static final double SHOWS = 1900.0, LAID = 0.62;
	private static final int HOT = 0xFFE9C8, WARM = 0xFF9A4A, COOL = 0x9A3418;

	private HollowSky() {
	}

	static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(HollowSky::hole);
		LevelRenderEvents.COLLECT_SUBMITS.register(HollowSky::overTheReef);
	}

	// ---------------------------------------------------------------- the dark on the other side

	/** From the Reef's own ground, or Dimmet's: the same few smudges in a black sky. */
	private static void overTheReef(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean dimmet = minecraft.level != null && Dimmet.is(minecraft.level);
		if (minecraft.level == null || !dimmet && (!ReefWorld.is(minecraft.level) || context.levelState().cameraRenderState.pos.y < ReefShape.BELLY_Y + ReefShape.BELLY_HIGH)) {
			return;
		}
		// (laid out past the land, so its ridges stand in front of them)
		float spread = Math.max(1.0F, HighSkyClient.DEEP_SKY_SHARE * minecraft.options.getEffectiveRenderDistance() * 16.0F / HighSkyClient.DOME);
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.scale(spread, spread, spread);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(HighSkyClient.ATLAS), (pose, buffer) -> galaxies(buffer, pose));
		if (dimmet) {
			// (and the Reef, half over the edge of the land)
			reef(context, poseStack, Dimmet.CENTRE, minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		}
		poseStack.popPose();
	}

	/** The few things to see there besides the Reef. */
	static void galaxies(VertexConsumer buffer, PoseStack.Pose pose) {
		for (float[] far : FAR) {
			Vec3 n = new Vec3(far[0], far[1], far[2]).normalize();
			Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(n).normalize();
			double c = Math.cos(far[5]), s = Math.sin(far[5]);
			Vec3 along = side.scale(c).add(up.scale(s)), across = up.scale(c).subtract(side.scale(s));
			// (a wide faint one with a small bright one in it)
			smudge(buffer, pose, n, along.scale(far[3]), across.scale(far[4]), (int) far[7] << 24 | (int) far[6]);
			smudge(buffer, pose, n, along.scale(far[3] * 0.35), across.scale(far[4] * 0.4), (int) (far[7] * 1.8F) << 24 | (int) far[6]);
		}
	}

	private static void smudge(VertexConsumer buffer, PoseStack.Pose pose, Vec3 n, Vec3 along, Vec3 across, int colour) {
		int pieces = 14;
		Vec3 middle = n.scale(HighSkyClient.STAR_R);
		for (int g = 0; g < pieces; g++) {
			double a = Math.PI * 2.0 * g / pieces, b = Math.PI * 2.0 * (g + 1) / pieces;
			Vec3 p = middle.add(along.scale(Math.cos(a))).add(across.scale(Math.sin(a))), q = middle.add(along.scale(Math.cos(b))).add(across.scale(Math.sin(b)));
			quad(buffer, pose, middle, colour, p, colour & 0xFFFFFF, q, colour & 0xFFFFFF, middle, colour);
		}
	}

	/** The Reef, as big as it looks from {@code camera}: its hide, the cracks over the star it ate, and its veins as its heart lights them. */
	static void reef(LevelRenderContext context, PoseStack poseStack, Vec3 camera, float time) {
		HighSkyClient.Disc disc = HighSkyClient.disc(Hollow.REEF, Hollow.REEF_RADIUS, camera, REEF_AT);
		if (disc.to().length() <= Hollow.REEF_RADIUS) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(HIDE), (pose, buffer) -> layer(buffer, pose, disc, 0.0F, height -> 0xFFFFFFFF));
		context.submitNodeCollector().order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(CRACKS), (pose, buffer) -> layer(buffer, pose, disc, 0.3F,
			height -> alpha(CRACKS_LEAST + CRACKS_BEAT * ReefHeart.glow(time, height)) | 0xFFFFFF));
		if (ReefHeart.glow(time, 0.0) > 0.0F || ReefHeart.glow(time, 1.0) > 0.0F) {
			context.submitNodeCollector().order(2).submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(VEINS), (pose, buffer) -> layer(buffer, pose, disc, 0.5F,
				height -> alpha(ReefHeart.glow(time, height)) | 0xFFFFFF));
		}
	}

	private static int alpha(float share) {
		return Math.round(255.0F * Mth.clamp(share, 0.0F, 1.0F)) << 24;
	}

	/** What colour a layer of it is, by how far up the ball (0 to 1). */
	private interface Shade {
		int at(double height);
	}

	/** One picture of it, laid straight on across its near face and mirrored on the far one, {@code nearer} than the disc says. */
	private static void layer(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc, float nearer, Shade shade) {
		int rings = LowEndMode.on() ? RINGS / 2 : RINGS, pieces = LowEndMode.on() ? PIECES / 2 : PIECES;
		float[][][] at = new float[rings + 1][pieces + 1][], uv = new float[rings + 1][pieces + 1][];
		int[][] colour = new int[rings + 1][pieces + 1];
		for (int r = 0; r <= rings; r++) {
			double out = HighSkyClient.out(disc.half(), Math.sin(Math.PI / 2.0 * r / rings));
			for (int g = 0; g <= pieces; g++) {
				double round = Math.PI * 2.0 * g / pieces, a = out * Math.cos(round), b = out * Math.sin(round);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = HighSkyClient.surface(look, disc.to(), Hollow.REEF_RADIUS);
				Vec3 facing = normal.lengthSqr() < 1.0E-9 ? disc.n().scale(-1.0) : normal.normalize();
				at[r][g] = HighSkyClient.onPlane(disc.n(), disc.side(), disc.up(), a, b, disc.at() - nearer);
				// (its face is turned to the hole you come out of)
				uv[r][g] = new float[] {0.5F + (float) facing.z * REACHES, 0.5F - (float) facing.y * REACHES};
				colour[r][g] = shade.at(facing.y * 0.5 + 0.5);
			}
		}
		for (int r = 0; r < rings; r++) {
			for (int g = 0; g < pieces; g++) {
				if ((colour[r][g] | colour[r][g + 1] | colour[r + 1][g] | colour[r + 1][g + 1]) >>> 24 == 0) {
					continue;
				}
				HighSkyClient.quad(buffer, pose, at[r][g], colour[r][g], uv[r][g][0], uv[r][g][1], at[r][g + 1], colour[r][g + 1], uv[r][g + 1][0], uv[r][g + 1][1],
					at[r + 1][g + 1], colour[r + 1][g + 1], uv[r + 1][g + 1][0], uv[r + 1][g + 1][1], at[r + 1][g], colour[r + 1][g], uv[r + 1][g][0], uv[r + 1][g][1]);
			}
		}
	}

	// ---------------------------------------------------------------- the hole

	/** This side's end of it, wherever it is from the camera. */
	private static void hole(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.level.dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		if (FarShore.over(camera) || com.jaymospowers.power.zfighter.others.OtherSun.at(camera) != null || com.jaymospowers.power.zfighter.galaxy.Galaxy.at(camera).fresh()) {
			return;
		}
		Vec3 end = Hollow.end(camera), rel = end.subtract(camera);
		double far = rel.length();
		if (far < 1.0 || FarShoreSky.hidden(camera, end, far)) {
			return;
		}
		// (from far off it's laid nearer and smaller, so it's always inside the sky)
		double at = Math.min(far, minecraft.options.getEffectiveRenderDistance() * 16.0 * LAID);
		double size = Hollow.MOUTH * at / far * Math.max(1.0, far / SHOWS);
		Vec3 n = rel.scale(1.0 / far), middle = n.scale(at);
		Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(n).normalize();
		float time = minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucentEmissive(HighSkyClient.ATLAS), (pose, buffer) -> {
			caught(buffer, pose, middle, n, size, time, false);
			// the light of what's behind it, bent up round it, then the dark itself with a thin bright edge
			band(buffer, pose, middle, side, up, size, 1.0, 1.75, 0x70, 0x00, WARM, true);
			band(buffer, pose, middle, side, up, size, 0.98, 1.22, 0xC0, 0x18, HOT, true);
			disc(buffer, pose, middle, side, up, size, 0xFF000000);
			band(buffer, pose, middle.subtract(n.scale(size * 0.01)), side, up, size, 0.97, 1.035, 0xF0, 0xA0, HOT, false);
			caught(buffer, pose, middle, n, size, time, true);
		});
	}

	/** A flat round {@code colour} disc facing the camera. */
	private static void disc(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, Vec3 side, Vec3 up, double size, int colour) {
		int pieces = 40;
		for (int g = 0; g < pieces; g += 2) {
			quad(buffer, pose, middle, colour, round(middle, side, up, size, g, pieces), colour, round(middle, side, up, size, g + 1, pieces), colour,
				round(middle, side, up, size, g + 2, pieces), colour);
		}
	}

	private static Vec3 round(Vec3 middle, Vec3 side, Vec3 up, double size, int g, int pieces) {
		double a = Math.PI * 2.0 * g / pieces;
		return middle.add(side.scale(Math.cos(a) * size)).add(up.scale(Math.sin(a) * size));
	}

	/** A ring round it, facing the camera, from {@code in} to {@code out} times its size, {@code thick} thinning to {@code thin}; {@code high}: mostly over the top of it. */
	private static void band(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, Vec3 side, Vec3 up, double size, double in, double out, int thick, int thin, int rgb, boolean high) {
		int pieces = 48;
		for (int g = 0; g < pieces; g++) {
			double most0 = high ? 0.35 + 0.65 * Math.max(0.0, Math.sin(Math.PI * 2.0 * g / pieces)) : 1.0, most1 = high ? 0.35 + 0.65 * Math.max(0.0, Math.sin(Math.PI * 2.0 * (g + 1) / pieces)) : 1.0;
			quad(buffer, pose, round(middle, side, up, size * in, g, pieces), (int) (thick * most0) << 24 | rgb, round(middle, side, up, size * in, g + 1, pieces), (int) (thick * most1) << 24 | rgb,
				round(middle, side, up, size * out, g + 1, pieces), (int) (thin * most1) << 24 | rgb, round(middle, side, up, size * out, g, pieces), (int) (thin * most0) << 24 | rgb);
		}
	}

	/** What it has caught, going round it in a tipped ring, faster the nearer in: the half of it in {@code front} of it, or the half behind. */
	private static void caught(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, Vec3 n, double size, float time, boolean front) {
		Vec3 a = TIPPED.cross(new Vec3(0.0, 0.0, 1.0)).normalize(), b = TIPPED.cross(a);
		int rings = LowEndMode.on() ? 4 : 8, pieces = LowEndMode.on() ? 36 : 72;
		for (int r = 0; r < rings; r++) {
			double in = Mth.lerp(r / (double) rings, INNER, OUTER), out = Mth.lerp((r + 1.0) / rings, INNER, OUTER);
			for (int g = 0; g < pieces; g++) {
				Vec3 p = on(a, b, in, g, pieces), q = on(a, b, in, g + 1, pieces), s = on(a, b, out, g + 1, pieces), t = on(a, b, out, g, pieces);
				if (p.add(s).dot(n) < 0.0 != front) {
					continue;
				}
				quad(buffer, pose, middle.add(p.scale(size)), shade(p, in, n, time), middle.add(q.scale(size)), shade(q, in, n, time), middle.add(s.scale(size)), shade(s, out, n, time),
					middle.add(t.scale(size)), shade(t, out, n, time));
			}
		}
	}

	private static Vec3 on(Vec3 a, Vec3 b, double out, int g, int pieces) {
		double turn = Math.PI * 2.0 * g / pieces;
		return a.scale(Math.cos(turn) * out).add(b.scale(Math.sin(turn) * out));
	}

	/** The colour of the ring {@code out} from the middle at {@code p}: streaks of it hotter and cooler, brighter on the side that comes toward you. */
	private static int shade(Vec3 p, double out, Vec3 n, float time) {
		double share = (out - INNER) / (OUTER - INNER), turn = time * TURNS * Math.pow(INNER / out, 1.5), c = Math.cos(turn), s = Math.sin(turn);
		Vec3 flat = p.scale(1.0 / out);
		float streak = HighSkyClient.cloudNoise((flat.x * c - flat.z * s) * 2.2 + out * 1.7, out * 3.6, (flat.z * c + flat.x * s) * 2.2);
		float toward = (float) (0.5 + 0.5 * TIPPED.cross(flat).dot(n) * -1.0);
		float light = (0.35F + 0.65F * streak) * (0.45F + 0.55F * toward) * (float) (Math.min(1.0, share * 9.0) * Math.pow(1.0 - share, 1.25));
		int rgb = share < 0.35 ? HighSkyClient.mix(HOT, WARM, (float) (share / 0.35)) : HighSkyClient.mix(WARM, COOL, (float) ((share - 0.35) / 0.65));
		return Math.round(225.0F * Mth.clamp(light, 0.0F, 1.0F)) << 24 | rgb;
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ka, Vec3 b, int kb, Vec3 c, int kc, Vec3 d, int kd) {
		HighSkyClient.quad(buffer, pose, at(a), ka, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, at(b), kb, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, at(c), kc, HighSkyClient.WHITE_U,
			HighSkyClient.WHITE_V, at(d), kd, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
	}

	private static float[] at(Vec3 p) {
		return new float[] {(float) p.x, (float) p.y, (float) p.z};
	}
}
