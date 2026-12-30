package com.jaymospowers.client.wreaths;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.wreaths.WreathShapes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Draws what the sigil wreaths' powers stand in the world ({@link WreathShapes}): Resolve's dome of cut panes, Dread's cage of lightning
 * and its spikes, Devotion's crystal, any wreath's shield, and the sky going dark for The Long Dark. Each comes up, stands and goes by its own clock, all of it
 * worked out here from the one packet.
 *
 * <p>Cost a frame, for each one up: a dome 384 quads (128 in low-end mode), a cage at most 200, spikes 72, a crystal 60. The Long Dark
 * draws nothing: it only darkens the sky's colour and its light. With none up, nothing runs but an empty check.
 */
public final class WreathShapesClient {
	private static final double VIEW = 128.0;
	/** How long each takes to come up and to go (ticks). */
	private static final float UP = 7.0F, GOING = 8.0F, SKY_FADE = 24.0F;
	/** The sky under The Long Dark, how much of it is left of itself, and how much of its light. */
	private static final Vector3f NIGHT = new Vector3f(0.02F, 0.015F, 0.03F);
	private static final float DEPTH = 0.92F, LIGHT = 0.75F;
	/** More than this many at once and the oldest goes. */
	private static final int MOST = 32;

	private static final class Up {
		final WreathShapes.Shape shape;
		float age;

		Up(WreathShapes.Shape shape) {
			this.shape = shape;
		}
	}

	private static final List<Up> SHAPES = new ArrayList<>();
	private static float dark, darkO;

	private WreathShapesClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(WreathShapes.Shape.TYPE, (shape, context) -> take(shape));
		ClientTickEvents.END_CLIENT_TICK.register(WreathShapesClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(WreathShapesClient::render);
	}

