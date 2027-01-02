package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.FirstPersonTrim;
import com.jaymospowers.client.power.web.WebStrainLook;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Fabric 26.3 port of Symbiotes Unleashed: Extra Visuals (by Airo) and {@code TransformationEdgeTendrils}
 * (by Sev Champion), with author permission:
 * <ul>
 * <li><b>BodyCrawlMesh</b>: animated strands crawling across the torso, arms, legs, head and first-person arm while
 *     bonded and during transformation;</li>
 * <li><b>MicroTentacleMesh</b>: fine animated micro-tendrils sprouting along the arms in third and first person;</li>
 * <li><b>GroundEntanglementMesh</b>: symbiote tendrils erupting from the ground to bind a snared creature's legs;</li>
 * <li><b>GuardianGrowthBridge</b> &amp; <b>TransformationEdgeTendrils</b>: progressive coverage and jagged frontier
 *     tendrils driven directly by {@code WebSuitGrowth}.</li>
 * </ul>
 */
public final class SymbioteExtraVisuals {
	private static final Identifier BASE_MICRO_TEXTURE = JaymosPowers.id("textures/entity/symbiote_models/micro_tendril_base.png");
	private static final double PX = 1.0D / 16.0D;

	/** Part bounds in each ModelPart's pixel space: {x0, y0, z0, x1, y1, z1} for body, rArm, lArm, head, rLeg, lLeg. */
	private static final float[][] PART_BOXES = {
		{-4.0F, 0.0F, -2.0F, 4.0F, 12.0F, 2.0F},
		{-3.0F, -2.0F, -2.0F, 1.0F, 10.0F, 2.0F},
		{-1.0F, -2.0F, -2.0F, 3.0F, 10.0F, 2.0F},
		{-4.0F, -8.0F, -4.0F, 4.0F, 0.0F, 4.0F},
		{-2.0F, 0.0F, -2.0F, 2.0F, 12.0F, 2.0F},
		{-2.0F, 0.0F, -2.0F, 2.0F, 12.0F, 2.0F}
	};

	private static final int CRAWL_STRANDS = 5;
	private static final int CRAWL_POINTS = 10;
	private static final int MICRO_PER_ARM = 6;
	private static final int MICRO_POINTS = 7;
	private static final int EDGE_TENDRILS = 8;
	private static final int ENTANGLE_STRANDS = 7;
	private static final int ENTANGLE_POINTS = 11;

	private SymbioteExtraVisuals() {
	}

	/** A part's box; {@code trimmed} in your own view, where the body and arms start at {@link FirstPersonTrim}'s cut. */
	private static float[] box(int part, boolean trimmed) {
		float[] box = PART_BOXES[part];
		return trimmed && part <= 2
			? new float[] {box[0], part == 0 ? FirstPersonTrim.BODY_CUT : FirstPersonTrim.ARM_CUT, box[2], box[3], box[4], box[5]} : box;
	}

	/** Picks the micro-tendril texture matching the active model spec / strain. */
	public static Identifier microTexture(SymbioteModelSpec spec, WebSymbioteStrain strain) {
		if (spec != null) {
			return spec.microTendrilTexture;
		}
		return switch (strain) {
			case WHITE -> SymbioteModelSpec.RAVOK.microTendrilTexture;
			case RED -> SymbioteModelSpec.PREDATOR.microTendrilTexture;
			default -> BASE_MICRO_TEXTURE;
		};
	}

