package com.jaymospowers.client.power.nanite.gadget;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.client.power.nanite.seed.SeedLook;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A Naniteball's nanites on a creature (see NaniteEating): grey cubes clinging all over it and crawling slowly about,
 * a few of them lit. They stay on it as it moves, and they're gone a moment after the world stops saying they're there.
 * Fire burns them off: one by one they glow, fly off as embers and go out (over about a second; in lava, all at once).
 */
public final class NaniteCoatLook {
	private NaniteCoatLook() {
	}

	/** A coat: since when we've drawn it, and until when (the world says so again every few ticks while it lasts). */
	private static final class Coat {
		final double start;
		double until;
		/** Burning off: since when, over how long, and where the creature was when it started (the embers stay there). */
		double burnStart = -1.0;
		double burnSpan;
		Vec3 burnAt = Vec3.ZERO;

		Coat(final double start, final double until) {
			this.start = start;
			this.until = until;
		}
	}

	/** How long fire takes to burn a coat off (seconds), and how long an ember glows as it flies off. */
	private static final double FIRE_SPAN = 0.9;
	private static final double LAVA_SPAN = 0.08;
	private static final double EMBER_LIFE = 0.55;

	/** One cube this frame (where, from the camera; half its size; lit or which grey; how bright a lit one is now). */
	private record Cube(float x, float y, float z, float half, boolean lit, int color, float pulse) {
	}

	/** How long a coat stays after the last word of it, and how long it takes to come and go (seconds). */
	private static final double HOLD = 0.35;
	private static final double GROW = 0.15;
	private static final double FADE = 0.3;
	private static final Map<Integer, Coat> COATS = new HashMap<>();

	/** The world says the nanites are on this creature (its entity id). */
	public static void coated(final int entityId) {
		final double t = SeedLook.now();
		synchronized (COATS) {
			final Coat coat = COATS.get(entityId);
			if (coat == null || t > coat.until + FADE) {
				COATS.put(entityId, new Coat(t, t + HOLD));
			} else {
				coat.until = t + HOLD;
			}
		}
	}

	/** ...that fire has caught them: they burn off over about a second. */
	public static void burning(final int entityId) {
		burn(entityId, FIRE_SPAN);
	}

	/** ...or that lava took them: all at once. */
	public static void burnt(final int entityId) {
		burn(entityId, LAVA_SPAN);
	}

	private static void burn(final int entityId, final double span) {
		final Minecraft minecraft = Minecraft.getInstance();
		final Entity body = minecraft.level != null ? minecraft.level.getEntity(entityId) : null;
		if (body == null) {
			return;
		}
		final double t = SeedLook.now();
		synchronized (COATS) {
			final Coat coat = COATS.get(entityId);
			if (coat == null || coat.burnStart >= 0.0 && coat.burnSpan <= span) {
				return;
			}
			coat.burnStart = t;
			coat.burnSpan = span;
			coat.burnAt = body.position();
			coat.until = t + span + EMBER_LIFE;
		}
	}

	public static void clear() {
		synchronized (COATS) {
			COATS.clear();
		}
	}

