package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.wild.WildNanites;
import com.jaymospowers.power.nanite.wild.WildStrain;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Footsteps of light, ported from Nanotech Body (its Footsteps of light, MIT): each step leaves glowing prints that fade
 * after a few seconds, kicks up a few sparks, or sends a ring out across the ground like a step on water.
 * <ul>
 * <li><b>Wild nanites</b> (Andy's nanite mob pick f4): every wild nanite mob and every player a wild swarm has taken
 * leaves its strain's own, in the strain's colour, pulsing up from black with it: amethyst prints, crimson sparks,
 * silver ripples.</li>
 * <li><b>The Tinkerer's suit</b> (f5): suited up, a player leaves the ones picked on the powers screen (or none), in the
 * suit's lights' colour ({@link SuitColors#steps}).</li>
 * </ul>
 * Only walking or running on the ground: not while crouching (a quiet way to go), swimming, riding or flying, nor for
 * anyone invisible. Everyone sees everyone's within {@link #RANGE} blocks. Only a look.
 */
public final class FootstepLook {
	private FootstepLook() {
	}

	/**
	 * A step: where (the ground under the foot), which way the foot points (radians), when (seconds), how, in what light
	 * ({@code strain} a wild strain's order, pulsing, or -1 for the steady {@code rgb}), and how big the foot is.
	 */
	private record Step(double x, double y, double z, float yaw, float born, int kind, int rgb, int strain, float size, long seed) {
	}

	/** One walker's walking: the ground covered since the last step, and which foot is next. */
	private static final class Walk {
		double lastX;
		double lastZ;
		double covered;
		boolean left;
		boolean seen;
	}

	private static final float PRINT_LIFE = 4.0F;
	private static final float SPARK_LIFE = 0.8F;
	private static final float RIPPLE_LIFE = 0.7F;
	/** Ground between steps for a player: walking, and running (a longer stride). Other bodies' strides go with their width. */
	private static final double STRIDE = 0.8;
	private static final double RUN_STRIDE = 1.15;
	/** How far apart a player's feet are (from the middle, blocks). */
	private static final float FOOT_OUT = 0.13F;
	/** A player's width: a mob's steps are sized by its width against this. */
	private static final float PLAYER_WIDTH = 0.6F;
	/** Moving faster than this (blocks a tick) a mob is running. */
	private static final double MOB_RUN = 0.2;
	private static final double RANGE = 48.0;
	/** The most showing at once (fewer in low-end mode). */
	private static final int MOST = 240, LOW_END_MOST = 80;

	private static final List<Step> STEPS = new ArrayList<>();
	private static final Map<Integer, Walk> WALKS = new HashMap<>();
	private static int made;

	/** How many steps have left something behind since the game started. */
	public static int made() {
		return made;
	}

	public static void clear() {
		synchronized (STEPS) {
			STEPS.clear();
		}
		WALKS.clear();
	}

	private static float now() {
		return (System.nanoTime() / 1_000_000L) / 1000.0F;
	}

	/** The kind of steps a wild strain leaves (f4). */
	public static int kind(final WildStrain strain) {
		return switch (strain) {
			case AMETHYST -> SuitColors.STEPS_PRINTS;
			case CRIMSON -> SuitColors.STEPS_SPARKS;
			case SILVER -> SuitColors.STEPS_RIPPLES;
		};
	}

	/** Every tick: who has taken a step. */
	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused()) {
			return;
		}
		final float now = now();
		synchronized (STEPS) {
			STEPS.removeIf(step -> now - step.born() > life(step.kind()));
		}
		final Vec3 camera = minecraft.gameRenderer.mainCamera().position();
		final Set<Integer> here = new HashSet<>();
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living) || living.distanceToSqr(camera) > RANGE * RANGE) {
				continue;
			}
			final WildStrain strain = WildNanites.strain(living);
			int kind = SuitColors.STEPS_NONE;
			int rgb = 0;
			if (strain != null) {
				kind = kind(strain);
				rgb = strain.color;
			} else if (living instanceof Player player && suited(player)) {
				final int colors = SuitColors.of(player);
				kind = SuitColors.steps(colors);
				rgb = SuitColors.lightColor(SuitColors.lights(colors));
			}
			if (kind == SuitColors.STEPS_NONE) {
				continue;
			}
			here.add(living.getId());
			step(living, kind, rgb, strain, now);
		}
		WALKS.keySet().retainAll(here);
	}

	/** One body that leaves steps: has it covered a stride since its last one? */
	private static void step(final LivingEntity body, final int kind, final int rgb, final @Nullable WildStrain strain, final float now) {
		final Walk walk = WALKS.computeIfAbsent(body.getId(), id -> new Walk());
		final double dx = body.getX() - walk.lastX;
		final double dz = body.getZ() - walk.lastZ;
		walk.lastX = body.getX();
		walk.lastZ = body.getZ();
		if (!walk.seen || !walking(body)) {
			walk.seen = true;
			walk.covered = 0.0;
			return;
		}
		final double moved = Math.sqrt(dx * dx + dz * dz);
		if (moved > 2.0) {
			walk.covered = 0.0; // (teleported, not walked)
			return;
		}
		walk.covered += moved;
		final float size = body instanceof Player ? 1.0F : Mth.clamp(body.getBbWidth() / PLAYER_WIDTH, 0.6F, 1.8F);
		final boolean running = body instanceof Player player ? player.isSprinting() : moved > MOB_RUN;
		final double stride = (running ? RUN_STRIDE : STRIDE) * Math.sqrt(size);
		if (walk.covered < stride) {
			return;
		}
		walk.covered -= stride;
		walk.left = !walk.left;
		// the foot: beside the middle, on the way it's going
		final float yaw = (float) Math.atan2(-dx, dz);
		final float side = walk.left ? 1.0F : -1.0F;
		final double fx = body.getX() + Math.cos(yaw) * FOOT_OUT * size * side;
		final double fz = body.getZ() + Math.sin(yaw) * FOOT_OUT * size * side;
		synchronized (STEPS) {
			while (STEPS.size() >= (com.jaymospowers.client.LowEndMode.on() ? LOW_END_MOST : MOST)) {
				STEPS.removeFirst();
			}
			STEPS.add(new Step(fx, body.getY(), fz, yaw, now, kind, rgb & 0xFFFFFF, strain == null ? -1 : strain.ordinal(), size,
				body.getRandom().nextLong()));
		}
		made++;
	}

	/** In the Tinkerer's suit, as itself (body-shaped, drawn as cubes). */
	private static boolean suited(final Player player) {
		final NanoState nano = NanoAttachments.get(player);
		return nano.absorbed() && nano.suited() && nano.form().bodyShaped() && NanoLook.drawsCubes(player);
	}

	/** Walking or running on the ground, as itself: steps leave something. */
	private static boolean walking(final LivingEntity body) {
		if (!body.onGround() || body.isCrouching() || body.isSpectator() || body.isInvisible() || body.isPassenger()
			|| body.isInWater() || body.isSwimming() || body.isFallFlying()) {
			return false;
		}
		// (a wild host in another shape, a block or a boat, has no feet)
		return !(body instanceof Player player) || !NanoAttachments.get(player).absorbed() || NanoAttachments.get(player).form().bodyShaped();
	}

	private static float life(final int kind) {
		return kind == SuitColors.STEPS_PRINTS ? PRINT_LIFE : kind == SuitColors.STEPS_SPARKS ? SPARK_LIFE : RIPPLE_LIFE;
	}

	/** Hide Lightning Flashes, or the pack's softer flashes: kept soft. */
	private static boolean calm() {
		final Minecraft minecraft = Minecraft.getInstance();
		return com.jaymospowers.client.FlashSettings.tamed() || minecraft.options != null && minecraft.options.hideLightningFlash().get();
	}

	public static void draw(final LevelRenderContext context) {
		final List<Step> steps;
		synchronized (STEPS) {
			if (STEPS.isEmpty()) {
				return;
			}
			steps = new ArrayList<>(STEPS);
		}
		final Minecraft minecraft = Minecraft.getInstance();
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final float now = now();
		final float calm = calm() ? 0.6F : 1.0F;
		// (a wild strain's steps pulse from black up to its colour and back, with the strain)
		final float beat = 0.5F + 0.5F * Mth.sin(now * Mth.PI);
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f at = new Vector3f();
			final Vector3f a = new Vector3f();
			final Vector3f b = new Vector3f();
			final Vector3f c = new Vector3f();
			final float[] axes = new float[9];
			for (Step step : steps) {
				final float t = (now - step.born()) / life(step.kind());
				if (t < 0.0F || t >= 1.0F) {
					continue;
				}
				final float x = (float) (step.x() - eye.x);
				final float y = (float) (step.y() - eye.y) + 0.015F;
				final float z = (float) (step.z() - eye.z);
				final float s = step.size();
				final float light = calm * (step.strain() >= 0 ? 0.1F + 0.9F * beat : 1.0F);
				switch (step.kind()) {
					case SuitColors.STEPS_PRINTS -> {
						// a print: the sole and the heel, flat on the ground, bright at first, fading
						final float fade = (1.0F - t) * (1.0F - t) * Math.min(1.0F, t * 40.0F);
						final int color = Glow.color(0.8F * fade * light, 0.3F * (1.0F - t), 0.0F, step.rgb());
						final float cos = Mth.cos(step.yaw());
						final float sin = Mth.sin(step.yaw());
						for (int part = 0; part < 2; part++) {
							// (along the foot: the sole in front, the heel behind)
							final float along = (part == 0 ? 0.06F : -0.13F) * s;
							final float halfLong = (part == 0 ? 0.09F : 0.05F) * s;
							final float halfWide = (part == 0 ? 0.075F : 0.065F) * s;
							flat(m, x - sin * along, y, z + cos * along, -sin * halfLong, cos * halfLong, cos * halfWide, sin * halfWide, at, a, b, c, axes);
							Glow.box(buffer, at.x, at.y, at.z, axes, color);
						}
					}
					case SuitColors.STEPS_SPARKS -> {
						// a few sparks kicked up, falling back, going out
						final RandomSource random = RandomSource.create(step.seed());
						final float time = t * SPARK_LIFE;
						for (int k = 0; k < 8; k++) {
							final float angle = random.nextFloat() * Mth.TWO_PI;
							final float out = (0.4F + random.nextFloat() * 0.8F) * s;
							final float up = (1.6F + random.nextFloat() * 1.4F) * Mth.sqrt(s);
							final float sx = x + Mth.cos(angle) * out * time;
							final float sz = z + Mth.sin(angle) * out * time;
							final float sy = y + up * time - 4.9F * time * time;
							if (sy < y - 0.01F) {
								continue;
							}
							final float half = 0.032F * (1.0F - 0.5F * t);
							m.transformPosition(sx, sy, sz, at);
							for (int j = 0; j < 3; j++) {
								m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, a);
								axes[j * 3] = a.x;
								axes[j * 3 + 1] = a.y;
								axes[j * 3 + 2] = a.z;
							}
							Glow.box(buffer, at.x, at.y, at.z, axes, Glow.color(0.95F * (1.0F - t * t) * light, 0.6F, 0.0F, step.rgb()));
						}
					}
					default -> {
						// a ring spreading from the step, easing out, fading
						final float out = 1.0F - (1.0F - t) * (1.0F - t);
						final float r = (0.08F + 0.5F * out) * s;
						final int color = Glow.color(0.55F * (1.0F - t) * light, 0.3F * (1.0F - t), 0.0F, step.rgb());
						final int pieces = 20;
						final float piece = Mth.PI * r / pieces * 1.08F;
						final float w = 0.022F + 0.02F * (1.0F - t);
						for (int k = 0; k < pieces; k++) {
							final float ang = Mth.TWO_PI * (k + 0.5F) / pieces;
							final float cos = Mth.cos(ang);
							final float sin = Mth.sin(ang);
							flat(m, x + cos * r, y, z + sin * r, -sin * piece, cos * piece, cos * w, sin * w, at, a, b, c, axes);
							Glow.box(buffer, at.x, at.y, at.z, axes, color);
						}
					}
				}
			}
		});
	}

	/** A flat glowing piece lying on the ground: its middle, half its length (x, z), half its width (x, z), very thin. */
	private static void flat(final Matrix4f m, final float x, final float y, final float z, final float lx, final float lz, final float wx, final float wz,
		final Vector3f at, final Vector3f a, final Vector3f b, final Vector3f c, final float[] axes) {
		m.transformPosition(x, y, z, at);
		m.transformDirection(lx, 0.0F, lz, a);
		m.transformDirection(wx, 0.0F, wz, b);
		m.transformDirection(0.0F, 0.006F, 0.0F, c);
		axes[0] = a.x;
		axes[1] = a.y;
		axes[2] = a.z;
		axes[3] = b.x;
		axes[4] = b.y;
		axes[5] = b.z;
		axes[6] = c.x;
		axes[7] = c.y;
		axes[8] = c.z;
	}
}
