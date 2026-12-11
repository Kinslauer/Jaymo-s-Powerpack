package com.jaymoskingdoms.client;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.jspecify.annotations.Nullable;

/**
 * One frame of {@link HouseViewScreen}'s turnable model: the building, how it's turned ({@code yaw} round, {@code pitch}
 * looking down), the highest layer shown ({@code cut}), and the box on screen; {@code scale} is GUI pixels a block. Two equal
 * states draw the same picture, so {@link HouseViewRenderer} draws again only when something changed.
 */
record HouseViewState(HouseModel model, float yaw, float pitch, int cut, int x0, int y0, int x1, int y1, float scale,
	@Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {
	HouseViewState(HouseModel model, float yaw, float pitch, int cut, int x0, int y0, int x1, int y1, float scale, @Nullable ScreenRectangle scissorArea) {
		this(model, yaw, pitch, cut, x0, y0, x1, y1, scale, scissorArea, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
	}
}
