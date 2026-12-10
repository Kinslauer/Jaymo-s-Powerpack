package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * One textured piece of a player for one frame: the skin, or one armor piece.
 * Recorded while the game queues the player for drawing, used when the cubes are drawn.
 */
@SuppressWarnings("rawtypes")
public final class Layer {
	public final Model model;
	public final Object state;
	public final RenderType drawType;
	public final int light;
	public final int overlay;
	public final int color;
	public final @Nullable UvMapping uvMapping;
	public final float sizeMultiplier;
	/** Where the game placed this model (camera-relative, includes the body's turn and tilt). */
	public final PoseStack.Pose pose;
	/** Where this piece was queued (armor trims use a later "order" so they land on top). */
	public final OrderedSubmitNodeCollector collector;
	/** Glowing outline color, or 0. */
	public final int outlineColor;
	/** The picture this layer is painted with, if known (used to skip see-through cubes). */
	public final @Nullable Identifier texture;
	/** The tiled copy of that picture ({@code drawType} already uses it), or null. */
	public final TileTextures.@Nullable Tiles tiles;

	public Layer(
		final Model model, final Object state, final RenderType drawType, final int light, final int overlay, final int color,
		final @Nullable UvMapping uvMapping, final float sizeMultiplier, final PoseStack.Pose pose,
		final OrderedSubmitNodeCollector collector, final int outlineColor, final @Nullable Identifier texture,
		final TileTextures.@Nullable Tiles tiles
	) {
		this.model = model;
		this.state = state;
		this.drawType = drawType;
		this.light = light;
		this.overlay = overlay;
		this.color = color;
		this.uvMapping = uvMapping;
		this.sizeMultiplier = sizeMultiplier;
		this.pose = pose;
		this.collector = collector;
		this.outlineColor = outlineColor;
		this.texture = texture;
		this.tiles = tiles;
	}

	/** Armor trims sit on top of armor; they stay out of the flying cubes so cubes aren't doubled. */
	public boolean isTrim() {
		return this.sizeMultiplier != 1.0F;
	}
}
