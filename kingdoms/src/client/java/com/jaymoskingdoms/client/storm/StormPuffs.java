package com.jaymoskingdoms.client.storm;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionfc;

/**
 * Soft cloud puffs, shared by the Thunderstorm's cloud ({@link StormCloudRenderer}) and the Storm Elemental
 * ({@link StormElementalRenderer}): quads facing the camera, each one of four puff shapes from {@code storm_cloud.png},
 * storm grey by day and a darker blue grey at night, lighter at the top of each puff and darker at the bottom. A glow
 * lights a puff towards a pale blue white (lightning near it), a tint colours it (red when the elemental is hurt). Drawn
 * see-through and at full brightness, so the cloud reads as a dark cloud by day and by night.
 * <p>
 * Ported from Stormcaller's PuffQuads (MIT, Drehverschluss), its plain path only: the shader-pack path (a solid seam
 * texture and a shadow pass) is left out.
 */
public final class StormPuffs {
	static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("jaymoskingdoms", "textures/entity/storm_cloud.png");
	static final RenderType TYPE = RenderTypes.entityTranslucent(TEXTURE);
	/** The texture holds this many puff shapes side by side. */
	static final int VARIANTS = 4;
	static final int FULL_BRIGHT = 0xF000F0;
	/** Storm grey by day, a darker blue grey by night: a little lighter than the night sky, so it reads as a cloud. */
	private static final float[] DAY = {0.22F, 0.24F, 0.29F}, NIGHT = {0.12F, 0.13F, 0.18F}, GLOW = {0.78F, 0.80F, 0.95F};
	/** How far lightning near it lights a puff (0..1), and each puff's lighter top and darker bottom. */
	private static final float GLOW_STRENGTH = 0.5F, TOP_SHADE = 0.09F, BOTTOM_SHADE = -0.07F;

	/** One puff as drawn: where (from the entity, world axes), its half size, its two colours (ARGB), its shape. */
	record Quad(Vec3 at, float size, int top, int bottom, int variant) {
	}

	private StormPuffs() {
	}

	/** The puffs' colour for the time of day (RGB 0..1). */
	static float[] baseColor(Level level) {
		float f = nightFactor(level);
		return new float[] {Mth.lerp(f, DAY[0], NIGHT[0]), Mth.lerp(f, DAY[1], NIGHT[1]), Mth.lerp(f, DAY[2], NIGHT[2])};
	}

	/** 0 by day, 1 at night (how dark the sky is); 0.5 where there is no sky. */
	static float nightFactor(Level level) {
		if (!(level instanceof ClientLevel client) || !client.dimensionType().hasSkyLight()) {
			return 0.5F;
		}
		return Mth.clamp(client.getSkyDarken() / 9.0F, 0.0F, 1.0F);
	}

	/** A puff's two colours: {@code shade} lightens or darkens it, {@code glow} lights it, {@code tint} is mixed in by {@code tintAmount}. */
	static Quad quad(Vec3 at, float size, float[] color, float shade, float glow, float alpha, int variant, float[] tint, float tintAmount) {
		return new Quad(at, size, argb(color, shade + TOP_SHADE, glow, alpha, tint, tintAmount),
			argb(color, shade + BOTTOM_SHADE, glow, alpha, tint, tintAmount), variant);
	}

	private static int argb(float[] color, float shade, float glow, float alpha, float[] tint, float tintAmount) {
		int out = Mth.clamp((int)(alpha * 255.0F), 0, 255) << 24;
		for (int i = 0; i < 3; i++) {
			float v = Mth.clamp(color[i] + shade, 0.0F, 1.0F);
			if (tint != null && tintAmount > 0.0F) {
				v = Mth.lerp(tintAmount, v, tint[i]);
			}
			v = Mth.lerp(Mth.clamp(glow, 0.0F, 1.0F) * GLOW_STRENGTH, v, GLOW[i]);
			out |= Mth.clamp((int)(v * 255.0F), 0, 255) << (16 - 8 * i);
		}
		return out;
	}

	/** Draws {@code quads} (already sorted far to near) round the entity, each turned to the camera. */
	static void draw(PoseStack.Pose pose, VertexConsumer consumer, Quad[] quads, Quaternionfc facing) {
		for (Quad q : quads) {
			if ((q.top() >>> 24) == 0 && (q.bottom() >>> 24) == 0) {
				continue;
			}
			PoseStack.Pose p = pose.copy();
			p.translate((float)q.at().x, (float)q.at().y, (float)q.at().z);
			p.rotate(facing);
			float s = q.size(), u0 = q.variant() / (float)VARIANTS, u1 = (q.variant() + 1) / (float)VARIANTS;
			vertex(consumer, p, -s, -s, q.bottom(), u0, 1.0F);
			vertex(consumer, p, s, -s, q.bottom(), u1, 1.0F);
			vertex(consumer, p, s, s, q.top(), u1, 0.0F);
			vertex(consumer, p, -s, s, q.top(), u0, 0.0F);
		}
	}

	private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, int color, float u, float v) {
		consumer.addVertex(pose, x, y, 0.0F).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** Sorts {@code quads} far to near from {@code camera} (both from the entity), so the see-through puffs blend right. */
	static void sortFarToNear(java.util.List<Quad> quads, Vec3 camera) {
		quads.sort((a, b) -> Double.compare(b.at().distanceToSqr(camera), a.at().distanceToSqr(camera)));
	}

	static float smooth(float x) {
		float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
