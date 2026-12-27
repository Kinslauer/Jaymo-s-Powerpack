package com.jaymospowers.client.power.gravity;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.gravity.GravityDyingStar;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The Dying Star, seen by everyone near ({@link GravityDyingStar}): a black ball with a burning rim and a tilted disc of fire turning
 * round it, lumps of the ground under it (in the ground's own colours) winding up and in, then the shell of light it bursts into.
 * All worked out here from the one synced record; the lumps are flat boxes, not blocks or entities, and the ground they seem to come
 * from is whole until the burst digs it. The light round it bends by {@code LensClient}.
 *
 * <p>Cost a frame, at the most: about 2,200 quads, and a third of that in low-end mode.
 */
final class GravityDyingStarRenderer {
	private static final double VIEW_DISTANCE = 220.0;
	private static final int LUMPS = 260, LUMPS_LOW = 90;
	/** How far out the ground is torn from, how big the hole grows, and how far round its disc and rim reach (its own widths). */
	private static final double TORN = 30.0;
	private static final float WHOLE = 5.0F, DISC_IN = 1.5F, DISC_OUT = 3.6F, RIM = 1.3F;

	/** The height and the colour of the ground each lump comes from, found once. */
	private record Torn(long start, float[] y, int[] color) {
	}

	private static final Map<UUID, Torn> TORN_FROM = new HashMap<>();

	private GravityDyingStarRenderer() {
	}

	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean any = false;
		for (Player player : level.players()) {
			GravityDyingStar.Star star = player.getAttached(GravityDyingStar.STAR);
			if (star == null) {
				continue;
			}
			any = true;
			float t = level.getGameTime() - star.start() + partial;
			if (t < 0.0F || t > GravityDyingStar.END || star.at().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean low = LowEndMode.on();
			if (t < GravityDyingStar.BURST) {
				hole(context, star, camera, t, low);
				lumps(context, level, player.getUUID(), star, camera, t, low);
			} else {
				shell(context, star, camera, t - GravityDyingStar.BURST, low);
			}
		}
		if (!any && !TORN_FROM.isEmpty()) {
			TORN_FROM.clear();
		}
	}

	/** Its half-width at {@code t}: grown slowly, then fallen in on itself in the breath before the burst. */
	private static float size(float t) {
		float quiet = GravityDyingStar.BURST - GravityDyingStar.QUIET;
		if (t >= quiet) {
			float in = Math.min(1.0F, (t - quiet) / (GravityDyingStar.QUIET * 0.7F));
			return Mth.lerp(in * in, WHOLE, 0.25F);
		}
		float grown = t / quiet;
		return 0.4F + (WHOLE - 0.4F) * (float)Math.pow(grown, 0.8);
	}

	private static void hole(LevelRenderContext context, GravityDyingStar.Star star, Vec3 camera, float t, boolean low) {
		Vec3 at = star.at().subtract(camera);
		float size = size(t);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) ->
			Flat.ball(buffer, pose, at, size, low ? 8 : 14, low ? 12 : 22, 0xFF000000));
		// the rim always faces who is looking; the disc lies tilted and turns
		Vec3 toCamera = at.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : at.normalize();
		Vec3 rimSide = Flat.side(toCamera), rimUp = rimSide.cross(toCamera);
		Vec3 axis = new Vec3(0.28, 1.0, 0.16).normalize(), side = Flat.side(axis), up = side.cross(axis);
		int sides = low ? 20 : 40, clear = ARGB.color(0, GravityDyingStar.FIRE);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			Flat.band(buffer, pose, at, rimSide, rimUp, size * 0.99, size * RIM, sides, ARGB.color(210, GravityDyingStar.WHITE), clear);
			for (int i = 0; i < sides; i++) {
				// brighter and dimmer stretches run round it, slowly, so it reads as turning
				float a = i * Mth.TWO_PI / sides, b = (i + 1) * Mth.TWO_PI / sides;
				float la = 0.65F + 0.35F * Mth.sin(a * 3.0F - t * 0.16F), lb = 0.65F + 0.35F * Mth.sin(b * 3.0F - t * 0.16F);
				Vec3 da = Flat.around(side, up, a), db = Flat.around(side, up, b);
				double middle = (DISC_IN + DISC_OUT) * 0.42;
				Flat.both(buffer, pose, at.add(da.scale(size * DISC_IN)), ARGB.color((int)(190 * la), GravityDyingStar.WHITE), at.add(da.scale(size * middle)),
					ARGB.color((int)(130 * la), GravityDyingStar.FIRE), at.add(db.scale(size * middle)), ARGB.color((int)(130 * lb), GravityDyingStar.FIRE),
					at.add(db.scale(size * DISC_IN)), ARGB.color((int)(190 * lb), GravityDyingStar.WHITE));
				Flat.both(buffer, pose, at.add(da.scale(size * middle)), ARGB.color((int)(130 * la), GravityDyingStar.FIRE), at.add(da.scale(size * DISC_OUT)), clear,
					at.add(db.scale(size * DISC_OUT)), clear, at.add(db.scale(size * middle)), ARGB.color((int)(130 * lb), GravityDyingStar.FIRE));
			}
		});
	}

	private static void lumps(LevelRenderContext context, ClientLevel level, UUID id, GravityDyingStar.Star star, Vec3 camera, float t, boolean low) {
		Torn torn = TORN_FROM.get(id);
		if (torn == null || torn.start() != star.start()) {
			torn = new Torn(star.start(), new float[LUMPS], new int[LUMPS]);
			Arrays.fill(torn.y(), Float.NaN);
			TORN_FROM.put(id, torn);
		}
		int count = low ? LUMPS_LOW : LUMPS;
		// camera-relative middle, half-size, turn; and its colour
		float[] s = new float[count * 5];
		int[] colors = new int[count];
		int n = 0;
		float in = GravityDyingStar.BURST - GravityDyingStar.QUIET * 0.5F;
		for (int k = 0; k < count; k++) {
			double far = 2.0 + Math.sqrt(Flat.hash(star.seed(), k, 0)) * TORN;
			// the nearest ground goes first
			float lifts = (float)(far / TORN) * 70.0F + Flat.hash(star.seed(), k, 1) * 25.0F;
			if (t < lifts) {
				continue;
			}
			double turn = Flat.hash(star.seed(), k, 2) * Math.PI * 2.0;
			if (Float.isNaN(torn.y()[k])) {
				double x = star.at().x + Math.cos(turn) * far, z = star.at().z + Math.sin(turn) * far;
				torn.y()[k] = Flat.ground(level, x, star.ground(), z);
				BlockPos under = BlockPos.containing(x, torn.y()[k] - 0.5, z);
				int map = level.getBlockState(under).getMapColor(level, under).col;
				torn.color()[k] = map == 0 ? 0x7A6A58 : map;
			}
			float f = Math.min(1.0F, (t - lifts) / (in - lifts));
			if (f >= 1.0F) {
				continue;
			}
			double r = far * (1.0 - Math.pow(f, 1.6)), a = turn + f * f * 8.0;
			float rise = Mth.clamp(f * 1.25F, 0.0F, 1.0F);
			double y = Mth.lerp(rise * rise * (3.0F - 2.0F * rise), torn.y()[k], (float)star.at().y);
			int i = n * 5;
			s[i] = (float)(star.at().x + Math.cos(a) * r - camera.x);
			s[i + 1] = (float)(y - camera.y);
			s[i + 2] = (float)(star.at().z + Math.sin(a) * r - camera.z);
			s[i + 3] = (0.3F + 0.35F * Flat.hash(star.seed(), k, 3)) * (1.0F - f * f * f);
			s[i + 4] = (t - lifts) * 0.08F + k;
			colors[n++] = torn.color()[k];
		}
		int shown = n;
		if (shown > 0) {
			context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
				for (int k = 0; k < shown; k++) {
					int i = k * 5;
					Flat.cube(buffer, pose, new Vec3(s[i], s[i + 1], s[i + 2]), s[i + 3], s[i + 4], colors[k]);
				}
			});
		}
	}

	/** The burst, {@code age} ticks on: one shell of light running out and thinning, and a white heart that goes out inside it. */
	private static void shell(LevelRenderContext context, GravityDyingStar.Star star, Vec3 camera, float age, boolean low) {
		float whole = GravityDyingStar.END - GravityDyingStar.BURST;
		float out = 1.0F - (float)Math.pow(1.0F - Math.min(1.0F, age / 26.0F), 3.0), fade = 1.0F - Math.min(1.0F, age / whole);
		float strength = fade * fade * (FlashSettings.tamed() ? 0.45F : 1.0F);
		Vec3 at = star.at().subtract(camera);
		double r = 1.0 + GravityDyingStar.RADIUS * 0.8 * out;
		int rings = low ? 8 : 14, sides = low ? 12 : 24;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			shellBall(buffer, pose, at, r, rings, sides, ARGB.color((int)(70 * strength), GravityDyingStar.FIRE));
			shellBall(buffer, pose, at, r * 0.82, rings, sides, ARGB.color((int)(50 * strength), GravityDyingStar.WHITE));
			float heart = Math.max(0.0F, 1.0F - age / 20.0F);
			if (heart > 0.0F) {
				shellBall(buffer, pose, at, 3.0 + 9.0 * out, rings, sides, ARGB.color((int)(200 * heart * strength), GravityDyingStar.WHITE));
			}
		});
	}

	/** Both faces of a ball, so it lights those inside it too. */
	private static void shellBall(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, double r, int rings, int sides, int color) {
		Flat.ball(buffer, pose, at, r, rings, sides, color);
		Flat.ball(buffer, pose, at, -r, rings, sides, color);
	}
}
