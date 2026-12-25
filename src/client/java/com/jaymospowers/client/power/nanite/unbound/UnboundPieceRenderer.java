package com.jaymospowers.client.power.nanite.unbound;

import com.jaymospowers.power.nanite.unbound.UnboundPiece;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One of the two others of a split Unbound: the same cloud, a third of the size. */
public final class UnboundPieceRenderer extends EntityRenderer<UnboundPiece, UnboundPieceRenderer.State> {
	public static final class State extends EntityRenderState {
		final UnboundCloud.Look look = new UnboundCloud.Look();
	}

	public UnboundPieceRenderer(final EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.6F;
		this.shadowStrength = 0.4F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(final UnboundPiece entity, final float partialTicks) {
		return super.getBoundingBoxForCulling(entity, partialTicks).inflate(1.5);
	}

	@Override
	public void extractRenderState(final UnboundPiece entity, final State state, final float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		final UnboundCloud.Look look = state.look;
		look.id = entity.getId();
		look.time = (entity.tickCount + partialTicks) / 20.0F;
		look.scale = 1.0F / 3.0F;
		look.middle = entity.getBbHeight() * 0.5F;
		look.light = state.lightCoords;
		look.outline = state.outlineColor;
		final Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		final Vec3 at = entity.getPosition(partialTicks);
		look.eye.set((float) (eye.x - at.x), (float) (eye.y - at.y), (float) (eye.z - at.z));
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (!state.isInvisible) {
			UnboundCloud.submit(state.look, poseStack, collector);
		}
	}
}
