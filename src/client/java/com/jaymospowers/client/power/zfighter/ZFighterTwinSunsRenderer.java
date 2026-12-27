package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.zfighter.ZFighterTwinSuns;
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
 * Twin Suns, seen by everyone near ({@link ZFighterTwinSuns}): all of it in the fighter's one ki colour. The first ball is dark at its heart
 * with streaks falling into it; the second is bright through and throws sparks off; the one they make is both, with rings turning round it
 * and a long wake.
 *
 * <p>Cost a frame, at the most: about 900 quads, and about half that in low-end mode.
 */
final class ZFighterTwinSunsRenderer {
	private static final double VIEW_DISTANCE = 200.0;

	private ZFighterTwinSunsRenderer() {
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
			ZFighterTwinSuns.Suns suns = player.getAttached(ZFighterTwinSuns.SUNS);
			if (suns == null || suns.meet().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			float t = level.getGameTime() - suns.start() + partial;
			boolean low = LowEndMode.on(), thrown = suns.second() >= 0;
			if (t < 0.0F || thrown && t > suns.spent() + ZFighterTwinSuns.FADE) {
				continue;
			}
			if (!thrown || t < suns.joined()) {
				float out = Math.min(1.0F, t / suns.hangs());
				first(context, suns, suns.from().lerp(suns.meet(), out).subtract(camera), t, out, low);
				if (thrown) {
					float share = Mth.clamp((t - suns.second()) / (suns.joined() - suns.second()), 0.0F, 1.0F);
					second(context, suns, suns.again().lerp(suns.meet(), share).subtract(camera), t, low);
				}
			} else {
				one(context, suns, camera, t, low);
			}
		}
	}

	/** A colour nearer to white. */
	private static int pale(int rgb, float by) {
		int r = (int)Mth.lerp(by, rgb >> 16 & 255, 255), g = (int)Mth.lerp(by, rgb >> 8 & 255, 255), b = (int)Mth.lerp(by, rgb & 255, 255);
		return r << 16 | g << 8 | b;
	}

	private static void first(LevelRenderContext context, ZFighterTwinSuns.Suns suns, Vec3 at, float t, float out, boolean low) {
		double size = 0.5 + 1.3 * out;
		int rings = low ? 6 : 10, sides = low ? 10 : 16;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> Flat.ball(buffer, pose, at, size * 0.6, rings, sides, Flat.shade(suns.color(), 0.12F)));
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			Flat.ball(buffer, pose, at, size, rings, sides, ARGB.color(100, suns.color()));
			if (out < 1.0F) {
				return;
			}
			// streaks falling in
			int count = low ? 14 : 32;
			for (int k = 0; k < count; k++) {
				float f = (t * 0.05F + Flat.hash(7, k, 0)) % 1.0F;
				float a = Flat.hash(7, k, 1) * Mth.TWO_PI, b = Flat.hash(7, k, 2) * 2.0F - 1.0F;
				Vec3 way = new Vec3(Mth.cos(a), b, Mth.sin(a)).normalize();
				double far = size + 9.0 * (1.0 - f) * (1.0 - f), length = 1.6 * (1.0 - f) + 0.2;
				Vec3 side = Flat.side(way).scale(0.05);
				int near = ARGB.color((int)(190 * f), pale(suns.color(), 0.4F)), gone = ARGB.color(0, suns.color());
				Flat.both(buffer, pose, at.add(way.scale(far)).subtract(side), near, at.add(way.scale(far)).add(side), near, at.add(way.scale(far + length)).add(side), gone,
					at.add(way.scale(far + length)).subtract(side), gone);
			}
		});
	}

	private static void second(LevelRenderContext context, ZFighterTwinSuns.Suns suns, Vec3 at, float t, boolean low) {
		int rings = low ? 6 : 10, sides = low ? 10 : 16;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			Flat.ball(buffer, pose, at, 1.0, rings, sides, ARGB.color(230, pale(suns.color(), 0.7F)));
			Flat.ball(buffer, pose, at, 1.8, rings, sides, ARGB.color(110, suns.color()));
			for (int k = 0; k < (low ? 6 : 12); k++) {
				float a = k * 2.4F + t * 0.5F;
				Vec3 way = new Vec3(Mth.cos(a), Mth.sin(a * 1.7F), Mth.sin(a)).normalize(), side = Flat.side(way).scale(0.08);
				Vec3 tip = at.add(way.scale(3.0 + Mth.sin(t + k)));
				int root = ARGB.color(180, suns.color()), gone = ARGB.color(0, suns.color());
				Flat.both(buffer, pose, at.subtract(side), root, at.add(side), root, tip, gone, tip, gone);
			}
		});
	}

	/** Joined: a breath hanging, then on along its way with a wake behind, then out. */
	private static void one(LevelRenderContext context, ZFighterTwinSuns.Suns suns, Vec3 camera, float t, boolean low) {
		float grown = Mth.clamp((t - suns.joined()) / ZFighterTwinSuns.JOIN, 0.0F, 1.0F), out = Mth.clamp((t - suns.spent()) / ZFighterTwinSuns.FADE, 0.0F, 1.0F);
		double size = ZFighterTwinSuns.SIZE * (0.35 + 0.65 * grown * grown) * (1.0 - out * out);
		if (size <= 0.02) {
			return;
		}
		Vec3 at = suns.where(t).subtract(camera), side = Flat.side(suns.way()), up = side.cross(suns.way());
		int rings = low ? 7 : 12, sides = low ? 12 : 20;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> Flat.ball(buffer, pose, at, size * 0.55, rings, sides, Flat.shade(suns.color(), 0.18F)));
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			Flat.ball(buffer, pose, at, size * 0.8, rings, sides, ARGB.color(110, pale(suns.color(), 0.6F)));
			Flat.ball(buffer, pose, at, size, rings, sides, ARGB.color(90, suns.color()));
			for (int n = 0; n < 2; n++) {
				Vec3 x = Flat.around(side, up, t * 0.2F * (n == 0 ? 1 : -1)), y = Flat.around(suns.way(), Flat.side(x), 0.6F + n);
				Flat.band(buffer, pose, at, x, y, size * 1.15, size * 1.35, low ? 16 : 30, ARGB.color(170, pale(suns.color(), 0.5F)), ARGB.color(0, suns.color()));
			}
			wake(buffer, pose, suns, camera, t, size, side, up);
		});
	}

	private static void wake(VertexConsumer buffer, PoseStack.Pose pose, ZFighterTwinSuns.Suns suns, Vec3 camera, float t, double size, Vec3 side, Vec3 up) {
		for (int j = 0; j < 9; j++) {
			Vec3 a = suns.where(t - j * 1.3F).subtract(camera), b = suns.where(t - (j + 1) * 1.3F).subtract(camera);
			if (a.distanceToSqr(b) < 1.0E-4) {
				return;
			}
			double wa = size * 0.7 * (1.0 - j / 9.0), wb = size * 0.7 * (1.0 - (j + 1) / 9.0);
			int ca = ARGB.color((int)(130 * (1.0F - j / 9.0F)), suns.color()), cb = ARGB.color((int)(130 * (1.0F - (j + 1) / 9.0F)), suns.color());
			for (Vec3 w : new Vec3[] {side, up}) {
				Flat.both(buffer, pose, a.subtract(w.scale(wa)), ca, a.add(w.scale(wa)), ca, b.add(w.scale(wb)), cb, b.subtract(w.scale(wb)), cb);
			}
		}
	}
}
