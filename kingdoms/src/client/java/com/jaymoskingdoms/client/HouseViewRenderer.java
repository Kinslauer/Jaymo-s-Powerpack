package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.jspecify.annotations.Nullable;

/**
 * Draws {@link HouseViewState}: the building's blocks, turned and tilted, into the screen's picture. The picture is kept
 * and drawn again only when the state changes (turned, cut, resized), so a still model costs nothing a frame. Blocks walled
 * in on every side aren't drawn. Anything that fails to draw is skipped with one line in the log, never a crash.
 */
final class HouseViewRenderer extends PictureInPictureRenderer<HouseViewState> {
	/** Full light on every block: the model is lit by the screen's light, not the world's. */
	static final int FULL_LIGHT = 15728880;

	private @Nullable HouseViewState last;
	private static boolean warned;

	static void register() {
		PictureInPictureRendererRegistry.register(context -> new HouseViewRenderer());
	}

	@Override
	public Class<HouseViewState> getRenderStateClass() {
		return HouseViewState.class;
	}

	@Override
	protected boolean textureIsReadyToBlit(HouseViewState state) {
		return state.equals(this.last);
	}

	/** Centred in the box (vanilla's default puts the origin at its foot). */
	@Override
	protected float getTranslateY(int height, int guiScale) {
		return height / 2.0F;
	}

	@Override
	protected void renderToTexture(HouseViewState state, PoseStack pose, SubmitNodeCollector collector) {
		this.last = state;
		HouseModel m = state.model();
		if (m.empty()) {
			return;
		}
		try {
			Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
			// the picture's y runs down: turned upright, then tilted to look down on it, then turned round its middle
			pose.rotateDegrees(Axis.ZP, 180.0F);
			pose.rotateDegrees(Axis.XP, -state.pitch());
			pose.rotateDegrees(Axis.YP, state.yaw());
			int top = Math.min(state.cut(), m.h - 1);
			pose.translate(-m.w / 2.0F, -(top + 1) / 2.0F, -m.d / 2.0F);
			for (int y = 0; y <= top; y++) {
				for (int z = 0; z < m.d; z++) {
					for (int x = 0; x < m.w; x++) {
						int v = m.at(x, y, z);
						if (v == 0 || m.hidden(x, y, z, top)) {
							continue;
						}
						BlockModelRenderState block = m.render(v - 1);
						if (block == null || block.isEmpty()) {
							continue;
						}
						pose.pushPose();
						pose.translate(x, y, z);
						block.submit(pose, collector, FULL_LIGHT, OverlayTexture.NO_OVERLAY, 0);
						pose.popPose();
					}
				}
			}
		} catch (RuntimeException e) {
			if (!warned) {
				warned = true;
				JaymosKingdoms.LOGGER.warn("house view: couldn't draw {}", m.title.getString(), e);
			}
		}
	}

	@Override
	protected String getTextureLabel() {
		return "jaymoskingdoms house view";
	}
}
