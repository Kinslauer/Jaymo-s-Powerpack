package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What's to see of the Far Shore ({@link FarShore}): the tear itself, a splinter of red light out past our worlds (and of blue, from the
 * other side), and, once you're through, a sky of other stars with a huge old red sun in it, its face crawling. All of it drawn here;
 * it costs the server nothing.
 */
@Environment(EnvType.CLIENT)
final class FarShoreSky {
	// ---- tuning ----
	/** The same stars, turned right over: another sky. */
	private static final double TURN = 2.3;
	static final float TURN_C = (float) Math.cos(TURN), TURN_S = (float) Math.sin(TURN);
	/** The sun's face is laid in this many rings of this many pieces; how big the boiling on it is, and how fast it changes. */
	private static final int RINGS = 16, PIECES = 48;
	private static final double GRAIN = 3.4, BOIL = 0.0012;
	/** Its dark, its middling and its bright, its rim, and the glow round it (this many times its size on the sky). */
	private static final int DARK = 0x8E1C10, MIDDLE = 0xDA4826, BRIGHT = 0xFF9A48, RIM = 0x6A110B, GLOW = 0xFF5226;
	private static final double GLOWS = 1.75;
	/** Clouds of old light far behind it: a way (x, y, z), a size (blocks on the sky) and a colour, very faint. */
	private static final float[][] CLOUDS = {{0.7F, 0.25F, 0.66F, 34.0F}, {0.4F, -0.2F, -0.9F, 40.0F}, {-0.8F, 0.35F, 0.5F, 30.0F}, {0.95F, -0.3F, 0.1F, 44.0F}};
	/** The tear: half its height and half its width (blocks), in this many lengths; how far it leans about. */
	private static final float HIGH = 46.0F, WIDE = 7.0F, LEANS = 5.0F;
	private static final int LENGTHS = 28;
	/** From farther than this it's drawn bigger than it is, so it still shows (blocks), and it's laid this share of the way out to the sky at the most. */
	private static final double SHOWS = 2600.0, LAID = 0.62;
	private static final Identifier WHITE = Identifier.withDefaultNamespace("textures/block/white_concrete.png");

	private FarShoreSky() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(FarShore.Open.TYPE, (payload, ctx) -> FarShore.seen(payload.open()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FarShore.seen(true));
		LevelRenderEvents.COLLECT_SUBMITS.register(FarShoreSky::tear);
	}

	// ---------------------------------------------------------------- the sky over there

