package com.jaymospowers.client.power.wind;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.wind.WindWholeSky;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The Whole Sky, seen by everyone near ({@link WindWholeSky}): long pale winds winding in to the caster under a wheel of black cloud
 * with lightning running about in it; a breath with nothing moving at all; then one column of light from the clouds to the ground, jagged
 * bolts wrapped round it, that swells, stands and thins away.
 *
 * <p>Cost a frame, at the most: about 1,100 quads, and under half that in low-end mode.
 */
final class WindWholeSkyRenderer {
	private static final double VIEW_DISTANCE = 240.0, CLOUD = 58.0;
	private static final int WINDS = 46, WINDS_LOW = 18, JOINTS = 9;

	private WindWholeSkyRenderer() {
	}

	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (Player player : level.players()) {
			WindWholeSky.Sky sky = player.getAttached(WindWholeSky.SKY);
			if (sky == null) {
				continue;
			}
			float t = level.getGameTime() - sky.start() + partial;
			if (t < 0.0F || t > WindWholeSky.END || sky.at().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean low = LowEndMode.on();
			Vec3 at = sky.at().subtract(camera);
			clouds(context, sky, at, t, low);
			if (t < WindWholeSky.STILL) {
				winds(context, sky, at, t, low);
			}
			if (t >= WindWholeSky.STRIKE) {
				column(context, sky, at, t - WindWholeSky.STRIKE, low);
			}
		}
	}

