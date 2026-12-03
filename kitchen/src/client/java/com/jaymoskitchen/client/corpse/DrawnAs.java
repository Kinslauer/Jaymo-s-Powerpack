package com.jaymoskitchen.client.corpse;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Draws nothing: a body handed to it to be drawn tells what its model is really drawn with (the skin a renderer's
 * {@code getTextureLocation} gives isn't always the one on it: anything that dresses a body as it's drawn, a resource
 * pack's random skins, the old dead's own), so a gib cut from that model wears the same skin as the body it came off
 * ({@link GibRenderer}). Keeps the first draw of the wanted model, else the first model drawn at all.
 */
final class DrawnAs implements SubmitNodeCollector {
	private final @Nullable Model<?> wanted;
	private @Nullable RenderType type, first;

	DrawnAs(@Nullable Model<?> wanted) {
		this.wanted = wanted;
	}

	/** What the wanted model was drawn with, or else the first model drawn; null if the body drew no model. */
	@Nullable RenderType type() {
		return this.type != null ? this.type : this.first;
	}

	@Override
	public OrderedSubmitNodeCollector order(int order) {
		return this;
	}

	@Override
	public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType type, int light, int overlay, int color,
		@Nullable UvMapping uv, int outline) {
		if (this.first == null) {
			this.first = type;
		}
		if (this.type == null && model == this.wanted) {
			this.type = type;
		}
	}

	@Override
	public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, ItemQuads quads,
		ItemStackRenderState.FoilType foil) {
	}

	@Override
	public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack pose, RenderType type, int light, int overlay, int color,
		ModelFeatureRenderer.CrumblingOverlay crumbling) {
	}

	@Override
	public void submitShadow(PoseStack pose, float radius, List<EntityRenderState.ShadowPiece> pieces) {
	}

	@Override
	public void submitNameTag(PoseStack pose, Vec3 at, int y, Component name, boolean seeThrough, int light, CameraRenderState camera) {
	}

	@Override
	public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode, int light, int color,
		int background, int outline) {
	}

	@Override
	public void submitTextBackground(PoseStack pose, float x0, float y0, float x1, float y1, int color, Font.DisplayMode mode, int light) {
	}

	@Override
	public void submitFlame(PoseStack pose, EntityRenderState state, org.joml.Quaternionf rotation) {
	}

	@Override
	public void submitLeash(PoseStack pose, EntityRenderState.LeashState leash) {
	}

	@Override
	public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state, int light) {
	}

	@Override
	public void submitBlockModel(PoseStack pose, RenderType type, List<BlockStateModelPart> parts, int[] tints, int light, int overlay, int outline) {
	}

	@Override
	public void submitBreakingBlockModel(PoseStack pose, List<BlockStateModelPart> parts, int progress, boolean flag) {
	}

	@Override
	public void submitShapeOutline(PoseStack pose, VoxelShape shape, RenderType type, int color, float width, boolean flag) {
	}

	@Override
	public void submitCustomGeometry(PoseStack pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer) {
	}

	@Override
	public void submitQuadParticleGroup(QuadParticleRenderState state) {
	}

	@Override
	public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean flag) {
	}
}
