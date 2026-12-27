package com.jaymospowers.client.power.gravity;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.gravity.GravityStonewings;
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
 * Stonewings, seen by everyone near ({@link GravityStonewings}): stones come up off the ground and hang in two great wings, slabs for the
 * feathers and lumps along the arm, with a pale light in the gaps; folded back in the dive, with fire ahead of them; and flying apart as
 * they land.
 *
 * <p>Cost a frame, at the most: about 450 quads, and about half that in low-end mode.
 */
final class GravityStonewingsRenderer {
	private static final double VIEW_DISTANCE = 200.0, SPAN = 5.2;
	private static final int[] ROCK = {0x7D7A84, 0x5E5B63, 0x8E8796, 0x6D5F52};

	private GravityStonewingsRenderer() {
	}

	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean low = LowEndMode.on();
		for (Player player : level.players()) {
			GravityStonewings.Wings wings = player.getAttached(GravityStonewings.WINGS);
			if (wings == null || player.distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			float t = level.getGameTime() - wings.since() + partial;
			// through their own eyes the wings are behind them
			if (t < 0.0F || player == minecraft.player && minecraft.options.getCameraType().isFirstPerson() && wings.act() != GravityStonewings.LANDED) {
				continue;
			}
			Vec3 feet = player.getPosition(partial).subtract(camera);
			float turned = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
			Vec3 ahead = new Vec3(-Mth.sin(turned), 0.0, Mth.cos(turned));
			if (wings.act() == GravityStonewings.LANDED) {
				context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> burst(buffer, pose, feet, wings.seed(), t, low));
				continue;
			}
			boolean diving = wings.act() == GravityStonewings.DIVING;
			Vec3 back = feet.add(0.0, player.getBbHeight() * 0.72, 0.0).subtract(ahead.scale(0.28));
			float open = diving ? 1.0F : Math.min(1.0F, t / GravityStonewings.SPREAD), folded = diving ? Math.min(1.0F, t / 6.0F) : 0.0F;
			float beat = diving ? 0.0F : Mth.sin(t * 0.26F);
			context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
				for (int side = -1; side <= 1; side += 2) {
					wing(buffer, pose, back, feet, ahead, side, open, folded, beat, wings.seed(), low);
				}
			});
			context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
				glow(buffer, pose, back, ahead, open, folded, beat, low);
				if (diving) {
					fire(buffer, pose, feet.add(0.0, 1.0, 0.0), player.getDeltaMovement(), t, low);
				}
			});
		}
	}

	/** A point {@code share} of the way along the arm of a wing; {@code beat} lifts it, more toward the tip. */
	private static Vec3 arm(Vec3 back, Vec3 ahead, int side, float share, float folded, float beat) {
		Vec3 out = new Vec3(ahead.z, 0.0, -ahead.x).scale(side);
		double reach = SPAN * share * (1.0 - 0.72 * folded), up = 1.5 * Mth.sin(share * 2.3F) + beat * 1.1 * share * share + folded * 1.8 * share;
		return back.add(out.scale(0.2 + reach)).add(0.0, up * (1.0 - 0.3 * folded), 0.0).subtract(ahead.scale(0.35 * share + folded * 1.2 * share));
	}

	private static void wing(VertexConsumer buffer, PoseStack.Pose pose, Vec3 back, Vec3 feet, Vec3 ahead, int side, float open, float folded, float beat, int seed, boolean low) {
		Vec3 out = new Vec3(ahead.z, 0.0, -ahead.x).scale(side);
		int lumps = low ? 6 : 10, feathers = low ? 8 : 14;
		for (int k = 0; k < lumps; k++) {
			float share = k / (float)(lumps - 1);
			Flat.cube(buffer, pose, coming(arm(back, ahead, side, share, folded, beat), feet, seed, k + side * 40, open), 0.28F - 0.12F * share, k * 1.3F, ROCK[k % ROCK.length]);
		}
		for (int k = 0; k < feathers; k++) {
			float share = (k + 0.6F) / feathers;
			Vec3 root = coming(arm(back, ahead, side, share, folded, beat), feet, seed, k + side * 80, open);
			double length = 1.3 + 1.7 * Mth.sin(share * 2.6F);
			// the feathers hang, and those at the tip point out
			Vec3 way = new Vec3(0.0, -1.0, 0.0).add(out.scale(0.9 * share * (1.0 - folded))).subtract(ahead.scale(0.35 + 0.9 * folded)).normalize();
			Vec3 tip = root.add(way.scale(length * open)), wide = out.scale(0.24 * (1.0 - 0.5 * folded)).add(0.0, 0.1, 0.0);
			Vec3 thick = ahead.scale(0.05 + 0.03 * (k % 2));
			int bright = Flat.shade(ROCK[(k + 1) % ROCK.length], 1.0F), dark = Flat.shade(ROCK[(k + 1) % ROCK.length], 0.7F);
			Flat.both(buffer, pose, root.subtract(wide).add(thick), bright, root.add(wide).add(thick), bright, tip.add(wide.scale(0.55)).add(thick), dark, tip.subtract(wide.scale(0.55)).add(thick), dark);
			Flat.both(buffer, pose, root.add(wide).add(thick), dark, root.add(wide).subtract(thick), dark, tip.add(wide.scale(0.55)).subtract(thick), dark, tip.add(wide.scale(0.55)).add(thick), dark);
		}
	}

	/** Where a stone is on its way from the ground into its place. */
	private static Vec3 coming(Vec3 place, Vec3 feet, int seed, int k, float open) {
		if (open >= 1.0F) {
			return place;
		}
		float a = Flat.hash(seed, k, 0) * Mth.TWO_PI, eased = 1.0F - (1.0F - open) * (1.0F - open);
		double r = 2.0 + 3.0 * Flat.hash(seed, k, 1);
		// (they rise meanwhile: the ground is left behind under them)
		return feet.add(Math.cos(a) * r, -open * 5.0, Math.sin(a) * r).lerp(place, eased);
	}

	private static void glow(VertexConsumer buffer, PoseStack.Pose pose, Vec3 back, Vec3 ahead, float open, float folded, float beat, boolean low) {
		int joints = low ? 5 : 9;
		for (int side = -1; side <= 1; side += 2) {
			for (int j = 0; j < joints; j++) {
				float a = j / (float)joints, b = (j + 1) / (float)joints;
				Vec3 pa = arm(back, ahead, side, a, folded, beat).subtract(ahead.scale(0.12)), pb = arm(back, ahead, side, b, folded, beat).subtract(ahead.scale(0.12));
				int near = ARGB.color((int)(90 * open), GravityStonewings.STONE), far = ARGB.color(0, GravityStonewings.STONE);
				Flat.both(buffer, pose, pa, near, pb, near, pb.add(0.0, -1.9, 0.0), far, pa.add(0.0, -1.9, 0.0), far);
			}
		}
	}

	/** The air burning ahead of the dive. */
	private static void fire(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Vec3 going, float t, boolean low) {
		Vec3 way = going.lengthSqr() < 0.01 ? new Vec3(0.0, -1.0, 0.0) : going.normalize(), side = Flat.side(way), up = side.cross(way), nose = at.add(way.scale(2.0));
		float lit = Math.min(1.0F, t / 5.0F);
		int sides = low ? 8 : 14;
		for (int i = 0; i < sides; i++) {
			float a = i * Mth.TWO_PI / sides, b = (i + 1) * Mth.TWO_PI / sides;
			Vec3 pa = at.add(Flat.around(side, up, a).scale(1.7)), pb = at.add(Flat.around(side, up, b).scale(1.7));
			Vec3 ta = at.subtract(way.scale(7.0 + 2.0 * Mth.sin(t + i))).add(Flat.around(side, up, a).scale(0.9)), tb = at.subtract(way.scale(7.0 + 2.0 * Mth.sin(t + i + 1))).add(Flat.around(side, up, b).scale(0.9));
			int hot = ARGB.color((int)(190 * lit), 0xFFE2A8), warm = ARGB.color((int)(130 * lit), 0xFF8A3A), gone = ARGB.color(0, 0xFF5A20);
			Flat.both(buffer, pose, nose, hot, nose, hot, pb, warm, pa, warm);
			Flat.both(buffer, pose, pa, warm, pb, warm, tb, gone, ta, gone);
		}
	}

	/** The stones thrown out as they land. */
	private static void burst(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, int seed, float t, boolean low) {
		for (int k = 0; k < (low ? 14 : 28); k++) {
			float a = Flat.hash(seed, k, 2) * Mth.TWO_PI;
			double out = 0.4 + 0.5 * Flat.hash(seed, k, 3), high = (0.6 + 0.7 * Flat.hash(seed, k, 4)) * t - 0.045 * t * t;
			if (high > -2.0) {
				Flat.cube(buffer, pose, at.add(Math.cos(a) * out * t, 0.5 + high, Math.sin(a) * out * t), 0.25F + 0.3F * Flat.hash(seed, k, 5), a + t * 0.25F, ROCK[k % ROCK.length]);
			}
		}
	}
}
