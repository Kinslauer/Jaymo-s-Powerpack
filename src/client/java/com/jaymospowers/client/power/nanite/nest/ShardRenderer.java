package com.jaymospowers.client.power.nanite.nest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.power.nanite.nest.Shard;
import com.jaymospowers.client.power.nanite.bloom.Outlines;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A Shardling's shard in flight: a long sliver of violet crystal pointing the way it flies, a light line inside it. */
public final class ShardRenderer extends EntityRenderer<Shard, ShardRenderer.State> {
	public static final class State extends EntityRenderState {
		final Vector3f way = new Vector3f(0, 0, 1);
	}

	public ShardRenderer(final EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(final Shard entity, final State state, final float partial) {
		super.extractRenderState(entity, state, partial);
		final Vec3 move = entity.getDeltaMovement();
		if (move.lengthSqr() > 1.0E-6) {
			final Vec3 n = move.normalize();
			state.way.set((float) n.x, (float) n.y, (float) n.z);
		}
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		poseStack.pushPose();
		poseStack.translate(0.0F, 0.1F, 0.0F);
		poseStack.rotate(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, state.way.x, state.way.y, state.way.z));
		Outlines.submit(collector, poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), state.outlineColor, (pose, buffer) ->
			NestDraw.cube(pose, buffer, 0.0F, 0.0F, 0.0F, 0.03F, 0.2F, 0.03F, 0xD09C7CFF, state.lightCoords, OverlayTexture.NO_OVERLAY));
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			NestDraw.glow(pose, buffer, 0.0F, 0.0F, 0.0F, 0.012F, 0.22F, 0.012F, 0xC0E0D0FF);
			NestDraw.glow(pose, buffer, 0.0F, -0.1F, 0.0F, 0.05F, 0.25F, 0.05F, 0x309C7CFF);
		});
		poseStack.popPose();
	}
}
