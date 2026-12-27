package com.jaymospowers.client.power.smoke;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.smoke.SmokeCinderwing;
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
 * Cinderwing, seen by everyone near ({@link SmokeCinderwing}): the bow of flame drawn and gone, a great bird of ash whose feathers
 * burn at their edges, beating its wings; the burning stone it calls; and the pillar, fire inside a turning coat of smoke.
 *
 * <p>Cost a frame, at the most: about 700 quads, and about half that in low-end mode.
 */
final class SmokeCinderwingRenderer {
	private static final double VIEW_DISTANCE = 240.0, HIGH = 90.0, TALL = 44.0;
	private static final int FEATHERS = 11;

	private SmokeCinderwingRenderer() {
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
			SmokeCinderwing.Bird bird = player.getAttached(SmokeCinderwing.BIRD);
			if (bird == null) {
				continue;
			}
			float t = level.getGameTime() - bird.start() + partial;
			if (t < 0.0F || t > bird.over() || bird.where(t).distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean low = LowEndMode.on();
			if (t < SmokeCinderwing.DRAW + 6) {
				bow(context, bird, camera, t);
			}
			if (t >= SmokeCinderwing.DRAW * 0.5F && t < bird.lands() + 3) {
				bird(context, bird, camera, t, low);
			}
			if (t >= bird.lands() && t < bird.struck()) {
				stone(context, bird, camera, (t - bird.lands()) / SmokeCinderwing.FALL, low);
			}
			if (t >= bird.struck()) {
				pillar(context, bird, camera, t - bird.struck(), low);
			}
		}
	}

	private static Vec3 way(SmokeCinderwing.Bird bird, float t) {
		Vec3 way = bird.where(t + 0.6F).subtract(bird.where(t - 0.6F));
		return way.lengthSqr() < 1.0E-6 ? bird.to().subtract(bird.from()).normalize() : way.normalize();
	}

