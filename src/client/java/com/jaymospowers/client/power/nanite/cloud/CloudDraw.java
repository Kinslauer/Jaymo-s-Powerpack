package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/** Queues a player's cube cloud for drawing: one pass per texture, plus one for form colors. */
public final class CloudDraw {
	private CloudDraw() {
	}

	/** A plain white picture; cubes drawn with it show exactly the color they're given. */
	public static final Identifier WHITE = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "textures/misc/white.png");
	private static final int FULL_BRIGHT = 15728880;

	/** Blend colors worked out again per frame (besides any cube that has none yet): the rest catch up over a few frames. */
	private static final int BLEND_BUDGET = 260;

	public static void submit(final PlayerFrame frame, final CubeCloud cloud, final SubmitNodeCollector collector,
		final net.minecraft.client.renderer.state.level.@Nullable CameraRenderState camera) {
		final PoseStack rootStack = new PoseStack();
		rootStack.last().set(frame.rootPose);
		final float ticks = frame.ageTicks;
		// the chameleon (out in the world only: the inventory figure shows you as you are)
		final boolean blendHere = cloud.anyBlended() && camera != null && !frame.gui;
		final com.jaymospowers.client.power.nanite.look.ChameleonLook.View view = blendHere ? com.jaymospowers.client.power.nanite.look.ChameleonLook.View.of(camera) : null;
		if (view != null) {
			cloud.refreshBlend(frame.rootPose, view, BLEND_BUDGET);
			com.jaymospowers.client.power.nanite.look.BlendTiles.upload();
		}
		if (Boolean.getBoolean("nanotech.debug")) {
			final org.joml.Matrix4f m = frame.rootPose.pose();
			NaniteBody.LOG.info("[nanotech-debug] age={} layers={} root=({},{},{}) scale={} yaw={} pitch={} {}",
				String.format("%.2f", ticks), frame.layers.size(),
				String.format("%.2f", m.m30()), String.format("%.2f", m.m31()), String.format("%.2f", m.m32()),
				String.format("%.3f", m.getScale(new org.joml.Vector3f()).x), String.format("%.1f", frame.bodyYaw), String.format("%.1f", frame.pitch),
				cloud.describe());
		}

		int light = FULL_BRIGHT;
		int overlay = OverlayTexture.NO_OVERLAY;
		// chilled, the cubes go a frosty blue (see ChillLook); in a lava shell they glow orange
		final float frost = com.jaymospowers.client.power.nanite.look.ChillLook.frost(frame.nano);
		final float heat = com.jaymospowers.client.power.nanite.look.LavaShellLook.heat(frame.entityId);
		// no red hurt tint on a body that has burst apart (the cubes dim instead, see CubeCloud)
		final boolean noTint = frame.dying;
		int outlineColor = 0;
		for (int i = 0; i < frame.layers.size(); i++) {
			final Layer layer = frame.layers.get(i);
			if (i == 0) {
				light = layer.light;
				overlay = noTint ? OverlayTexture.NO_OVERLAY : layer.overlay;
			}
			if (outlineColor == 0) {
				outlineColor = layer.outlineColor;
			}
			if (layer.isTrim()) {
				continue;
			}
			final int index = i;
			final float halfU = layer.tiles != null ? layer.tiles.halfU() : 0.0F;
			final float halfV = layer.tiles != null ? layer.tiles.halfV() : 0.0F;
			final int layerOverlay = noTint ? OverlayTexture.NO_OVERLAY : com.jaymospowers.client.power.nanite.look.ChillLook.frostOverlay(layer.overlay, frost);
			final int layerColor = com.jaymospowers.client.power.nanite.look.LavaShellLook.hot(com.jaymospowers.client.power.nanite.look.ChillLook.frosted(layer.color, frost), heat);
			final int layerLight = com.jaymospowers.client.power.nanite.look.LavaShellLook.light(layer.light, heat);
			layer.collector.submitCustomGeometry(rootStack, layer.drawType, (pose, buffer) ->
				cloud.drawLayer(index, pose, wrap(buffer, layer.uvMapping), layerLight, layerOverlay, layerColor, ticks, halfU, halfV, blendHere));
		}

		if (cloud.anyFormColors()) {
			final int formLight = light;
			final int formOverlay = overlay;
			final TileTextures.Tiles plain = frame.nano.form() == NanoForm.BLOCK ? null : TileTextures.white();
			collector.submitCustomGeometry(rootStack, RenderTypes.entityCutout(plain != null ? plain.id() : WHITE), (pose, buffer) ->
				cloud.drawFormColors(pose, buffer, formLight, formOverlay, ticks, plain != null));
		}

		if (cloud.anyMotes() && !frame.invisible) {
			final int moteLight = light;
			collector.submitCustomGeometry(rootStack, RenderTypes.entityCutout(WHITE), (pose, buffer) ->
				cloud.drawMotes(pose, buffer, moteLight, OverlayTexture.NO_OVERLAY));
		}

		if (NanoSettings.glow && !frame.invisible) {
			collector.submitCustomGeometry(rootStack, RenderTypes.lightning(), (pose, buffer) -> cloud.drawGlow(pose, buffer, ticks, blendHere, frame.kinetic));
		}

		if (view != null) {
			collector.submitCustomGeometry(rootStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.look.BlendTiles.ID), (pose, buffer) ->
				cloud.drawBlend(pose, buffer, OverlayTexture.NO_OVERLAY, view));
		}

		if (outlineColor != 0) {
			final RenderType outline = RenderTypes.entityCutout(WHITE).outline().orElse(null);
			if (outline != null) {
				final int color = outlineColor;
				collector.submitCustomGeometry(rootStack, outline, (pose, buffer) ->
					cloud.drawEveryCube(pose, buffer, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color, ticks));
			}
		}
	}

	private static VertexConsumer wrap(final VertexConsumer buffer, final @Nullable UvMapping uvMapping) {
		return uvMapping != null ? uvMapping.wrap(buffer) : buffer;
	}
}
