package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.web.ReefHeart;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The worlds the Black Reef has put out ({@code SpacePlaces.Kind.DEAD}): grey, cold, and each broken in two with the smaller piece come
 * away from the rest. There's no sun to see them by: only what light you've brought, and the red of the Reef on the side that faces it
 * when its heart beats. All of it drawn here; the pieces to be mined round them are the ships' own rocks.
 */
@Environment(EnvType.CLIENT)
final class DeadWorlds {
	// ---- tuning ----
	/** The ball's rings and pieces, and how rough it is (share of its size). */
	private static final int RINGS = 14, PIECES = 24;
	private static final double ROUGH = 0.16;
	/** Where it's broken (from its middle, share of its size), how jagged that is, and how far the piece has come away. */
	private static final double BREAK = 0.34, JAGGED = 0.16, AWAY = 0.42;
	/** Drawn from this far off at the most (blocks), and laid this share of the way out to the sky when it's farther than that. */
	private static final double SEEN = 9000.0, LAID = 0.6, BEFORE = 50.0;
	private static final int PALE = 0x8A888C, DARK = 0x3A393E, INSIDE = 0x242228, RED = 0xB03020;

	/** One of them: its corners (in its own size, round its middle), which piece each belongs to, how rough and light, and its way of breaking. */
	private record Shape(Vec3[][] at, boolean[][] off, float[][] tone, Vec3 way, Vec3 side, Vec3 up) {
	}

	private static final Map<Integer, Shape> SHAPES = new HashMap<>();

	private DeadWorlds() {
	}