	/** Two limbs of flame bent back from the hand, and a string. */
	private static void bow(LevelRenderContext context, SmokeCinderwing.Bird bird, Vec3 camera, float t) {
		float drawn = Math.min(1.0F, t / SmokeCinderwing.DRAW), fade = 1.0F - Mth.clamp((t - SmokeCinderwing.DRAW) / 6.0F, 0.0F, 1.0F);
		Vec3 ahead = bird.to().subtract(bird.from()).normalize(), side = Flat.side(ahead), up = side.cross(ahead), grip = bird.from().subtract(camera);
		int hot = ARGB.color((int)(230 * fade), 0xFFE2A0), cool = ARGB.color((int)(150 * fade), SmokeCinderwing.EMBER);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			Vec3 hand = grip.subtract(ahead.scale(0.2 + 0.9 * (t < SmokeCinderwing.DRAW ? drawn : 0.0)));
			for (int s = -1; s <= 1; s += 2) {
				Vec3 before = grip;
				for (int j = 1; j <= 6; j++) {
					float share = j / 6.0F;
					Vec3 p = grip.add(up.scale(s * 1.7 * drawn * share)).subtract(ahead.scale(0.75 * share * share));
					double w = 0.16 * (1.0 - share) + 0.03;
					Flat.both(buffer, pose, before.subtract(side.scale(w)), hot, before.add(side.scale(w)), cool, p.add(side.scale(w)), cool, p.subtract(side.scale(w)), hot);
					Flat.both(buffer, pose, before.subtract(ahead.scale(w)), hot, before.add(ahead.scale(w)), cool, p.add(ahead.scale(w)), cool, p.subtract(ahead.scale(w)), hot);
					before = p;
				}
				Vec3 thin = side.scale(0.015);
				Flat.both(buffer, pose, before.subtract(thin), hot, before.add(thin), hot, hand.add(thin), hot, hand.subtract(thin), hot);
			}
		});
	}

	/** The bird: a body, a neck and head, a long tail, and two wings of feathers, dark at the root and burning at the tip. */
	private static void bird(LevelRenderContext context, SmokeCinderwing.Bird bird, Vec3 camera, float t, boolean low) {
		float opened = Mth.clamp((t - SmokeCinderwing.DRAW * 0.5F) / 10.0F, 0.08F, 1.0F), going = Math.max(0.0F, 1.0F - Math.max(0.0F, t - bird.lands()) / 3.0F);
		double size = 5.5 * opened * going;
		if (size <= 0.05) {
			return;
		}
		Vec3 at = bird.where(t).subtract(camera), ahead = way(bird, t), side = Flat.side(ahead), up = side.cross(ahead);
		float beat = Mth.sin(t * 0.55F);
		int feathers = low ? 7 : FEATHERS;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			int ash = Flat.shade(SmokeCinderwing.ASH, 1.0F), pale = Flat.shade(0x6A5E57, 1.0F), burn = Flat.shade(SmokeCinderwing.EMBER, 1.0F);
			// the body, head and beak, as two long diamonds crossed
			Vec3 beak = at.add(ahead.scale(size * 0.62)), breast = at.add(ahead.scale(size * 0.1)), rump = at.subtract(ahead.scale(size * 0.4));
			for (Vec3 w : new Vec3[] {side.scale(size * 0.13), up.scale(size * 0.13)}) {
				Flat.both(buffer, pose, beak, burn, breast.add(w), ash, rump, ash, breast.subtract(w), pale);
			}
			// the tail: three streamers
			for (int s = -1; s <= 1; s++) {
				Vec3 end = rump.subtract(ahead.scale(size * 1.15)).add(side.scale(s * size * 0.3)).add(up.scale(size * 0.12 * Mth.sin(t * 0.4F + s))), w = side.scale(size * 0.07);
				Flat.both(buffer, pose, rump.subtract(w), ash, rump.add(w), ash, end.add(w.scale(1.6)), burn, end.subtract(w.scale(1.6)), burn);
			}
			for (int s = -1; s <= 1; s += 2) {
				for (int k = 0; k < feathers; k++) {
					float share = k / (float)(feathers - 1);
					// the arm rises and falls more toward the tip, and the far feathers sweep back
					double lift = size * (0.12 + 0.55 * beat) * share * share, reach = size * (0.1 + 1.25 * share);
					Vec3 root = breast.add(side.scale(s * reach * 0.72)).add(up.scale(lift * 0.8)).subtract(ahead.scale(size * 0.05 * share));
					double length = size * (0.42 + 0.4 * Mth.sin(share * 2.4F));
					Vec3 tip = breast.add(side.scale(s * reach)).add(up.scale(lift)).subtract(ahead.scale(length));
					Vec3 w = ahead.scale(size * 0.09).add(side.scale(s * size * 0.06));
					Flat.both(buffer, pose, root.add(w), pale, root.subtract(w), ash, tip.subtract(w.scale(0.4)), burn, tip.add(w.scale(0.4)), Flat.shade(0xB8481C, 1.0F));
				}
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			// the fire inside it, and its wake
			Flat.ball(buffer, pose, at, size * 0.16, 5, 8, ARGB.color(150, SmokeCinderwing.EMBER));
			int near = ARGB.color((int)(110 * going), SmokeCinderwing.EMBER), far = ARGB.color(0, SmokeCinderwing.EMBER);
			for (int j = 0; j < 8; j++) {
				Vec3 a = bird.where(t - 1.0F - j * 0.9F).subtract(camera), b = bird.where(t - 1.9F - j * 0.9F).subtract(camera);
				double wa = size * 0.22 * (1.0 - j / 8.0), wb = size * 0.22 * (1.0 - (j + 1) / 8.0);
				int ca = ARGB.color((int)((near >>> 24) * (1.0F - j / 8.0F)), SmokeCinderwing.EMBER), cb = j == 7 ? far : ARGB.color((int)((near >>> 24) * (1.0F - (j + 1) / 8.0F)), SmokeCinderwing.EMBER);
				Flat.both(buffer, pose, a.subtract(side.scale(wa)), ca, a.add(side.scale(wa)), ca, b.add(side.scale(wb)), cb, b.subtract(side.scale(wb)), cb);
			}
		});
	}

	/** The burning stone, {@code share} of the way down. */
	private static void stone(LevelRenderContext context, SmokeCinderwing.Bird bird, Vec3 camera, float share, boolean low) {
		Vec3 slant = new Vec3(Flat.hash(bird.seed(), 0, 0) - 0.5, 0.0, Flat.hash(bird.seed(), 0, 1) - 0.5).scale(70.0);
		float fell = share * share;
		Vec3 high = bird.to().add(slant).add(0.0, HIGH, 0.0), at = high.lerp(bird.to(), fell).subtract(camera), back = high.subtract(bird.to()).normalize(), side = Flat.side(back), up = side.cross(back);
		int rings = low ? 6 : 9, sides = low ? 9 : 14;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			Flat.ball(buffer, pose, at, 3.2, rings, sides, Flat.shade(0x2A211D, 1.0F));
			// slabs of crust standing off it
			for (int k = 0; k < 7; k++) {
				Vec3 out = Flat.around(side, up, k * 0.9F).add(back.scale(Flat.hash(bird.seed(), k, 2) - 0.7)).normalize();
				Flat.cube(buffer, pose, at.add(out.scale(2.9)), 0.9F, k, 0x4A2A1C);
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			Flat.ball(buffer, pose, at, 4.1, rings, sides, ARGB.color(90, SmokeCinderwing.EMBER));
			for (int k = 0; k < (low ? 5 : 9); k++) {
				Vec3 out = Flat.around(side, up, k * Mth.TWO_PI / (low ? 5 : 9)), tail = at.add(back.scale(16.0 + 14.0 * Flat.hash(bird.seed(), k, 3)));
				Vec3 w = out.cross(back).scale(1.6), root = at.add(out.scale(2.6));
				Flat.both(buffer, pose, root.subtract(w), ARGB.color(150, SmokeCinderwing.EMBER), root.add(w), ARGB.color(150, 0xFFD890), tail, ARGB.color(0, SmokeCinderwing.EMBER), tail, ARGB.color(0, SmokeCinderwing.EMBER));
			}
		});
	}

	/** The pillar: fire within, ash turning round it, and the flash of the stone landing. */
	private static void pillar(LevelRenderContext context, SmokeCinderwing.Bird bird, Vec3 camera, float age, boolean low) {
		float up = 1.0F - (float)Math.pow(1.0F - Math.min(1.0F, age / 8.0F), 3.0), fade = 1.0F - Mth.clamp((age - SmokeCinderwing.PILLAR) / SmokeCinderwing.FADE, 0.0F, 1.0F);
		Vec3 at = bird.to().subtract(camera);
		int sides = low ? 10 : 18, joints = 6;
		double tall = TALL * up;
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int shell = 0; shell < 2; shell++) {
				double r = SmokeCinderwing.PILLAR_RADIUS * (shell == 0 ? 0.85 : 0.45) * fade;
				int rgb = shell == 0 ? SmokeCinderwing.EMBER : 0xFFE6B0;
				tower(buffer, pose, at, r, tall, sides, joints, age * 0.25F, 0.12F, ARGB.color((int)((shell == 0 ? 120 : 170) * fade), rgb), ARGB.color(0, rgb));
			}
			if (age < 14.0F) {
				float gone = age / 14.0F;
				Flat.ball(buffer, pose, at, 4.0 + SmokeCinderwing.RADIUS * 0.6 * (1.0 - (1.0 - gone) * (1.0 - gone)), low ? 6 : 10, sides, ARGB.color((int)(130 * (1.0F - gone) * (FlashSettings.tamed() ? 0.4F : 1.0F)), 0xFFC070));
			}
		});
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			// ribbons of ash climbing round it
			for (int k = 0; k < (low ? 4 : 7); k++) {
				Vec3 before = null;
				for (int j = 0; j <= 10; j++) {
					float share = j / 10.0F, turn = k * Mth.TWO_PI / 7.0F + share * 4.0F + age * 0.14F;
					double r = SmokeCinderwing.PILLAR_RADIUS * (1.0 + 0.35 * share) * fade;
					Vec3 p = at.add(Math.cos(turn) * r, tall * share, Math.sin(turn) * r);
					if (before != null) {
						int dark = ARGB.color((int)(150 * fade * (1.0F - share)), SmokeCinderwing.ASH);
						Flat.both(buffer, pose, before.add(0.0, -1.1, 0.0), dark, before.add(0.0, 1.1, 0.0), dark, p.add(0.0, 1.1, 0.0), dark, p.add(0.0, -1.1, 0.0), dark);
					}
					before = p;
				}
			}
		});
	}

	/** A round wall that wavers as it goes up. */
	private static void tower(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, double r, double tall, int sides, int joints, float turn, float waver, int foot, int top) {
		for (int j = 0; j < joints; j++) {
			float sa = j / (float)joints, sb = (j + 1) / (float)joints;
			double ra = r * (1.0 + waver * Mth.sin(sa * 9.0F - turn * 3.0F)), rb = r * (1.0 + waver * Mth.sin(sb * 9.0F - turn * 3.0F));
			int ca = ARGB.color((int)Mth.lerp(sa, foot >>> 24, top >>> 24), foot & 0xFFFFFF), cb = ARGB.color((int)Mth.lerp(sb, foot >>> 24, top >>> 24), foot & 0xFFFFFF);
			for (int i = 0; i < sides; i++) {
				float a = turn + i * Mth.TWO_PI / sides, b = turn + (i + 1) * Mth.TWO_PI / sides;
				Flat.both(buffer, pose, at.add(Mth.cos(a) * ra, tall * sa - 2.0, Mth.sin(a) * ra), ca, at.add(Mth.cos(b) * ra, tall * sa - 2.0, Mth.sin(b) * ra), ca,
					at.add(Mth.cos(b) * rb, tall * sb - 2.0, Mth.sin(b) * rb), cb, at.add(Mth.cos(a) * rb, tall * sb - 2.0, Mth.sin(a) * rb), cb);
			}
		}
	}
}