	/** The sun and its glow, on the sky round {@code camera}. */
	static void sky(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float time) {
		for (float[] cloud : CLOUDS) {
			Vec3 way = new Vec3(cloud[0], cloud[1], cloud[2]).normalize().scale(HighSkyClient.STAR_R + 0.4F);
			for (int i = 3; i >= 1; i--) {
				HighSkyClient.billboard(buffer, pose, (float) way.x, (float) way.y, (float) way.z, cloud[3] * i / 3.0F, 0x05 << 24 | 0xB04030, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
		HighSkyClient.Disc disc = HighSkyClient.disc(FarShore.SUN, FarShore.SUN_RADIUS, camera, HighSkyClient.BODY_R);
		glow(buffer, pose, disc);
		if (disc.to().length() > FarShore.SUN_RADIUS) {
			face(buffer, pose, disc, time);
		}
	}

	/** Its light standing off its edge, fading outward. */
	private static void glow(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc) {
		double most = Math.toRadians(86.0);
		double[] out = {disc.half() * 0.96, Math.min(most, disc.half() * 1.12 + 0.004), Math.min(most, disc.half() * GLOWS + 0.03)};
		int[] thick = {0x90, 0x38, 0x00};
		for (int r = 0; r < 2; r++) {
			double in = Math.tan(out[r]), past = Math.tan(out[r + 1]);
			for (int g = 0; g < PIECES; g++) {
				double a = Math.PI * 2.0 * g / PIECES, b = Math.PI * 2.0 * (g + 1) / PIECES;
				HighSkyClient.quad(buffer, pose,
					on(disc, Math.cos(a) * in, Math.sin(a) * in, disc.at() + 0.6F), thick[r] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					on(disc, Math.cos(b) * in, Math.sin(b) * in, disc.at() + 0.6F), thick[r] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					on(disc, Math.cos(b) * past, Math.sin(b) * past, disc.at() + 0.6F), thick[r + 1] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					on(disc, Math.cos(a) * past, Math.sin(a) * past, disc.at() + 0.6F), thick[r + 1] << 24 | GLOW, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
	}

	/** Its face: great cells of brighter and darker fire, slowly boiling, and darker toward the edge. */
	private static void face(VertexConsumer buffer, PoseStack.Pose pose, HighSkyClient.Disc disc, float time) {
		float[][][] at = new float[RINGS + 1][PIECES + 1][];
		int[][] colour = new int[RINGS + 1][PIECES + 1];
		for (int r = 0; r <= RINGS; r++) {
			double out = HighSkyClient.out(disc.half(), Math.sin(Math.PI / 2.0 * r / RINGS));
			for (int g = 0; g <= PIECES; g++) {
				double turn = Math.PI * 2.0 * g / PIECES, a = out * Math.cos(turn), b = out * Math.sin(turn);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = HighSkyClient.surface(look, disc.to(), FarShore.SUN_RADIUS);
				Vec3 facing = normal.lengthSqr() < 1.0E-9 ? disc.n().scale(-1.0) : normal.normalize();
				float n = HighSkyClient.cloudNoise(facing.x * GRAIN, facing.y * GRAIN + time * BOIL, facing.z * GRAIN);
				int fire = n < 0.5F ? HighSkyClient.mix(DARK, MIDDLE, n * 2.0F) : HighSkyClient.mix(MIDDLE, BRIGHT, n * 2.0F - 1.0F);
				float edge = 1.0F - (float) Mth.clamp(-facing.dot(look), 0.0, 1.0);
				at[r][g] = on(disc, a, b, disc.at());
				colour[r][g] = 0xFF000000 | HighSkyClient.mix(fire, RIM, edge * edge * 0.7F);
			}
		}
		for (int r = 0; r < RINGS; r++) {
			for (int g = 0; g < PIECES; g++) {
				HighSkyClient.quad(buffer, pose,
					at[r][g], colour[r][g], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					at[r][g + 1], colour[r][g + 1], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					at[r + 1][g + 1], colour[r + 1][g + 1], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V,
					at[r + 1][g], colour[r + 1][g], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
			}
		}
	}

	private static float[] on(HighSkyClient.Disc disc, double a, double b, float at) {
		return HighSkyClient.onPlane(disc.n(), disc.side(), disc.up(), a, b, at);
	}

	// ---------------------------------------------------------------- the tear

	/** This side's end of it: a tall jagged split, white along its lips, with the light of the other side in it. */
	private static void tear(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.level.dimension() != SpaceFlight.DEEP_SPACE || !FarShore.seenOpen()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Vec3 end = FarShore.end(camera), rel = end.subtract(camera);
		double far = rel.length();
		if (far < 1.0 || hidden(camera, end, far)) {
			return;
		}
		// (from far off it's laid nearer and smaller, so it's always inside the sky)
		double at = Math.min(far, minecraft.options.getEffectiveRenderDistance() * 16.0 * LAID);
		float scale = (float) (at / far * Math.max(1.0, far / SHOWS));
		Vec3 middle = rel.scale(at / far);
		Vec3 flat = new Vec3(rel.x, 0.0, rel.z);
		Vec3 side = flat.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-flat.z, 0.0, flat.x).normalize();
		Vec3 back = rel.scale(1.0 / far);
		boolean over = FarShore.over(camera);
		float time = minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float beat = 1.0F + 0.08F * Mth.sin(time * 0.07F);
		int light = over ? 0x4A8CFF : 0xFF4A22, deep = over ? 0x0E2A66 : 0xA81E10;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			// (each a little nearer than the last: the glow, the lips, then what shows between them)
			strip(buffer, pose, middle.add(back.scale(0.6 * scale)), side, scale, 5.0F * beat, 1.06F, 0x20 << 24 | light, time);
			strip(buffer, pose, middle.add(back.scale(0.4 * scale)), side, scale, 2.4F * beat, 1.03F, 0x48 << 24 | light, time);
			strip(buffer, pose, middle.add(back.scale(0.2 * scale)), side, scale, 1.25F, 1.0F, 0xFFFFF4E4, time);
			strip(buffer, pose, middle, side, scale, 0.85F, 0.94F, 0xFF000000 | deep, time);
		});
	}

	/** One layer of it: {@code wide} times its width and {@code high} times its height. */
	private static void strip(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, Vec3 side, float scale, float wide, float high, int colour, float time) {
		Vec3 left = null, right = null;
		for (int i = 0; i <= LENGTHS; i++) {
			float t = 2.0F * i / LENGTHS - 1.0F;
			float half = WIDE * (float) Math.pow(1.0 - t * t, 0.8) * (0.55F + 0.45F * jag(i)) * wide;
			float lean = LEANS * (jag(i + 40) - 0.5F) * (1.0F - t * t) + 0.5F * Mth.sin(time * 0.05F + i * 0.7F);
			Vec3 spine = middle.add(side.scale(lean * scale)).add(0.0, t * HIGH * high * scale, 0.0);
			Vec3 l = spine.subtract(side.scale(half * scale)), r = spine.add(side.scale(half * scale));
			if (left != null) {
				both(buffer, pose, left, right, r, l, colour);
			}
			left = l;
			right = r;
		}
	}

	/** Its raggedness, 0 to 1: the same always at each length of it. */
	private static float jag(int i) {
		int h = i * 0x5BD1E995 ^ 0x2F6B7C11;
		h = (h ^ h >>> 15) * 0x27D4EB2D;
		return (h >>> 16 & 0xFFFF) / 65535.0F;
	}

	/** Whether a world, or the sun over there, stands in front of it. */
	private static boolean hidden(Vec3 camera, Vec3 end, double far) {
		if (FarShore.over(camera)) {
			return covers(FarShore.SUN, FarShore.SUN_RADIUS, camera, end, far);
		}
		if (covers(SpaceFlight.SUN, SpaceFlight.SUN_RADIUS, camera, end, far)) {
			return true;
		}
		for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
			Vec3 centre = SpaceFlight.centre(world);
			if (centre != null && covers(centre, SpaceFlight.size(world), camera, end, far)) {
				return true;
			}
		}
		return false;
	}

	private static boolean covers(Vec3 centre, double radius, Vec3 camera, Vec3 end, double far) {
		Vec3 way = end.subtract(camera).scale(1.0 / far), rel = centre.subtract(camera);
		double along = rel.dot(way);
		return along > 0.0 && along < far && rel.subtract(way.scale(along)).lengthSqr() < radius * radius;
	}

	/** A quad seen from either side. */
	private static void both(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int colour) {
		if (HighSkyClient.faces(a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z)) {
			corner(buffer, pose, a, colour);
			corner(buffer, pose, b, colour);
			corner(buffer, pose, c, colour);
			corner(buffer, pose, d, colour);
		} else {
			corner(buffer, pose, d, colour);
			corner(buffer, pose, c, colour);
			corner(buffer, pose, b, colour);
			corner(buffer, pose, a, colour);
		}
	}

	private static void corner(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, int colour) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(colour).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}
}
