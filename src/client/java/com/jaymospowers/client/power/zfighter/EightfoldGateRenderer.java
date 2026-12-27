package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.zfighter.divine.EightfoldGate;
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
 * The Eightfold Gate, seen by everyone near ({@link EightfoldGate}): the eight signs, each three strokes whole or broken inside two rings,
 * written across the sky one after another, with nine small circles turning round each; and the golden beam all of them pour into. The
 * lesser beams are {@code MagicFx}'s, sent as they strike.
 *
 * <p>Cost a frame, at the most: about 2,900 quads, and about a third of that in low-end mode (every other small circle, fewer sides).
 */
final class EightfoldGateRenderer {
	private static final double VIEW_DISTANCE = 200.0;
	/** The eight signs, as three strokes each from the outside in: a set bit is a whole stroke. No two alike. */
	private static final int[] STROKES = {7, 3, 5, 1, 0, 4, 2, 6};

	private EightfoldGateRenderer() {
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
			EightfoldGate.Gate gate = player.getAttached(EightfoldGate.GATE);
			if (gate == null || gate.at().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			float t = level.getGameTime() - gate.start() + partial, since = gate.last() < 0 ? -1.0F : t - gate.last();
			if (t < 0.0F || since > EightfoldGate.OVER) {
				continue;
			}
			boolean low = LowEndMode.on();
			signs(context, gate, camera, t, since, low);
			if (since >= 0.0F) {
				beam(context, gate, camera, since, low);
			}
		}
	}

