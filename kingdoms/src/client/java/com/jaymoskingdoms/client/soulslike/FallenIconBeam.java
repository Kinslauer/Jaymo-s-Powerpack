package com.jaymoskingdoms.client.soulslike;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.soulslike.FallenIcon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The Fallen Icon's Core Beam ({@link FallenIcon#beaming}), as the old mod's {@code MoonknightRenderer} drew it: three glowing
 * rings of moonlight one inside another, running from his heart to where it strikes, the light streaming along them. The end
 * where it strikes eases up after the beam as it climbs.
 */
final class FallenIconBeam {
	static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/core_beam.png");
	/** How far above his feet the beam leaves him (blocks), and its outer ring's radius there. */
	static final double HEART = 6.0, RADIUS = 0.75;
	/** How fast the drawn end catches up to where the beam has climbed (a share each frame). */
	static final float EASE = 0.1F;
	/** Sides round each ring, and how fast the light streams along it. */
	static final int SIDES = 8;
	static final float STREAM = 0.05F;
	static final int FULL_BRIGHT = 0xF000F0;
	/** Each ring's size against the outer ring's, and its colour. */
	static final float[] SIZES = {1.0F, 0.8F, 0.4F};
	static final int[] COLOURS = {0xFFFFFFFF, 0xC8C8C8FF, 0x80FFFFFF};

	private FallenIconBeam() {
	}

	static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(FallenIconBeam::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (LivingEntity entity : com.jaymoskingdoms.client.FrameEntities.living(level)) {
			if (!(entity instanceof FallenIcon icon) || !icon.beaming() || icon.isDeadOrDying() || icon.position().distanceToSqr(camera) > 128.0 * 128.0) {
				continue;
			}
			float target = Mth.lerp(partialTick, icon.beamHeightO, icon.beamHeight());
			if (target < icon.beamHeightDrawn) {
				icon.beamHeightDrawn = target;
			}
			icon.beamHeightDrawn += (target - icon.beamHeightDrawn) * EASE;
			Vec3 from = icon.getPosition(partialTick).add(0.0, HEART, 0.0).subtract(camera);
			Vec3 to = Vec3.atCenterOf(icon.beamAt()).add(0.0, icon.beamHeightDrawn - 0.5, 0.0).subtract(camera);
			float age = icon.tickCount + partialTick;
			PoseStack poseStack = context.poseStack();
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(TEXTURE), (pose, buffer) -> {
				for (int i = 0; i < SIZES.length; i++) {
					ring(buffer, pose, to, from, SIZES[i], COLOURS[i], age);
				}
			});
		}
	}

	/** One ring of the beam from `to` (where it strikes, the narrower end) to `from` (his heart). */
	private static void ring(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, Vec3 from, float size, int colour, float age) {
		Vec3 along = from.subtract(to);
		double length = along.length();
		if (length < 1.0E-4) {
			return;
		}
		Vec3 dir = along.scale(1.0 / length);
		Vec3 u = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : dir.cross(new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 v = dir.cross(u).normalize();
		double near = RADIUS * size * size, far = RADIUS * size;
		float vMin = age * STREAM, vMax = (float) (length / 32.0) + age * STREAM;
		for (int k = 0; k < SIDES; k++) {
			double a0 = k * Math.PI * 2.0 / SIDES, a1 = (k + 1) * Math.PI * 2.0 / SIDES;
			Vec3 n0 = u.scale(Math.sin(a0)).add(v.scale(Math.cos(a0))), n1 = u.scale(Math.sin(a1)).add(v.scale(Math.cos(a1)));
			float u0 = k / (float) SIDES, u1 = (k + 1) / (float) SIDES;
			vertex(buffer, pose, to.add(n0.scale(near)), n0, colour, u0, vMin);
			vertex(buffer, pose, from.add(n0.scale(far)), n0, colour, u0, vMax);
			vertex(buffer, pose, from.add(n1.scale(far)), n1, colour, u1, vMax);
			vertex(buffer, pose, to.add(n1.scale(near)), n1, colour, u1, vMin);
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 n, int colour, float u, float v) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(FULL_BRIGHT).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