	/** A number from 0 to 1 that's always the same for these two numbers. */
	private static float hash(final long a, final long b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 40) / (float) (1L << 24);
	}

	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		final double t = SeedLook.now();
		final List<Map.Entry<Entity, Coat>> coats = new ArrayList<>();
		final List<Coat> lost = new ArrayList<>();
		synchronized (COATS) {
			if (COATS.isEmpty()) {
				return;
			}
			COATS.entrySet().removeIf(e -> t > e.getValue().until + FADE
				|| e.getValue().burnStart < 0.0 && minecraft.level.getEntity(e.getKey()) == null);
			for (Map.Entry<Integer, Coat> e : COATS.entrySet()) {
				final Entity body = minecraft.level.getEntity(e.getKey());
				if (body != null) {
					coats.add(Map.entry(body, e.getValue()));
				}
			}
		}
		if (coats.isEmpty()) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final PoseStack poseStack = context.poseStack();
		final List<Cube> cubes = new ArrayList<>();
		final List<Cube> embers = new ArrayList<>();
		for (Map.Entry<Entity, Coat> entry : coats) {
			final Entity body = entry.getKey();
			final Coat coat = entry.getValue();
			// coming on as it lands, going as it ends (a burning coat goes by its embers instead)
			final boolean burning = coat.burnStart >= 0.0;
			final double size = Math.min(1.0, (t - coat.start) / GROW)
				* (burning || t <= coat.until ? 1.0 : Math.max(0.0, 1.0 - (t - coat.until) / FADE));
			if (size <= 0.0) {
				continue;
			}
			if (body == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
				continue; // (your own coat would only get in your eyes)
			}
			final Vec3 at = body.getPosition(partial);
			final double halfWidth = body.getBbWidth() * 0.5 * 0.92;
			final double height = body.getBbHeight() * 0.97;
			final double area = 4.0 * (2.0 * halfWidth) * height + 4.0 * halfWidth * halfWidth;
			final int count = Math.clamp(Math.round(area * 8.0), 10, 70);
			for (int i = 0; i < count; i++) {
				final long id = body.getId();
				final float half = (float) ((0.028 + 0.018 * hash(id, i * 7L)) * size);
				// its own spot on the body (the same every frame), crawling slowly about
				final int side = (int) (hash(id, i * 7L + 1) * 5.0F);
				final double u = Mth.frac(hash(id, i * 7L + 2) + t * (hash(id, i * 7L + 3) - 0.5) * 0.3);
				final double v = Mth.frac(hash(id, i * 7L + 4) + t * (hash(id, i * 7L + 5) - 0.5) * 0.2);
				final double out = half;
				double x;
				double y;
				double z;
				switch (side) {
					case 0 -> {
						x = at.x - halfWidth - out;
						y = at.y + v * height;
						z = at.z + (u * 2.0 - 1.0) * halfWidth;
					}
					case 1 -> {
						x = at.x + halfWidth + out;
						y = at.y + v * height;
						z = at.z + (u * 2.0 - 1.0) * halfWidth;
					}
					case 2 -> {
						x = at.x + (u * 2.0 - 1.0) * halfWidth;
						y = at.y + v * height;
						z = at.z - halfWidth - out;
					}
					case 3 -> {
						x = at.x + (u * 2.0 - 1.0) * halfWidth;
						y = at.y + v * height;
						z = at.z + halfWidth + out;
					}
					default -> {
						x = at.x + (u * 2.0 - 1.0) * halfWidth;
						y = at.y + height + out;
						z = at.z + (v * 2.0 - 1.0) * halfWidth;
					}
				}
				final boolean lit = hash(id, i * 7L + 6) < 0.18F;
				final int color = SeedLook.GOO[(int) (hash(id, i * 7L + 7) * SeedLook.GOO.length) % SeedLook.GOO.length];
				if (burning) {
					// this cube's moment to catch: before it, it glows hotter; after it, it's an ember flying off where the creature was
					final double caught = coat.burnStart + hash(id, i * 7L + 8) * coat.burnSpan;
					if (t >= caught) {
						final double e = t - caught;
						if (e < EMBER_LIFE) {
							final double k = e / EMBER_LIFE;
							final double ox = x - at.x + (hash(id, i * 7L + 9) - 0.5) * 0.7 * k;
							final double oz = z - at.z + (hash(id, i * 7L + 10) - 0.5) * 0.7 * k;
							final double oy = y - at.y + (0.45 + 0.5 * hash(id, i * 7L + 11)) * k + 0.15 * k * k;
							embers.add(new Cube((float) (coat.burnAt.x + ox - eye.x), (float) (coat.burnAt.y + oy - eye.y), (float) (coat.burnAt.z + oz - eye.z),
								(float) (half * (1.0 - 0.6 * k)), true, 0, (float) (1.0 - k)));
						}
						continue;
					}
					final double heat = Math.max(0.0, 1.0 - (caught - t) / 0.25);
					if (heat > 0.0) {
						embers.add(new Cube((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), half * 1.05F, true, 0, (float) (0.4 + 0.6 * heat)));
						continue;
					}
				}
				cubes.add(new Cube((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), half, lit, color,
					(float) (0.5 + 0.5 * Math.sin(t * 9.0 + i * 1.7))));
			}
		}
		if (cubes.isEmpty() && embers.isEmpty()) {
			return;
		}
		final int light = 15728880;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				if (!cube.lit()) {
					batch.cube(buffer, cube.x(), cube.y(), cube.z(), cube.half(), cube.color(), light, OverlayTexture.NO_OVERLAY, true);
				}
			}
		});
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f p = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (Cube cube : cubes) {
				if (!cube.lit()) {
					continue;
				}
				final float half = cube.half() * 0.85F;
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition(cube.x(), cube.y(), cube.z(), p);
				Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.55F + 0.35F * cube.pulse(), 0.5F));
			}
			// embers: from yellow-hot to a dull red glow, fading as they go
			for (Cube ember : embers) {
				final float half = ember.half();
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				m.transformPosition(ember.x(), ember.y(), ember.z(), p);
				final float glow = ember.pulse();
				Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.95F * glow, 0.6F * glow, 0.0F, glow > 0.6F ? 0xFFB347 : 0xFF6A1C));
			}
		});
	}
}
