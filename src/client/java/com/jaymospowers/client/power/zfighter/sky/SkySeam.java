package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where two skies touch (Andy's Pangaea picks, 2026-12-31: "white fire crosses the sky"): in the last ten seconds a jagged line of white fire runs from
 * one horizon to the other across the face of the falling world, and widens. It's on the sky and nowhere else, so the ground and the way out stay
 * plain; it grows and never flickers. Two hundred faces for ten seconds; not drawn in low-end mode, where the sky only pales ({@code FallingSky}).
 */
final class SkySeam {
	// ---- tuning ----
	/** How long before they touch it begins (ticks: as the heat does, {@code Scorch}), and what share of that it takes to cross. */
	private static final double LASTS = 200.0, CROSSES = 0.5;
	/** Its pieces from horizon to horizon, and how far it strays from the straight way (radians). */
	private static final int PIECES = 48;
	private static final double STRAYS = 0.05;
	/** Half its width as it begins and as they touch, and how many times wider its glow is. */
	private static final double THIN = 0.004, WIDE = 0.028, GLOW = 5.0;
	private static final int CORE = 0xFFFDF4, LIGHT = 0xFFD9A0;

	private SkySeam() {
	}

	/** Across the sky through {@code to} (the way to the falling world), {@code side} level and {@code up} square to both, {@code distance} off. */
	static void render(LevelRenderContext context, PoseStack poseStack, Incursion.State state, Vec3 to, Vec3 side, Vec3 up, float distance) {
		double left = state.gap() / Incursion.PACE;
		if (left > LASTS || LowEndMode.on()) {
			return;
		}
		double on = 1.0 - Math.max(0.0, left) / LASTS;
		double head = Mth.clamp(on / CROSSES, 0.0, 1.0) * PIECES;
		double half = Mth.lerp(on * on, THIN, WIDE);
		int pieces = Mth.ceil(head);
		context.submitNodeCollector().order(3).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(HighSkyClient.ATLAS), (pose, buffer) -> {
			for (int i = 0; i < pieces; i++) {
				double a = i, b = Math.min(head, i + 1.0);
				// (thin at the point it has got to)
				double wa = half * thick(a, head), wb = half * thick(b, head);
				strip(buffer, pose, to, side, up, a, b, -wa * GLOW, -wb * GLOW, -wa, -wb, 0, 150, LIGHT, distance);
				strip(buffer, pose, to, side, up, a, b, -wa, -wb, wa, wb, 255, 255, CORE, distance);
				strip(buffer, pose, to, side, up, a, b, wa, wb, wa * GLOW, wb * GLOW, 150, 0, LIGHT, distance);
			}
		});
	}

	private static double thick(double at, double head) {
		return Mth.clamp((head - at) / 6.0, 0.08, 1.0) * (0.75 + 0.25 * Math.sin(at * 2.4));
	}

	/** How far off the straight way it is at piece {@code at}: jagged, and always the same. */
	private static double strays(double at) {
		int i = Mth.floor(at);
		return Mth.lerp(at - i, jag(i), jag(i + 1)) * STRAYS;
	}

	private static double jag(int i) {
		return Math.sin(i * 12.9898) * 0.55 + Math.sin(i * 0.37 + 1.1) * 0.8;
	}

	private static Vec3 at(Vec3 to, Vec3 side, Vec3 up, double piece, double off) {
		double across = (piece / PIECES - 0.5) * Math.PI, lift = strays(piece) + off;
		return to.scale(Math.cos(across)).add(side.scale(Math.sin(across))).scale(Math.cos(lift)).add(up.scale(Math.sin(lift)));
	}

	private static void strip(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, Vec3 side, Vec3 up, double a, double b, double lowA, double lowB, double highA, double highB,
		int alphaLow, int alphaHigh, int rgb, float distance) {
		WorldsBurst.soft(buffer, pose, new Vec3[] {at(to, side, up, a, lowA).scale(distance), at(to, side, up, b, lowB).scale(distance), at(to, side, up, b, highB).scale(distance), at(to, side, up, a, highA).scale(distance)},
			new int[] {alphaLow << 24 | rgb, alphaLow << 24 | rgb, alphaHigh << 24 | rgb, alphaHigh << 24 | rgb}, distance * 0.99F);
	}
}
