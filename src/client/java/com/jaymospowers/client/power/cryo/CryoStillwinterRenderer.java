package com.jaymospowers.client.power.cryo;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.fx.Flat;
import com.jaymospowers.power.cryo.CryoStillwinter;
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
 * Stillwinter, seen by everyone near ({@link CryoStillwinter}): a thin dome of cut ice, each pane its own shade, great icicles hanging
 * from the inside of it, snowflakes stopped in the air round whoever looks, and the Long Cut's sheet of cold running out. When it breaks
 * the panes fly outward and go, and the icicles drop. All worked out here from the one synced record.
 *
 * <p>Cost a frame, at the most: about 2,300 quads, and a third of that in low-end mode. The flakes are laid on a lattice that follows the
 * camera, so there are never more than {@link #FLAKES} however big the dome.
 */
final class CryoStillwinterRenderer {
	private static final double VIEW_DISTANCE = 220.0;
	private static final int FLAKES = 420, FLAKES_LOW = 130, ICICLES = 11;
	/** The flakes' lattice (blocks a side), and how near the camera they fade out. */
	private static final double LATTICE = 36.0;
	private static final float CUT_TICKS = 14.0F;

	private CryoStillwinterRenderer() {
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
			CryoStillwinter.Still still = player.getAttached(CryoStillwinter.STILL);
			if (still == null) {
				continue;
			}
			float t = level.getGameTime() - still.start() + partial;
			if (t < 0.0F || t > CryoStillwinter.END || still.at().distanceToSqr(camera) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean low = LowEndMode.on();
			float grown = Math.min(1.0F, t / CryoStillwinter.SPREAD), broken = Math.max(0.0F, t - CryoStillwinter.SHATTER);
			dome(context, still, camera, grown, broken, low);
			icicles(context, still, camera, t, broken);
			if (broken <= 0.0F) {
				flakes(context, still, camera, CryoStillwinter.RADIUS * grown, low);
			}
			if (still.cut() >= 0 && t - still.cut() < CUT_TICKS) {
				cut(context, still, player.getPosition(partial), camera, t - still.cut(), low);
			}
		}
	}

	private static Vec3 on(double r, float up, float round) {
		return new Vec3(Mth.cos(up) * Mth.cos(round) * r, Mth.sin(up) * r, Mth.cos(up) * Mth.sin(round) * r);
	}

	private static void dome(LevelRenderContext context, CryoStillwinter.Still still, Vec3 camera, float grown, float broken, boolean low) {
		int rings = low ? 6 : 10, sides = low ? 18 : 32;
		float whole = CryoStillwinter.END - CryoStillwinter.SHATTER, fade = 1.0F - broken / whole;
		double r = CryoStillwinter.RADIUS * grown;
		Vec3 at = still.at().subtract(camera);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < rings; i++) {
				float a = Mth.HALF_PI * i / rings, b = Mth.HALF_PI * (i + 1) / rings;
				for (int j = 0; j < sides; j++) {
					float u = Mth.TWO_PI * j / sides, v = Mth.TWO_PI * (j + 1) / sides;
					float lit = Flat.hash(still.seed(), i * sides + j, 0);
					int color = ARGB.color((int)((14 + 34 * lit * lit) * fade), lit > 0.5F ? CryoStillwinter.ICE : CryoStillwinter.DEEP);
					// broken, each pane goes its own way out and down
					Vec3 off = broken <= 0.0F ? Vec3.ZERO : on(1.0, (a + b) * 0.5F, (u + v) * 0.5F).scale(broken * (0.2 + 0.5 * lit)).add(0.0, -0.02 * broken * broken, 0.0);
					Vec3 c = at.add(off);
					Flat.both(buffer, pose, c.add(on(r, a, u)), color, c.add(on(r, b, u)), color, c.add(on(r, b, v)), color, c.add(on(r, a, v)), color);
				}
			}
			// where it meets the ground
			if (broken <= 0.0F) {
				Vec3 x = new Vec3(1.0, 0.0, 0.0), z = new Vec3(0.0, 0.0, 1.0);
				Flat.band(buffer, pose, at.add(0.0, 0.15, 0.0), x, z, r - 1.2, r, sides * 2, ARGB.color(0, CryoStillwinter.ICE), ARGB.color(150, CryoStillwinter.ICE));
			}
		});
	}

	private static void icicles(LevelRenderContext context, CryoStillwinter.Still still, Vec3 camera, float t, float broken) {
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			for (int k = 0; k < ICICLES; k++) {
				float grown = Mth.clamp((t - CryoStillwinter.SPREAD * 0.6F - k * 2.0F) / 16.0F, 0.0F, 1.0F);
				if (grown <= 0.0F) {
					continue;
				}
				double out = k == 0 ? 0.0 : 8.0 + 24.0 * Flat.hash(still.seed(), k, 1), turn = Flat.hash(still.seed(), k, 2) * Math.PI * 2.0;
				double top = Math.sqrt(CryoStillwinter.RADIUS * CryoStillwinter.RADIUS - out * out) - 0.5;
				double length = (10.0 + 12.0 * Flat.hash(still.seed(), k, 3)) * grown, width = 0.9 + 0.9 * Flat.hash(still.seed(), k, 4);
				double fallen = 0.5 * 0.11 * broken * broken;
				if (top - length - fallen < -4.0) {
					continue;
				}
				Vec3 root = still.at().add(Math.cos(turn) * out, top - fallen, Math.sin(turn) * out).subtract(camera);
				Vec3 tip = root.add(0.0, -length, 0.0);
				for (int side = 0; side < 5; side++) {
					float a = side * Mth.TWO_PI / 5.0F, b = (side + 1) * Mth.TWO_PI / 5.0F;
					int color = Flat.shade(0xC9ECFF, 0.62F + 0.09F * side), point = Flat.shade(0xF2FBFF, 0.8F + 0.05F * side);
					Vec3 p = root.add(Mth.cos(a) * width, 0.0, Mth.sin(a) * width), q = root.add(Mth.cos(b) * width, 0.0, Mth.sin(b) * width);
					Flat.both(buffer, pose, p, color, q, color, tip, point, tip, point);
				}
			}
		});
	}

	/** Flakes hanging where they were as time stopped: a lattice of them that repeats, so those near the camera are always there and never move. */
	private static void flakes(LevelRenderContext context, CryoStillwinter.Still still, Vec3 camera, double r, boolean low) {
		if (still.at().distanceTo(camera) > CryoStillwinter.RADIUS + LATTICE) {
			return;
		}
		int count = low ? FLAKES_LOW : FLAKES;
		var turned = context.levelState().cameraRenderState.orientation;
		org.joml.Vector3f right = new org.joml.Vector3f(1, 0, 0).rotate(turned), up = new org.joml.Vector3f(0, 1, 0).rotate(turned);
		Vec3 x = new Vec3(right.x, right.y, right.z), y = new Vec3(up.x, up.y, up.z), at = still.at().subtract(camera);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int k = 0; k < count; k++) {
				Vec3 p = new Vec3(near(Flat.hash(still.seed(), k, 5), camera.x), near(Flat.hash(still.seed(), k, 6), camera.y), near(Flat.hash(still.seed(), k, 7), camera.z));
				double d = p.length();
				if (d > LATTICE * 0.5 || d < 0.6 || p.distanceToSqr(at) > r * r) {
					continue;
				}
				double size = 0.03 + 0.05 * Flat.hash(still.seed(), k, 8);
				int color = ARGB.color((int)(220 * (1.0 - d / (LATTICE * 0.5))), 0xFFFFFF);
				// a six-armed flake is three thin strokes
				for (int arm = 0; arm < 3; arm++) {
					Vec3 along = Flat.around(x, y, k + arm * Mth.PI / 3.0F).scale(size), across = Flat.around(x, y, k + arm * Mth.PI / 3.0F + Mth.HALF_PI).scale(size * 0.16);
					stroke(buffer, pose, p, along, across, color);
				}
			}
		});
	}

	private static void stroke(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 along, Vec3 across, int color) {
		Flat.both(buffer, pose, p.subtract(along).subtract(across), color, p.add(along).subtract(across), color, p.add(along).add(across), color, p.subtract(along).add(across), color);
	}

	/** One of the lattice's places nearest {@code eye}, from it. */
	private static double near(float share, double eye) {
		double off = share * LATTICE - eye;
		return off - LATTICE * Math.floor(off / LATTICE + 0.5);
	}

	/** The Long Cut, {@code age} ticks on: a flat fan of cold running out, bright at its edge. */
	private static void cut(LevelRenderContext context, CryoStillwinter.Still still, Vec3 feet, Vec3 camera, float age, boolean low) {
		float out = 1.0F - (float)Math.pow(1.0F - Math.min(1.0F, age / 7.0F), 2.0), fade = 1.0F - age / CUT_TICKS;
		double edge = CryoStillwinter.CUT_REACH * out, tail = Math.max(0.5, edge - 14.0);
		int sides = low ? 12 : 26;
		Vec3 at = feet.add(0.0, 1.2, 0.0).subtract(camera);
		int bright = ARGB.color((int)(230 * fade), 0xF2FBFF), gone = ARGB.color(0, CryoStillwinter.DEEP);
		context.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (pose, buffer) -> {
			for (int i = 0; i < sides; i++) {
				double a = still.way() - CryoStillwinter.CUT_HALF + 2.0 * CryoStillwinter.CUT_HALF * i / sides, b = a + 2.0 * CryoStillwinter.CUT_HALF / sides;
				Vec3 da = new Vec3(Math.cos(a), 0.05, Math.sin(a)), db = new Vec3(Math.cos(b), 0.05, Math.sin(b));
				Flat.both(buffer, pose, at.add(da.scale(tail)), gone, at.add(da.scale(edge)), bright, at.add(db.scale(edge)), bright, at.add(db.scale(tail)), gone);
				Flat.both(buffer, pose, at.add(da.scale(edge)).add(0.0, -0.12, 0.0), bright, at.add(da.scale(edge)).add(0.0, 0.12, 0.0), bright,
					at.add(db.scale(edge)).add(0.0, 0.12, 0.0), bright, at.add(db.scale(edge)).add(0.0, -0.12, 0.0), bright);
			}
		});
	}
}