	/** Smooth transformation bridge weight (ported from {@code GuardianGrowthBridge} / {@code TransformationProgress}). */
	public static float growthBridge(float progress) {
		float c = Mth.clamp(progress, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	/**
	 * BodyCrawlMesh: draws living tendrils crawling across the host's torso, limbs, and (outside own first person)
	 * head. {@code progress} is {@code 1.0} for steady idle armor or {@code 0..1} during transformation growth.
	 */
	public static void submitBodyCrawl(PoseStack poseStack, SubmitNodeCollector collector, int light,
		AvatarRenderState state, PlayerModel parent, float progress, boolean hulkScale, boolean ownFirstPerson,
		boolean trimmed, Identifier texture) {
		float bridged = growthBridge(progress);
		if (bridged <= 0.02F) {
			return;
		}
		ModelPart[] parts = {parent.body, parent.rightArm, parent.leftArm, parent.head, parent.rightLeg, parent.leftLeg};
		float time = state.ageInTicks;
		float expand = hulkScale ? 1.28F : 1.04F;
		double baseRadius = (hulkScale ? 0.58D : 0.34D) * PX * (0.65D + 0.55D * bridged);

		for (int i = 0; i < parts.length; i++) {
			if (ownFirstPerson && i == 3) {
				continue;
			}
			if (!parts[i].visible) {
				continue;
			}
			float[] box = box(i, trimmed);
			int partIdx = i;
			poseStack.pushPose();
			parent.root().translateAndRotate(poseStack);
			parts[i].translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture), (pose, buffer) -> {
				int strands = partIdx == 0 ? CRAWL_STRANDS + 2 : CRAWL_STRANDS;
				for (int s = 0; s < strands; s++) {
					drawCrawlStrand(buffer, pose, box, partIdx, s, strands, bridged, expand, baseRadius, time, light);
				}
			});
			poseStack.popPose();
		}
	}

