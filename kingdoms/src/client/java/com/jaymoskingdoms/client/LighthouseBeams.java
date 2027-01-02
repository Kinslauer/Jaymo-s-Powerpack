package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Lighthouses;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The beams of the lighthouses whose lamps are burning ({@link Lighthouses#LIT}): two long soft cones of warm light, one
 * opposite the other, sweeping round once in {@link #TURN} ticks by the world's own clock (so everyone sees the same one
 * pass), and a glare at the lamp that swells as a beam comes round to face you. Drawn from as far as {@link #SEEN} blocks,
 * whether the tower's ground is loaded here or not. Faint by day, full by night. Drawn additively with no texture, as the
 * sea's own light is ({@link SeaLight}); how it blends under a shader pack is the pack's to decide.
 */
final class LighthouseBeams {
	static final int TURN = 360;
	static final double SEEN = 640.0;
	/** A beam's length, and its half width at the lamp and at its end (blocks). */
	static final float LENGTH = 150.0F, FROM = 0.7F, TO = 9.0F;
	/** How bright a beam is at the lamp (additive), and its glare at the most. */
	static final float BRIGHT = 0.30F, GLARE = 0.75F;
	private static final float RED = 1.0F, GREEN = 0.86F, BLUE = 0.58F;
	private static final int SIDES = 10, STEPS = 5;

	private LighthouseBeams() {
	}

	static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(LighthouseBeams::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		List<Long> lit = level == null ? null : level.getAttached(Lighthouses.LIT);
		if (lit == null || lit.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = (level.getGameTime() % TURN + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / TURN;
		float show = Mth.lerp(Mth.clamp(level.getSkyDarken() / 11.0F, 0.0F, 1.0F), 0.12F, 1.0F);
		PoseStack poses = context.poseStack();
		for (long at : lit) {
			BlockPos lamp = BlockPos.of(at);
			Vec3 to = new Vec3(lamp.getX() + 0.5 - camera.x, lamp.getY() + 1.3 - camera.y, lamp.getZ() + 0.5 - camera.z);
			double far = to.length();
			if (far > SEEN) {
				continue;
			}
			float fade = show * (float)Mth.clamp((SEEN - far) / 120.0, 0.0, 1.0);
			float turn = time * Mth.TWO_PI + (at * 31L & 7L);
			poses.pushPose();
			poses.translate(to.x, to.y, to.z);
			for (int side = 0; side < 2; side++) {
				float angle = turn + side * Mth.PI;
				context.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.lightning(), (pose, buffer) -> cone(buffer, pose, angle, fade));
			}
			// how squarely a beam faces the eye, side on: full in the beam, gone a little way out of it
			double flat = Math.max(0.001, Math.sqrt(to.x * to.x + to.z * to.z));
			float facing = Math.abs((float)((-to.x * Mth.cos(turn) - to.z * Mth.sin(turn)) / flat));
			float glare = fade * (0.18F + 0.82F * (float)Math.pow(facing, 40.0));
			float size = Mth.clamp((float)far * 0.035F, 1.2F, 14.0F) * (0.5F + 0.5F * glare);
			poses.rotateDegrees(Axis.YP, (float)(Mth.atan2(-to.x, -to.z) * Mth.RAD_TO_DEG));
			poses.rotateDegrees(Axis.XP, (float)(Mth.atan2(to.y, flat) * Mth.RAD_TO_DEG));
			context.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.lightning(), (pose, buffer) -> glare(buffer, pose, size, glare));
			poses.popPose();
		}
	}

	/**
	 * The light's own colour, with how much of it there is in the alpha: it's added on by its alpha, so this looks the same as darker
	 * colours would, and Complementary takes a dark colour drawn this way for a lightning bolt and paints it solid blue-white.
	 */
	private static int light(float much) {
		return ARGB.colorFromFloat(Math.min(much, 1.0F), RED, GREEN, BLUE);
	}

	/** One beam out along {@code angle}: an open cone, its light thinning out to nothing at the end. Seen from inside and out. */
	private static void cone(VertexConsumer buffer, PoseStack.Pose pose, float angle, float fade) {
		float x = Mth.cos(angle), z = Mth.sin(angle);
		for (int s = 0; s < STEPS; s++) {
			// (the steps lengthen: the light falls off fastest near the lamp)
			float a = (float)(s * s) / (STEPS * STEPS), b = (float)((s + 1) * (s + 1)) / (STEPS * STEPS);
			float ra = Mth.lerp(a, FROM, TO), rb = Mth.lerp(b, FROM, TO);
			int near = light(BRIGHT * fade * (1.0F - a) * (1.0F - a)), end = light(BRIGHT * fade * (1.0F - b) * (1.0F - b));
			for (int i = 0; i < SIDES; i++) {
				float from = Mth.TWO_PI * i / SIDES, to = Mth.TWO_PI * (i + 1) / SIDES;
				point(buffer, pose, x, z, a * LENGTH, ra, from, near);
				point(buffer, pose, x, z, a * LENGTH, ra, to, near);
				point(buffer, pose, x, z, b * LENGTH, rb, to, end);
				point(buffer, pose, x, z, b * LENGTH, rb, from, end);
				point(buffer, pose, x, z, b * LENGTH, rb, from, end);
				point(buffer, pose, x, z, b * LENGTH, rb, to, end);
				point(buffer, pose, x, z, a * LENGTH, ra, to, near);
				point(buffer, pose, x, z, a * LENGTH, ra, from, near);
			}
		}
	}

	private static void point(VertexConsumer buffer, PoseStack.Pose pose, float x, float z, float along, float r, float round, int colour) {
		float across = Mth.cos(round) * r, up = Mth.sin(round) * r;
		buffer.addVertex(pose, x * along - z * across, up, z * along + x * across).setColor(colour);
	}

	/** A soft round light turned to the eye: bright in the middle, nothing at its rim. */
	private static void glare(VertexConsumer buffer, PoseStack.Pose pose, float size, float much) {
		int mid = light(GLARE * much), rim = light(0.0F);
		for (int i = 0; i < 16; i += 2) {
			float a = Mth.TWO_PI * i / 16, b = Mth.TWO_PI * (i + 1) / 16, c = Mth.TWO_PI * (i + 2) / 16;
			for (int face = 0; face < 2; face++) {
				float from = face == 0 ? a : c, to = face == 0 ? c : a;
				buffer.addVertex(pose, 0.0F, 0.0F, 0.0F).setColor(mid);
				buffer.addVertex(pose, Mth.cos(from) * size, Mth.sin(from) * size, 0.0F).setColor(rim);
				buffer.addVertex(pose, Mth.cos(b) * size, Mth.sin(b) * size, 0.0F).setColor(rim);
				buffer.addVertex(pose, Mth.cos(to) * size, Mth.sin(to) * size, 0.0F).setColor(rim);
			}
		}
	}
}