	private static void signs(LevelRenderContext context, EightfoldGate.Gate gate, Vec3 camera, float t, float since, boolean low) {
		float going = since < EightfoldGate.STANDS ? 1.0F : Math.max(0.0F, 1.0F - (since - EightfoldGate.STANDS) / 12.0F);
		if (going <= 0.0F) {
			return;
		}
		Vec3 up = new Vec3(0.0, 1.0, 0.0);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int k = 0; k < EightfoldGate.CIRCLES; k++) {
				int sign = k / (EightfoldGate.ROUND + 1), round = k % (EightfoldGate.ROUND + 1);
				if (low && round > 0 && round % 2 == 0) {
					continue;
				}
				// one sign after another, and its small circles after it
				float written = Mth.clamp((t - sign * 3.5F - round * 0.9F) / 9.0F, 0.0F, 1.0F);
				if (written <= 0.0F) {
					continue;
				}
				Vec3 at = gate.circle(k).subtract(camera);
				float spin = (round % 2 == 0 ? 1 : -1) * t * 0.02F + k;
				Vec3 x = new Vec3(Mth.cos(spin), 0.0, Mth.sin(spin)), z = x.cross(up);
				int bright = ARGB.color((int)(200 * written * going), EightfoldGate.PALE), glow = ARGB.color((int)(130 * written * going), EightfoldGate.GOLD), none = ARGB.color(0, EightfoldGate.GOLD);
				if (round > 0) {
					double r = 1.9 * written;
					int sides = low ? 6 : 9;
					Flat.band(buffer, pose, at, x, z, r * 0.8, r, sides, glow, bright);
					if (!low) {
						Flat.band(buffer, pose, at, x, z, r * 0.25, r * 0.36, 4, none, glow);
					}
					continue;
				}
				double r = 5.2 * written;
				int sides = low ? 16 : 28;
				Flat.band(buffer, pose, at, x, z, r * 0.93, r, sides, glow, bright);
				Flat.band(buffer, pose, at, x, z, r * 0.74, r * 0.78, sides, glow, glow);
				// the sign itself faces out from the middle and doesn't turn
				double turn = sign * Math.PI * 2.0 / EightfoldGate.SIGNS;
				Vec3 out = new Vec3(Math.cos(turn), 0.0, Math.sin(turn)), along = out.cross(up);
				for (int line = 0; line < 3; line++) {
					Vec3 middle = at.add(out.scale(r * (0.3 - 0.3 * line)));
					double half = r * 0.42 * Mth.clamp(written * 3.0F - line, 0.0F, 1.0F);
					if ((STROKES[sign] >> line & 1) != 0) {
						stroke(buffer, pose, middle, along, out, half, r * 0.075, bright);
					} else {
						stroke(buffer, pose, middle.add(along.scale(half * 0.58)), along, out, half * 0.42, r * 0.075, bright);
						stroke(buffer, pose, middle.subtract(along.scale(half * 0.58)), along, out, half * 0.42, r * 0.075, bright);
					}
				}
			}
		});
	}

	private static void stroke(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3 along, Vec3 across, double half, double wide, int color) {
		Vec3 a = along.scale(half), w = across.scale(wide);
		Flat.both(buffer, pose, at.subtract(a).subtract(w), color, at.add(a).subtract(w), color, at.add(a).add(w), color, at.subtract(a).add(w), color);
	}

	/** Eight threads from the signs to a point over the place, then the beam from it to the ground. */
	private static void beam(LevelRenderContext context, EightfoldGate.Gate gate, Vec3 camera, float since, boolean low) {
		float gathered = Mth.clamp(since / EightfoldGate.GATHER, 0.0F, 1.0F), age = since - EightfoldGate.GATHER;
		float fade = since < EightfoldGate.STANDS ? 1.0F : Math.max(0.0F, 1.0F - (since - EightfoldGate.STANDS) / (EightfoldGate.OVER - EightfoldGate.STANDS));
		Vec3 foot = gate.to().subtract(camera), knot = new Vec3(gate.to().x, gate.at().y + EightfoldGate.HEIGHT, gate.to().z).subtract(camera);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int sign = 0; sign < EightfoldGate.SIGNS; sign++) {
				Vec3 from = gate.circle(sign * (EightfoldGate.ROUND + 1)).subtract(camera), to = from.lerp(knot, gathered), way = knot.subtract(from);
				if (way.lengthSqr() < 0.01) {
					continue;
				}
				Vec3 side = Flat.side(way.normalize()).scale(0.5);
				int color = ARGB.color((int)(200 * fade), EightfoldGate.GOLD);
				Flat.both(buffer, pose, from.subtract(side), color, from.add(side), color, to.add(side), color, to.subtract(side), color);
				Vec3 up = new Vec3(0.0, 0.5, 0.0);
				Flat.both(buffer, pose, from.subtract(up), color, from.add(up), color, to.add(up), color, to.subtract(up), color);
			}
			Flat.ball(buffer, pose, knot, 1.0 + 3.0 * gathered * fade, low ? 5 : 8, low ? 8 : 14, ARGB.color((int)(170 * fade), EightfoldGate.PALE));
			if (age <= 0.0F) {
				return;
			}
			float light = fade * (FlashSettings.tamed() ? 0.5F : 1.0F);
			double r = EightfoldGate.LAST_WIDE * Math.min(1.0F, age / 4.0F) * (0.25 + 0.75 * fade);
			int sides = low ? 14 : 26;
			shaft(buffer, pose, foot, knot, r, sides, ARGB.color((int)(80 * light), EightfoldGate.GOLD));
			shaft(buffer, pose, foot, knot, r * 0.7, sides, ARGB.color((int)(110 * light), EightfoldGate.GOLD));
			shaft(buffer, pose, foot, knot, r * 0.35, sides, ARGB.color((int)(210 * light), EightfoldGate.PALE));
			// rings going down it
			for (int n = 0; n < 4; n++) {
				float share = (age * 0.09F + n / 4.0F) % 1.0F;
				Flat.band(buffer, pose, knot.lerp(foot, share), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), r * 1.05, r * 1.3, sides, ARGB.color((int)(160 * light), EightfoldGate.PALE), ARGB.color(0, EightfoldGate.GOLD));
			}
		});
	}

	private static void shaft(VertexConsumer buffer, PoseStack.Pose pose, Vec3 foot, Vec3 top, double r, int sides, int color) {
		for (int j = 0; j < sides; j++) {
			float a = j * Mth.TWO_PI / sides, b = (j + 1) * Mth.TWO_PI / sides;
			Vec3 da = new Vec3(Mth.cos(a) * r, 0.0, Mth.sin(a) * r), db = new Vec3(Mth.cos(b) * r, 0.0, Mth.sin(b) * r);
			Flat.both(buffer, pose, foot.add(da).add(0.0, -4.0, 0.0), color, foot.add(db).add(0.0, -4.0, 0.0), color, top.add(db), color, top.add(da), color);
		}
	}
}