	/**
	 * TransformationEdgeTendrils: jagged tendril tips reaching out along the moving frontier of a suit growing over
	 * or pulling back off the body.
	 */
	public static void submitEdgeTendrils(PoseStack poseStack, SubmitNodeCollector collector, int light,
		AvatarRenderState state, PlayerModel parent, float progress, boolean ownFirstPerson, boolean trimmed, Identifier texture) {
		if (progress <= 0.02F || progress >= 0.98F) {
			return;
		}
		ModelPart[] parts = {parent.body, parent.rightArm, parent.leftArm, parent.head, parent.rightLeg, parent.leftLeg};
		float time = state.ageInTicks;
		float frontier = growthBridge(progress);
		for (int i = 0; i < parts.length; i++) {
			if (ownFirstPerson && i == 3) {
				continue;
			}
			float[] box = box(i, trimmed);
			int partIdx = i;
			poseStack.pushPose();
			parent.root().translateAndRotate(poseStack);
			parts[i].translateAndRotate(poseStack);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture), (pose, buffer) -> {
				float cx = (box[0] + box[3]) * 0.5F;
				float cz = (box[2] + box[5]) * 0.5F;
				float rx = (box[3] - box[0]) * 0.5F + 0.35F;
				float rz = (box[5] - box[2]) * 0.5F + 0.35F;
				float yBase = Mth.lerp(frontier, box[1], box[4]);
				float yDir = Math.signum(box[4] - box[1]);
				for (int k = 0; k < EDGE_TENDRILS; k++) {
					float angle = k * Mth.TWO_PI / EDGE_TENDRILS + partIdx * 0.55F + Mth.sin(time * 0.25F + k) * 0.18F;
					float reach = (1.6F + 1.4F * Mth.sin(time * 0.45F + k * 1.9F + partIdx)) * (1.0F - Math.abs(frontier - 0.5F) * 1.4F);
					if (reach < 0.3F) {
						continue;
					}
					Vec3[] pts = new Vec3[5];
					for (int n = 0; n < pts.length; n++) {
						float f = n / (float)(pts.length - 1);
						float a = angle + Mth.sin(time * 0.5F + k + f * 3.2F) * 0.22F * f;
						float lift = 1.0F + 0.12F * Mth.sin(f * Mth.PI);
						double x = (cx + Mth.cos(a) * rx * lift) * PX;
						double y = (yBase + yDir * reach * f) * PX;
						double z = (cz + Mth.sin(a) * rz * lift) * PX;
						pts[n] = new Vec3(x, y, z);
					}
					BlockyTendrils.chain(buffer, pose, pts, 0.48D * PX, 0.10D * PX, light, -time * 0.12F);
				}
			});
			poseStack.popPose();
		}
	}

	/**
	 * MicroTentacleMesh (third person): fine living micro-tendrils emerging along both arms and writhing dynamically.
	 */
	public static void submitMicroTendrils(PoseStack poseStack, SubmitNodeCollector collector, int light,
		AvatarRenderState state, PlayerModel parent, float intensity, boolean trimmed, Identifier texture) {
		float weight = growthBridge(intensity);
		if (weight <= 0.05F) {
			return;
		}
		float time = state.ageInTicks;
		submitArmMicro(poseStack, collector, light, parent, parent.rightArm, box(1, trimmed), 1.0F, weight, time, texture);
		submitArmMicro(poseStack, collector, light, parent, parent.leftArm, box(2, trimmed), -1.0F, weight, time, texture);
	}

	private static void submitArmMicro(PoseStack poseStack, SubmitNodeCollector collector, int light,
		PlayerModel parent, ModelPart arm, float[] box, float sideSign, float weight, float time, Identifier texture) {
		if (!arm.visible) {
			return;
		}
		poseStack.pushPose();
		parent.root().translateAndRotate(poseStack);
		arm.translateAndRotate(poseStack);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture), (pose, buffer) ->
			emitArmMicroTendrils(buffer, pose, box, sideSign, weight, time, light, 1.0F));
		poseStack.popPose();
	}

	/**
	 * First-person BodyCrawl + MicroTentacle overlay on the local player's visible arm.
	 */
	public static void submitFirstPersonArm(PoseStack poseStack, SubmitNodeCollector collector, int light,
		boolean rightArm, float progress, float ageInTicks, Identifier texture) {
		float weight = growthBridge(progress);
		if (weight <= 0.05F) {
			return;
		}
		float[] box = rightArm ? PART_BOXES[1] : PART_BOXES[2];
		float sideSign = rightArm ? 1.0F : -1.0F;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture), (pose, buffer) -> {
			for (int s = 0; s < 4; s++) {
				drawCrawlStrand(buffer, pose, box, rightArm ? 1 : 2, s, 4, weight, 1.04F, 0.28D * PX, ageInTicks, light);
			}
			emitArmMicroTendrils(buffer, pose, box, sideSign, weight, ageInTicks, light, 0.72F);
		});
	}

	/**
	 * GroundEntanglementMesh: tendrils erupting from the floor around the feet and coiling up the lower legs when a
	 * host or target is anchored, snared, or bracing into the ground.
	 */
	public static void submitGroundEntanglement(PoseStack poseStack, SubmitNodeCollector collector, int light,
		AvatarRenderState state, float strength, Identifier texture) {
		float w = growthBridge(strength);
		if (w <= 0.04F) {
			return;
		}
		float time = state.ageInTicks;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(texture), (pose, buffer) -> {
			double floorY = 24.0D * PX;
			for (int k = 0; k < ENTANGLE_STRANDS; k++) {
				float baseAngle = k * Mth.TWO_PI / ENTANGLE_STRANDS + 0.35F;
				double startR = (8.5D + 2.5D * Mth.sin(k * 2.1F)) * PX;
				double legTargetX = (k % 2 == 0 ? -2.1D : 2.1D) * PX;
				double climbHeight = (10.5D + 3.0D * Mth.sin(k * 1.7F + 0.4F)) * PX * w;
				Vec3[] pts = new Vec3[ENTANGLE_POINTS];
				for (int n = 0; n < ENTANGLE_POINTS; n++) {
					float f = n / (float)(ENTANGLE_POINTS - 1);
					float coil = baseAngle + f * Mth.TWO_PI * 0.95F + Mth.sin(time * 0.22F + k + f * 3.5F) * 0.18F;
					double r = Mth.lerp(f * f, startR, 2.35D * PX);
					double cx = Mth.lerp(f, 0.0D, legTargetX);
					double y = floorY - climbHeight * Math.pow(f, 0.85D) + Mth.sin(time * 0.3F + k + f * 5.0F) * 0.25D * PX;
					double x = cx + Mth.cos(coil) * r;
					double z = Mth.sin(coil) * r;
					pts[n] = new Vec3(x, y, z);
				}
				BlockyTendrils.chain(buffer, pose, pts, 0.65D * PX * w, 0.22D * PX * w, light, -time * 0.08F);
			}
		});
	}

	private static void drawCrawlStrand(VertexConsumer buffer, PoseStack.Pose pose, float[] box, int partIdx,
		int strandIdx, int totalStrands, float progress, float expand, double baseRadius, float time, int light) {
		float cx = (box[0] + box[3]) * 0.5F;
		float cz = (box[2] + box[5]) * 0.5F;
		float rx = (box[3] - box[0]) * 0.5F * expand + 0.32F;
		float rz = (box[5] - box[2]) * 0.5F * expand + 0.32F;
		float phase = strandIdx * Mth.TWO_PI / totalStrands + partIdx * 0.85F;
		float dir = (strandIdx % 2 == 0) ? 1.0F : -1.0F;
		float speed = 0.06F + (strandIdx % 3) * 0.025F;
		float scroll = (time * speed + strandIdx * 0.27F) % 1.0F;

		Vec3[] pts = new Vec3[CRAWL_POINTS];
		for (int n = 0; n < CRAWL_POINTS; n++) {
			float f = (n / (float)(CRAWL_POINTS - 1)) * progress;
			float angle = phase + dir * Mth.TWO_PI * (0.75F * f + 0.25F * scroll)
				+ Mth.sin(time * 0.28F + strandIdx * 1.4F + f * 5.0F) * 0.28F;
			float breathe = 1.0F + Mth.sin(time * 0.38F + f * 7.0F + strandIdx) * 0.08F;
			float y = Mth.lerp(f, box[1], box[4]);
			pts[n] = new Vec3((cx + Mth.cos(angle) * rx * breathe) * PX, y * PX, (cz + Mth.sin(angle) * rz * breathe) * PX);
		}
		BlockyTendrils.chain(buffer, pose, pts, baseRadius, baseRadius * 0.35D, light, -time * 0.06F);
	}

	private static void emitArmMicroTendrils(VertexConsumer buffer, PoseStack.Pose pose, float[] box, float sideSign,
		float weight, float time, int light, float scale) {
		float cx = (box[0] + box[3]) * 0.5F;
		float cz = (box[2] + box[5]) * 0.5F;
		float rx = (box[3] - box[0]) * 0.5F + 0.2F;
		float rz = (box[5] - box[2]) * 0.5F + 0.2F;

		for (int k = 0; k < MICRO_PER_ARM; k++) {
			float fracY = 0.15F + (k / (float)MICRO_PER_ARM) * 0.72F;
			float y0 = Mth.lerp(fracY, box[1], box[4]);
			float baseAngle = (sideSign > 0.0F ? 0.0F : Mth.PI) + (k - MICRO_PER_ARM * 0.5F) * 0.55F;
			double len = (2.1D + 1.1D * Mth.sin(k * 1.7F + 0.5F)) * PX * weight * scale;
			Vec3[] pts = new Vec3[MICRO_POINTS];
			for (int n = 0; n < MICRO_POINTS; n++) {
				float f = n / (float)(MICRO_POINTS - 1);
				float swayA = Mth.sin(time * 0.32F + k * 1.3F + f * 3.8F) * 0.45F * f;
				float swayY = Mth.cos(time * 0.26F + k * 2.1F + f * 3.1F) * 0.9F * f * scale;
				float a = baseAngle + swayA;
				double out = f * len;
				double x = (cx + Mth.cos(baseAngle) * rx) * PX + Mth.cos(a) * out;
				double y = (y0 + swayY) * PX + f * 0.7D * PX * scale;
				double z = (cz + Mth.sin(baseAngle) * rz) * PX + Mth.sin(a) * out;
				pts[n] = new Vec3(x, y, z);
			}
			BlockyTendrils.chain(buffer, pose, pts, 0.26D * PX * scale, 0.06D * PX * scale, light, -time * 0.1F);
		}
	}

	/** Helper so callers can pass a strain directly when no AvatarRenderState is available. */
	public static Identifier textureFor(AvatarRenderState state, SymbioteModelSpec spec) {
		return microTexture(spec, WebStrainLook.of(state));
	}
}