	private static void take(WreathShapes.Shape shape) {
		// (another round the same body takes the first one's place; one of no length only breaks it)
		float age = 0.0F;
		if (shape.entity() >= 0) {
			for (Up up : SHAPES) {
				if (shape.kind() == WreathShapes.SHIELD && up.shape.kind() == shape.kind() && up.shape.entity() == shape.entity()) {
					// (still up: it doesn't come up again)
					age = Math.min(up.age, UP);
				}
			}
			SHAPES.removeIf(up -> up.shape.entity() == shape.entity() && up.shape.kind() == shape.kind());
		}
		if (shape.ticks() > 0) {
			if (SHAPES.size() >= MOST) {
				SHAPES.remove(0);
			}
			Up up = new Up(shape);
			up.age = age;
			SHAPES.add(up);
		}
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			SHAPES.clear();
			dark = darkO = 0.0F;
			return;
		}
		darkO = dark;
		if (minecraft.isPaused() || SHAPES.isEmpty() && dark == 0.0F) {
			return;
		}
		boolean under = false;
		for (Up up : SHAPES) {
			up.age++;
			under |= up.shape.kind() == WreathShapes.DARK && up.age < up.shape.ticks() - SKY_FADE;
		}
		SHAPES.removeIf(up -> up.age >= up.shape.ticks());
		dark = Mth.clamp(dark + (under ? 1.0F : -1.0F) / SKY_FADE, 0.0F, 1.0F);
	}

	// ---- The Long Dark -------------------------------------------------------------------------------------------------

	private static float dark(float partial) {
		float k = Mth.lerp(partial, darkO, dark);
		return k * k * (3.0F - 2.0F * k);
	}

	/** From the sky's extractRenderState: the dark over this frame's sky. The stars go out with it. */
	public static void sky(float partial, SkyRenderState state) {
		float k = dark(partial) * DEPTH;
		if (k <= 0.0F) {
			return;
		}
		state.skyColor = new Vector3f(state.skyColor).lerp(NIGHT, k);
		state.starBrightness *= 1.0F - k;
		Vector4f glow = new Vector4f(state.sunriseAndSunsetColor);
		glow.w *= 1.0F - k;
		state.sunriseAndSunsetColor = glow;
	}

	/** From the lightmap's extract: the sky's light goes with it, and torches don't. */
	public static void light(float partial, LightmapRenderState state) {
		float k = dark(partial) * LIGHT;
		if (k > 0.0F) {
			state.skyFactor *= 1.0F - k;
		}
	}

	// ---- the solid ones ------------------------------------------------------------------------------------------------

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (SHAPES.isEmpty() || minecraft.level == null) {
			return;
		}
		float partial = minecraft.isPaused() ? 0.0F : minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean low = LowEndMode.on();
		for (Up up : SHAPES) {
			WreathShapes.Shape shape = up.shape;
			if (shape.kind() == WreathShapes.DARK) {
				continue;
			}
			Vec3 at = shape.at();
			if (shape.entity() >= 0) {
				Entity body = minecraft.level.getEntity(shape.entity());
				if (body == null || body.isRemoved()) {
					continue;
				}
				at = body.getPosition(partial);
			}
			if (at.distanceToSqr(camera) > VIEW * VIEW) {
				continue;
			}
			float age = Math.min(up.age + partial, shape.ticks()), grown = Math.min(1.0F, age / UP), left = Math.min(1.0F, (shape.ticks() - age) / GOING);
			// (comes up quick and settles)
			grown = 1.0F - (1.0F - grown) * (1.0F - grown);
			Vec3 from = at.subtract(camera);
			switch (shape.kind()) {
				case WreathShapes.DOME -> dome(context, shape, from, age, grown, left, low);
				case WreathShapes.CAGE -> cage(context, shape, from, age, grown, left);
				case WreathShapes.SPIKES -> spikes(context, shape, from, age, left);
				case WreathShapes.SHIELD -> shield(context, shape, from, time(minecraft, partial), grown, left, low,
					shape.entity() == minecraft.player.getId() && minecraft.options.getCameraType().isFirstPerson());
				case WreathShapes.CRYSTAL -> crystal(context, shape, from, age, grown, left);
				default -> {
				}
			}
		}
	}

	private static Vec3 on(double r, float up, float round) {
		return new Vec3(Mth.cos(up) * Mth.cos(round) * r, Mth.sin(up) * r, Mth.cos(up) * Mth.sin(round) * r);
	}

	private static int pale(int rgb, float by) {
		return ARGB.color(255, (int) Mth.lerp(by, rgb >> 16 & 255, 255), (int) Mth.lerp(by, rgb >> 8 & 255, 255), (int) Mth.lerp(by, rgb & 255, 255)) & 0xFFFFFF;
	}

	/** Panes laid like cut stone, a light running up through them, and a bright seam where it meets the ground. */
	private static void dome(LevelRenderContext context, WreathShapes.Shape shape, Vec3 at, float age, float grown, float left, boolean low) {
		int rings = low ? 4 : 8, sides = low ? 16 : 24, rgb = shape.color(), bright = pale(rgb, 0.6F);
		double r = shape.size();
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < rings; i++) {
				// (rises out of the ground, ring on ring)
				float a = Mth.HALF_PI * i / rings, b = Mth.HALF_PI * (i + 1) / rings, here = Mth.clamp(grown * rings - i, 0.0F, 1.0F);
				if (here <= 0.0F) {
					break;
				}
				float run = Math.max(0.0F, 1.0F - Math.abs(Mth.frac(age / 50.0F) * (rings + 2) - 1.0F - i));
				for (int j = 0; j < sides; j++) {
					// (each ring's panes are set half a pane round from the last's)
					float u = Mth.TWO_PI * (j + (i & 1) * 0.5F) / sides, v = u + Mth.TWO_PI / sides, lit = Flat.hash(shape.seed(), i * sides + j, 0);
					int color = ARGB.color((int) ((16 + 40 * lit * lit + 46 * run) * here * left), lit > 0.6F ? bright : rgb);
					Flat.both(buffer, pose, at.add(on(r, a, u)), color, at.add(on(r, b, u)), color, at.add(on(r, b, v)), color, at.add(on(r, a, v)), color);
				}
			}
			Flat.band(buffer, pose, at.add(0.0, 0.08, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), r - 0.5, r, low ? 24 : 48,
				ARGB.color(0, rgb), ARGB.color((int) (200 * grown * left), bright));
		});
	}

	private static float time(Minecraft minecraft, float partial) {
		return minecraft.level.getGameTime() % 24000L + partial;
	}

	/** Light all round a body: a net of thin lines over a faint skin, a glint going round it. From inside, only the lines, and fainter. */
	private static void shield(LevelRenderContext context, WreathShapes.Shape shape, Vec3 at, float time, float grown, float left, boolean low, boolean own) {
		int rings = low ? 4 : 8, sides = low ? 8 : 14, rgb = shape.color(), bright = pale(rgb, 0.55F);
		double r = (shape.high() * 0.5 + 0.35) * grown;
		Vec3 middle = at.add(0.0, shape.high() * 0.42, 0.0);
		float seen = left * (own ? 0.3F : 1.0F);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < rings; i++) {
				float a = -Mth.HALF_PI + Mth.PI * i / rings, b = -Mth.HALF_PI + Mth.PI * (i + 1) / rings;
				for (int j = 0; j < sides; j++) {
					float u = Mth.TWO_PI * (j + (i & 1) * 0.5F) / sides + time * 0.006F, v = u + Mth.TWO_PI / sides;
					float glint = Math.max(0.0F, 1.0F - 2.2F * Math.abs(Mth.frac(time / 70.0F + i * 0.06F) - j / (float) sides));
					Vec3 p = middle.add(on(r, a, u)), q = middle.add(on(r, b, u)), s = middle.add(on(r, b, v)), t = middle.add(on(r, a, v));
					if (!own) {
						int skin = ARGB.color((int) ((14 + 44 * glint) * seen), rgb);
						Flat.both(buffer, pose, p, skin, q, skin, s, skin, t, skin);
					}
					int line = ARGB.color((int) ((70 + 120 * glint) * seen), bright);
					strip(buffer, pose, p, q, 0.012, line);
					strip(buffer, pose, q, s, 0.012, line);
				}
			}
		});
	}

	/** A strip from {@code a} to {@code b}, {@code half} to each side of it, turned to the eye. */
	private static void strip(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, double half, int color) {
		Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5));
		if (side.lengthSqr() < 1.0E-6) {
			return;
		}
		side = side.normalize().scale(half);
		Flat.both(buffer, pose, a.subtract(side), color, a.add(side), color, b.add(side), color, b.subtract(side), color);
	}

	/** Bars of lightning that never hold still, between a ring at the feet and one overhead. */
	private static void cage(LevelRenderContext context, WreathShapes.Shape shape, Vec3 at, float age, float grown, float left) {
		int bars = 8, joints = 5, roll = (int) (age / 2.0F), rgb = shape.color(), white = pale(rgb, 0.75F);
		double r = shape.size(), high = shape.high() * grown;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int k = 0; k < bars; k++) {
				float round = Mth.TWO_PI * k / bars;
				Vec3 was = null;
				for (int j = 0; j <= joints; j++) {
					boolean end = j == 0 || j == joints;
					double off = end ? 0.0 : 0.16 * (Flat.hash(shape.seed() + roll, k * 8 + j, 1) - 0.5), out = r + (end ? 0.0 : 0.16 * (Flat.hash(shape.seed() + roll, k * 8 + j, 2) - 0.5));
					Vec3 now = at.add(Mth.cos(round) * out - Mth.sin(round) * off, high * j / joints, Mth.sin(round) * out + Mth.cos(round) * off);
					if (was != null) {
						strip(buffer, pose, was, now, 0.07, ARGB.color((int) (130 * left), rgb));
						strip(buffer, pose, was, now, 0.022, ARGB.color((int) (255 * left), white));
					}
					was = now;
				}
			}
			Vec3 x = new Vec3(1.0, 0.0, 0.0), z = new Vec3(0.0, 0.0, 1.0);
			int hoop = ARGB.color((int) (210 * left), white);
			Flat.band(buffer, pose, at.add(0.0, 0.05, 0.0), x, z, r - 0.05, r + 0.05, 16, hoop, hoop);
			Flat.band(buffer, pose, at.add(0.0, high, 0.0), x, z, r - 0.05, r + 0.05, 16, hoop, hoop);
		});
	}

	/** Four-sided spikes driven up out of the ground, the tallest in the middle, and drawn back down. */
	private static void spikes(LevelRenderContext context, WreathShapes.Shape shape, Vec3 at, float age, float left) {
		int many = 18, rgb = shape.color();
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int k = 0; k < many; k++) {
				double out = Math.sqrt((k + 0.4) / many) * shape.size() * 0.92, turn = k * 2.39996 + Flat.hash(shape.seed(), k, 1) * 0.5;
				float up = Mth.clamp((age - k * 0.18F) / 3.0F, 0.0F, 1.0F) * left;
				if (up <= 0.0F) {
					continue;
				}
				double tall = shape.high() * (1.0 - 0.5 * out / shape.size()) * (0.7 + 0.5 * Flat.hash(shape.seed(), k, 2)) * up, wide = 0.17 + 0.1 * Flat.hash(shape.seed(), k, 3);
				Vec3 lean = new Vec3(Math.cos(turn), 0.0, Math.sin(turn)), root = at.add(lean.scale(out)), tip = root.add(lean.scale(tall * 0.3)).add(0.0, tall, 0.0);
				for (int side = 0; side < 4; side++) {
					double a = turn + side * Math.PI / 2.0, b = a + Math.PI / 2.0;
					Vec3 p = root.add(Math.cos(a) * wide, 0.0, Math.sin(a) * wide), q = root.add(Math.cos(b) * wide, 0.0, Math.sin(b) * wide);
					int dark = Flat.shade(rgb, 0.3F + 0.1F * side), point = Flat.shade(pale(rgb, 0.55F), 0.8F + 0.06F * side);
					Flat.both(buffer, pose, p, dark, q, dark, tip, point, tip, point);
				}
			}
		});
	}

	/** A cut crystal shut round a body: six clear faces drawn in to a point above and below, bright along the edges, and shards at its foot. */
	private static void crystal(LevelRenderContext context, WreathShapes.Shape shape, Vec3 at, float age, float grown, float left) {
		int faces = 6, rgb = shape.color(), bright = pale(rgb, 0.65F);
		// (goes as it thaws: fades at the end)
		double r = shape.size() * 1.15 * grown, high = shape.high() * grown;
		double[] up = {0.0, high * 0.18, high * 0.78, high * 1.12}, out = {r * 0.7, r, r * 0.92, 0.0};
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int k = 0; k < faces; k++) {
				double a = Math.PI * 2.0 * k / faces + shape.seed() % 7, b = a + Math.PI * 2.0 / faces;
				float glint = Math.max(0.0F, 1.0F - Math.abs(Mth.frac(age / 36.0F) * faces - k));
				for (int i = 0; i < 3; i++) {
					Vec3 p = ring(at, a, out[i], up[i]), q = ring(at, b, out[i], up[i]), s = ring(at, b, out[i + 1], up[i + 1]), t = ring(at, a, out[i + 1], up[i + 1]);
					int foot = ARGB.color((int) ((70 + 60 * glint) * left), rgb), top = ARGB.color((int) ((44 + 26 * i + 60 * glint) * left), bright);
					Flat.both(buffer, pose, p, foot, q, foot, s, top, t, top);
					strip(buffer, pose, p, t, 0.02, ARGB.color((int) (220 * left), bright));
				}
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int k = 0; k < 6; k++) {
				double turn = k * 1.0472 + Flat.hash(shape.seed(), k, 4), tall = high * (0.18 + 0.2 * Flat.hash(shape.seed(), k, 5)) * left, wide = 0.1 + 0.05 * Flat.hash(shape.seed(), k, 6);
				Vec3 lean = new Vec3(Math.cos(turn), 0.0, Math.sin(turn)), root = at.add(lean.scale(r)), tip = root.add(lean.scale(tall * 0.5)).add(0.0, tall, 0.0);
				for (int side = 0; side < 4; side++) {
					double a = turn + side * Math.PI / 2.0, b = a + Math.PI / 2.0;
					Vec3 p = root.add(Math.cos(a) * wide, 0.0, Math.sin(a) * wide), q = root.add(Math.cos(b) * wide, 0.0, Math.sin(b) * wide);
					int dark = Flat.shade(rgb, 0.5F + 0.1F * side), point = Flat.shade(bright, 0.8F + 0.06F * side);
					Flat.both(buffer, pose, p, dark, q, dark, tip, point, tip, point);
				}
			}
		});
	}

	private static Vec3 ring(Vec3 at, double round, double out, double up) {
		return at.add(Math.cos(round) * out, up, Math.sin(round) * out);
	}
}
