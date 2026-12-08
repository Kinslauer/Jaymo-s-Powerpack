package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebSymbioteLab;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Renders the ported Blockbench symbiote lab containment props ({@code incubator}, {@code glass_containment_center},
 * {@code glass_transfer_tunnel}) and any symbiote sample currently housed inside.
 */
public final class SymbioteLabRenderer implements BlockEntityRenderer<WebSymbioteLab.LabBlockEntity, SymbioteLabRenderer.State> {
	private static final Identifier MODEL_INCUBATOR = id("symbiote_models/props/incubator.bbmodel");
	private static final Identifier MODEL_TANK = id("symbiote_models/props/glass_containment_center.bbmodel");
	private static final Identifier MODEL_CABLE = id("symbiote_models/props/glass_transfer_tunnel.bbmodel");

	private static final Identifier TEX_INCUBATOR = id("textures/entity/symbiote_models/props/incubator.png");
	private static final Identifier TEX_TANK = id("textures/entity/symbiote_models/props/glass_containment_center.png");
	private static final Identifier TEX_CABLE = id("textures/entity/symbiote_models/props/glass_transfer_tunnel.png");
	private static final Identifier TEX_SAMPLE = id("textures/entity/web_symbiote_goo.png");

	public SymbioteLabRenderer(BlockEntityRendererProvider.Context context) {
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(JaymosPowers.MOD_ID, path);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(WebSymbioteLab.LabBlockEntity be, State state, float partial, Vec3 camera,
		ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
		BlockEntityRenderer.super.extractRenderState(be, state, partial, camera, breakProgress);
		BlockState bs = be.getBlockState();
		if (bs.getBlock() instanceof WebSymbioteLab.LabBlock lab) {
			state.kind = lab.kind();
			Direction dir = bs.getValue(WebSymbioteLab.LabBlock.FACING);
			state.yaw = switch (dir) {
				case SOUTH -> 180.0F;
				case WEST -> 90.0F;
				case EAST -> 270.0F;
				default -> 0.0F;
			};
		}
		state.storedStrain = be.storedStrain();
		state.time = (Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0L) + partial;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		Identifier modelId;
		Identifier texId;
		float yLift = 0.0F;
		float scale = 1.0F;
		switch (state.kind) {
			case TANK -> {
				modelId = MODEL_TANK;
				texId = TEX_TANK;
				yLift = 1.0F;
			}
			case CABLE -> {
				modelId = MODEL_CABLE;
				texId = TEX_CABLE;
			}
			default -> {
				modelId = MODEL_INCUBATOR;
				texId = TEX_INCUBATOR;
			}
		}
		SymbioteBbModel model = SymbioteBbModel.load(modelId);
		if (model == null) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(0.5D, 0.0D, 0.5D);
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.translate(-0.5D, yLift, -0.5D);
		model.submitWorldSpace(poseStack, collector, RenderTypes.entityTranslucent(texId), state.lightCoords, null, 0.0D, scale);
		poseStack.popPose();

		if (state.storedStrain >= 0) {
			float pulse = 1.0F + 0.09F * Mth.sin(state.time * 0.14F);
			float r = (state.kind == WebSymbioteLab.Kind.TANK ? 0.28F : 0.17F) * pulse;
			float cy = (state.kind == WebSymbioteLab.Kind.TANK ? 1.25F : 0.52F) + 0.04F * Mth.sin(state.time * 0.09F);
			int argb = switch (WebSymbioteStrain.of(state.storedStrain)) {
				case RED -> 0xFFB8141E;
				case WHITE -> 0xFFEAEFF5;
				default -> 0xFF14151C;
			};
			poseStack.pushPose();
			poseStack.translate(0.5D, cy, 0.5D);
			poseStack.rotateDegrees(Axis.YP, state.time * 2.2F);
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(TEX_SAMPLE), (pose, buffer) ->
				drawSampleCore(buffer, pose, r, argb, state.lightCoords));
			poseStack.popPose();
		}
	}

	private static void drawSampleCore(VertexConsumer buf, PoseStack.Pose pose, float r, int argb, int light) {
		int a = (argb >>> 24) & 0xFF;
		int red = (argb >>> 16) & 0xFF;
		int grn = (argb >>> 8) & 0xFF;
		int blu = argb & 0xFF;
		quad(buf, pose, -r, -r, r, r, -r, r, r, r, r, -r, r, r, 0, 0, 1, red, grn, blu, a, light);
		quad(buf, pose, r, -r, -r, -r, -r, -r, -r, r, -r, r, r, -r, 0, 0, -1, red, grn, blu, a, light);
		quad(buf, pose, -r, -r, -r, -r, -r, r, -r, r, r, -r, r, -r, -1, 0, 0, red, grn, blu, a, light);
		quad(buf, pose, r, -r, r, r, -r, -r, r, r, -r, r, r, r, 1, 0, 0, red, grn, blu, a, light);
		quad(buf, pose, -r, r, r, r, r, r, r, r, -r, -r, r, -r, 0, 1, 0, red, grn, blu, a, light);
		quad(buf, pose, -r, -r, -r, r, -r, -r, r, -r, r, -r, -r, r, 0, -1, 0, red, grn, blu, a, light);
	}

	private static void quad(VertexConsumer buf, PoseStack.Pose pose,
		float x0, float y0, float z0, float x1, float y1, float z1,
		float x2, float y2, float z2, float x3, float y3, float z3,
		float nx, float ny, float nz, int r, int g, int b, int a, int light) {
		buf.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		buf.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1.0F, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		buf.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		buf.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0.0F, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	public static final class State extends BlockEntityRenderState {
		public WebSymbioteLab.Kind kind = WebSymbioteLab.Kind.INCUBATOR;
		public float yaw;
		public int storedStrain = -1;
		public float time;
	}
}