	/** The wheel of cloud: it closes over, turns, stops with everything else, and is blown open by the column. */
	private static void clouds(LevelRenderContext context, WindWholeSky.Sky sky, Vec3 at, float t, boolean low) {
		float shut = Mth.clamp(t / 50.0F, 0.0F, 1.0F), after = Math.max(0.0F, t - WindWholeSky.STRIKE), thin = shut * Math.max(0.0F, 1.0F - after / 50.0F);
		if (thin <= 0.0F) {
			return;
		}
		int sides = low ? 14 : 26, rings = 4;
		float turn = Math.min(t, WindWholeSky.STILL) * 0.02F;
		double open = after <= 0.0F ? 0.0 : WindWholeSky.COLUMN * Math.min(1.0F, after / 6.0F);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int i = 0; i < rings; i++) {
				double in = open + 70.0 * i / rings, out = open + 70.0 * (i + 1) / rings;
				for (int j = 0; j < sides; j++) {
					// each ring lags the one inside it, so it reads as a whirl
					float a = turn * (rings - i) + j * Mth.TWO_PI / sides, b = a + Mth.TWO_PI / sides;
					float dark = 0.5F + 0.5F * Flat.hash(sky.seed(), i * sides + j, 0);
					int near = ARGB.color((int)(175 * thin * (1.0F - i / (float)rings)), Flat.shade(0x39414F, dark)), far = ARGB.color((int)(175 * thin * (1.0F - (i + 1) / (float)rings)), Flat.shade(0x39414F, dark));
					double y = CLOUD + 5.0 * dark - 4.0 * (rings - i) / rings;
					Vec3 da = new Vec3(Math.cos(a), 0.0, Math.sin(a)), db = new Vec3(Math.cos(b), 0.0, Math.sin(b));
					Flat.both(buffer, pose, at.add(da.scale(in)).add(0.0, y, 0.0), near, at.add(da.scale(out)).add(0.0, y, 0.0), far,
						at.add(db.scale(out)).add(0.0, y, 0.0), far, at.add(db.scale(in)).add(0.0, y, 0.0), near);
				}
			}
		});
		// lightning running about in it, more and more of it, none in the breath
		if (t > 20.0F && t < WindWholeSky.STILL) {
			int bolts = 1 + (int)(4.0F * t / WindWholeSky.STILL), beat = (int)t / 5;
			context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
				for (int n = 0; n < bolts; n++) {
					int k = beat * 8 + n;
					double a = Flat.hash(sky.seed(), k, 1) * Math.PI * 2.0, b = a + 1.0 + Flat.hash(sky.seed(), k, 2), r = 20.0 + 35.0 * Flat.hash(sky.seed(), k, 3);
					jagged(buffer, pose, at.add(Math.cos(a) * r, CLOUD - 5.0, Math.sin(a) * r), at.add(Math.cos(b) * r * 0.5, CLOUD - 6.0, Math.sin(b) * r * 0.5), 3.0, 0.35, sky.seed() + k, 7,
						ARGB.color(FlashSettings.tamed() ? 110 : 220, WindWholeSky.BLUE));
				}
			});
		}
	}

	/** A bolt of {@code joints} straight pieces from one place to another, never two alike. */
	private static void jagged(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, double wild, double wide, int seed, int joints, int color) {
		Vec3 way = to.subtract(from), side = Flat.side(way.normalize()), up = side.cross(way.normalize()), before = from;
		for (int j = 1; j <= joints; j++) {
			double off = j == joints ? 0.0 : wild;
			Vec3 p = from.add(way.scale(j / (double)joints)).add(side.scale((Flat.hash(seed, j, 21) - 0.5) * 2.0 * off)).add(up.scale((Flat.hash(seed, j, 22) - 0.5) * 2.0 * off));
			Flat.both(buffer, pose, before.subtract(side.scale(wide)), color, before.add(side.scale(wide)), color, p.add(side.scale(wide)), color, p.subtract(side.scale(wide)), color);
			Flat.both(buffer, pose, before.subtract(up.scale(wide)), color, before.add(up.scale(wide)), color, p.add(up.scale(wide)), color, p.subtract(up.scale(wide)), color);
			before = p;
		}
	}

	/** The winds coming in: each a long thin ribbon on its own spiral, faster the nearer the breath is. */
	private static void winds(LevelRenderContext context, WindWholeSky.Sky sky, Vec3 at, float t, boolean low) {
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int k = 0; k < (low ? WINDS_LOW : WINDS); k++) {
				// (the exponent speeds it up as it goes on)
				float whole = 1.4F + 2.6F * (t / WindWholeSky.STILL), run = whole * t / WindWholeSky.STILL + Flat.hash(sky.seed(), k, 4), f = run - Mth.floor(run);
				double turn = Flat.hash(sky.seed(), k, 5) * Math.PI * 2.0 + Mth.floor(run), height = 0.4 + 14.0 * Flat.hash(sky.seed(), k, 6);
				Vec3 before = null;
				int dim = 0;
				for (int j = 0; j <= JOINTS; j++) {
					float s = Mth.clamp(f * 1.25F - 0.25F * j / JOINTS, 0.0F, 1.0F);
					double r = WindWholeSky.RADIUS * (1.0 - s) * (1.0 - s) + 1.0, a = turn + s * 3.4;
					Vec3 p = at.add(Math.cos(a) * r, height * (0.35 + 0.65 * (1.0 - s)) + 0.8, Math.sin(a) * r);
					int color = ARGB.color((int)(120 * Mth.sin(s * Mth.PI) * (1.0F - j / (float)JOINTS)), WindWholeSky.WHITE);
					if (before != null) {
						Vec3 w = new Vec3(0.0, 0.07 + 0.1 * (1.0 - s), 0.0);
						Flat.both(buffer, pose, before.subtract(w), dim, before.add(w), dim, p.add(w), color, p.subtract(w), color);
					}
					before = p;
					dim = color;
				}
			}
		});
	}

	private static void column(LevelRenderContext context, WindWholeSky.Sky sky, Vec3 at, float age, boolean low) {
		float whole = WindWholeSky.END - WindWholeSky.STRIKE, out = 1.0F - (float)Math.pow(1.0F - Math.min(1.0F, age / 9.0F), 3.0);
		float in = Mth.clamp((age - 24.0F) / (whole - 24.0F), 0.0F, 1.0F), fade = (1.0F - in * in) * (FlashSettings.tamed() ? 0.45F : 1.0F);
		double r = Math.max(0.05, WindWholeSky.COLUMN * out * (1.0 - in * 0.9));
		int sides = low ? 16 : 30;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			wall(buffer, pose, at, r, sides, ARGB.color((int)(70 * fade), WindWholeSky.BLUE));
			wall(buffer, pose, at, r * 0.7, sides, ARGB.color((int)(90 * fade), WindWholeSky.BLUE));
			wall(buffer, pose, at, r * 0.35, sides, ARGB.color((int)(190 * fade), WindWholeSky.WHITE));
			int beat = (int)(age / 3.0F);
			for (int n = 0; n < (low ? 3 : 7); n++) {
				int k = beat * 8 + n;
				double a = Flat.hash(sky.seed(), k, 7) * Math.PI * 2.0, b = a + 1.6 * Flat.hash(sky.seed(), k, 8) - 0.8;
				jagged(buffer, pose, at.add(Math.cos(a) * r * 1.05, CLOUD, Math.sin(a) * r * 1.05), at.add(Math.cos(b) * r * 1.2, 0.0, Math.sin(b) * r * 1.2), 3.5, 0.3, sky.seed() ^ k, low ? 7 : 12,
					ARGB.color((int)(230 * fade), WindWholeSky.WHITE));
			}
			// running out along the ground
			float gone = Math.min(1.0F, age / 18.0F);
			if (gone < 1.0F) {
				double edge = WindWholeSky.RADIUS * gone;
				Flat.band(buffer, pose, at.add(0.0, 0.5, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), Math.max(0.0, edge - 8.0), edge, sides * 2,
					ARGB.color(0, WindWholeSky.BLUE), ARGB.color((int)(200 * (1.0F - gone) * fade), WindWholeSky.WHITE));
			}
		});
	}

	/** The side of a column, brightest at the foot. */
	private static void wall(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, double r, int sides, int color) {
		int top = ARGB.color((int)((color >>> 24) * 0.55F), color & 0xFFFFFF);
		for (int j = 0; j < sides; j++) {
			float a = j * Mth.TWO_PI / sides, b = (j + 1) * Mth.TWO_PI / sides;
			Vec3 da = at.add(Mth.cos(a) * r, 0.0, Mth.sin(a) * r), db = at.add(Mth.cos(b) * r, 0.0, Mth.sin(b) * r);
			Flat.both(buffer, pose, da.add(0.0, -6.0, 0.0), color, db.add(0.0, -6.0, 0.0), color, db.add(0.0, CLOUD + 6.0, 0.0), top, da.add(0.0, CLOUD + 6.0, 0.0), top);
		}
	}
}