	static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(DeadWorlds::draw);
	}

	/** How far off one of them is laid: inside the sky, and before the Reef when it hangs between you and it (the Reef itself is laid close in, {@code HollowSky}). */
	private static double laid(Minecraft minecraft, Vec3 camera, Vec3 rel, double far, double radius) {
		double at = Math.min(far, minecraft.options.getEffectiveRenderDistance() * 16.0 * LAID);
		Vec3 reef = Hollow.REEF.subtract(camera);
		double off = reef.length();
		if (far >= off || at <= BEFORE) {
			return at;
		}
		double apart = Math.acos(Math.clamp(rel.dot(reef) / (far * off), -1.0, 1.0));
		return apart < Math.asin(Math.min(1.0, Hollow.REEF_RADIUS / off)) + Math.asin(Math.min(1.0, radius / far)) ? BEFORE : at;
	}

	private static Shape shape(int which) {
		double turn = which * 2.1, seed = which * 17.3;
		Vec3 way = new Vec3(Math.cos(turn), 0.45, Math.sin(turn)).normalize(), side = way.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(way).normalize();
		Vec3[][] at = new Vec3[RINGS + 1][PIECES + 1];
		boolean[][] off = new boolean[RINGS + 1][PIECES + 1];
		float[][] tone = new float[RINGS + 1][PIECES + 1];
		for (int r = 0; r <= RINGS; r++) {
			double down = Math.PI * r / RINGS;
			for (int p = 0; p <= PIECES; p++) {
				double round = Math.PI * 2.0 * (p % PIECES) / PIECES;
				Vec3 n = way.scale(Math.cos(down)).add(side.scale(Math.sin(down) * Math.cos(round))).add(up.scale(Math.sin(down) * Math.sin(round)));
				float rough = HighSkyClient.cloudNoise(n.x * 2.3 + seed, n.y * 2.3, n.z * 2.3);
				double size = 1.0 - ROUGH + rough * ROUGH * 2.0;
				off[r][p] = Math.cos(down) > BREAK + (HighSkyClient.cloudNoise(Math.cos(round) * 1.8 + seed, 5.0, Math.sin(round) * 1.8) - 0.5) * JAGGED * 2.0;
				at[r][p] = n.scale(size);
				tone[r][p] = HighSkyClient.cloudNoise(n.x * 5.1, n.y * 5.1 + seed, n.z * 5.1);
			}
		}
		return new Shape(at, off, tone, way, side, up);
	}

	private static void draw(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.level.dimension() != SpaceFlight.DEEP_SPACE) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		if (!Hollow.over(camera)) {
			return;
		}
		float beat = ReefHeart.glow(minecraft.level.getGameTime(), 0.5);
		dark(context, minecraft, camera, beat);
		for (int i = 0; i < SpacePlaces.ALL.size(); i++) {
			SpacePlaces.Place place = SpacePlaces.ALL.get(i);
			if (place.kind() != SpacePlaces.Kind.DEAD) {
				continue;
			}
			Vec3 centre = place.centre(), rel = centre.subtract(camera);
			double far = rel.length();
			if (far > SEEN || far < 1.0 || FarShoreSky.hidden(camera, centre, far)) {
				continue;
			}
			Shape shape = SHAPES.computeIfAbsent(i, DeadWorlds::shape);
			// (from far off it's laid nearer and smaller, so it's always inside the sky)
			double at = laid(minecraft, camera, rel, far, place.r()), size = place.r() * at / far;
			Vec3 middle = rel.scale(at / far), reef = Hollow.REEF.subtract(centre).normalize();
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(HighSkyClient.ATLAS), (pose, buffer) -> ball(buffer, pose, shape, middle, size, reef, beat));
		}
	}

	/** Dimmet: a round black thing you'd only see for what it hides, or when the Reef's heart beats and catches the edge of it. */
	private static void dark(LevelRenderContext context, Minecraft minecraft, Vec3 camera, float beat) {
		Vec3 rel = Dimmet.CENTRE.subtract(camera);
		double far = rel.length();
		if (far > SEEN || far <= Dimmet.RADIUS + 1.0 || FarShoreSky.hidden(camera, Dimmet.CENTRE, far)) {
			return;
		}
		double at = laid(minecraft, camera, rel, far, Dimmet.RADIUS), size = Dimmet.RADIUS * at / far;
		Vec3 middle = rel.scale(at / far), reef = Hollow.REEF.subtract(Dimmet.CENTRE).normalize();
		int rings = LowEndMode.on() ? RINGS : RINGS * 2, pieces = LowEndMode.on() ? PIECES : PIECES * 2;
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(HighSkyClient.ATLAS), (pose, buffer) -> {
			for (int r = 0; r < rings; r++) {
				for (int p = 0; p < pieces; p++) {
					Vec3 a = round(r, p, rings, pieces), b = round(r, p + 1, rings, pieces), c = round(r + 1, p + 1, rings, pieces), d = round(r + 1, p, rings, pieces);
					quad(buffer, pose, middle.add(a.scale(size)), dusk(a, reef, beat), middle.add(b.scale(size)), dusk(b, reef, beat), middle.add(c.scale(size)), dusk(c, reef, beat),
						middle.add(d.scale(size)), dusk(d, reef, beat));
				}
			}
		});
	}

	private static Vec3 round(int r, int p, int rings, int pieces) {
		double down = Math.PI * r / rings, turn = Math.PI * 2.0 * p / pieces;
		return new Vec3(Math.sin(down) * Math.cos(turn), Math.cos(down), Math.sin(down) * Math.sin(turn));
	}

	private static int dusk(Vec3 n, Vec3 reef, float beat) {
		return ARGB.srgbLerp(0.05F + beat * (float) Math.max(0.0, n.dot(reef)) * 0.75F, 0xFF060608, 0xFF000000 | RED);
	}

	private static void ball(VertexConsumer buffer, PoseStack.Pose pose, Shape shape, Vec3 middle, double size, Vec3 reef, float beat) {
		int step = LowEndMode.on() ? 2 : 1;
		Vec3 gone = shape.way().scale(AWAY);
		for (int r = 0; r < RINGS; r += step) {
			for (int p = 0; p < PIECES; p += step) {
				boolean off = shape.off()[r][p];
				int r1 = Math.min(RINGS, r + step), p1 = p + step;
				Vec3 a = corner(shape, r, p, off, gone), b = corner(shape, r, p1, off, gone), c = corner(shape, r1, p1, off, gone), d = corner(shape, r1, p, off, gone);
				Vec3 pa = middle.add(a.scale(size)), pb = middle.add(b.scale(size)), pc = middle.add(c.scale(size)), pd = middle.add(d.scale(size));
				quad(buffer, pose, pa, shade(shape.at()[r][p], shape.tone()[r][p], pa, reef, beat), pb, shade(shape.at()[r][p1], shape.tone()[r][p1], pb, reef, beat),
					pc, shade(shape.at()[r1][p1], shape.tone()[r1][p1], pc, reef, beat), pd, shade(shape.at()[r1][p], shape.tone()[r1][p], pd, reef, beat));
			}
		}
		// what it was inside: a dark ragged face on each side of the break
		for (int p = 0; p < PIECES; p += step) {
			Vec3 one = rim(shape, p), two = rim(shape, p + step);
			Vec3 in = shape.way().scale(BREAK * 0.55), out = shape.way().scale(BREAK * 1.2);
			face(buffer, pose, middle, size, in, one, two, INSIDE);
			face(buffer, pose, middle, size, out.add(gone), one.add(gone), two.add(gone), INSIDE);
		}
	}

	/** A corner of the ball, moved off with the piece it's drawn as part of; one across the break from it is brought in to the edge of it. */
	private static Vec3 corner(Shape shape, int r, int p, boolean off, Vec3 gone) {
		Vec3 at = shape.at()[r][p];
		if (shape.off()[r][p] != off) {
			at = rim(shape, p);
		}
		return off ? at.add(gone) : at;
	}

	/** The edge of the break at piece {@code p} round it. */
	private static Vec3 rim(Shape shape, int p) {
		double round = Math.PI * 2.0 * (p % PIECES) / PIECES, high = BREAK + ((p * 7 % 5) / 5.0 - 0.4) * JAGGED, out = Math.sqrt(1.0 - high * high);
		return shape.way().scale(high).add(shape.side().scale(out * Math.cos(round))).add(shape.up().scale(out * Math.sin(round))).scale(1.0 - ROUGH * 0.3);
	}

	private static void face(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, double size, Vec3 in, Vec3 one, Vec3 two, int rgb) {
		Vec3 m = middle.add(in.scale(size)), a = middle.add(one.scale(size)), b = middle.add(two.scale(size));
		int edge = ARGB.srgbLerp(0.5F, 0xFF000000 | rgb, 0xFF000000 | DARK);
		quad(buffer, pose, m, 0xFF000000 | rgb, a, edge, b, edge, m, 0xFF000000 | rgb);
	}

	/** Lit by what little comes from where you are, and red by the Reef's beat. */
	private static int shade(Vec3 normal, float tone, Vec3 at, Vec3 reef, float beat) {
		Vec3 n = normal.normalize();
		float facing = (float) Math.max(0.0, -n.dot(at.normalize()));
		int grey = ARGB.srgbLerp(Mth.clamp(tone, 0.0F, 1.0F), 0xFF000000 | DARK, 0xFF000000 | PALE);
		int lit = ARGB.srgbLerp(0.22F + 0.78F * facing, 0xFF08080A, grey);
		float glow = beat * (float) Math.max(0.0, n.dot(reef)) * 0.6F;
		return glow <= 0.0F ? lit : ARGB.srgbLerp(glow, lit, 0xFF000000 | RED);
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ka, Vec3 b, int kb, Vec3 c, int kc, Vec3 d, int kd) {
		HighSkyClient.quad(buffer, pose, at(a), ka, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, at(b), kb, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, at(c), kc, HighSkyClient.WHITE_U,
			HighSkyClient.WHITE_V, at(d), kd, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
	}

	private static float[] at(Vec3 p) {
		return new float[] {(float) p.x, (float) p.y, (float) p.z};
	}
}
