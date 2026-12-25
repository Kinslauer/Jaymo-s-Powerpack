package com.jaymospowers.client.power.nanite.unbound;

import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.power.nanite.unbound.UnboundCube;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** One cube of The Unbound's stream in flight (from Nanotech Body): a glowing cube, turning as it goes, two fading ones behind it. */
public final class UnboundCubeRenderer extends EntityRenderer<UnboundCube, UnboundCubeRenderer.State> {
	public static final class State extends EntityRenderState {
		float time;
		final Vector3f way = new Vector3f();
	}

	public UnboundCubeRenderer(final EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(final UnboundCube entity, final State state, final float partial) {
		super.extractRenderState(entity, state, partial);
		state.time = (entity.tickCount + partial) / 20.0F;
		final Vec3 move = entity.getDeltaMovement();
		state.way.set((float) move.x, (float) move.y, (float) move.z);
	}

	@Override
	public void submit(final State state, final PoseStack poseStack, final SubmitNodeCollector collector, final CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = new Matrix4f(pose.pose()).translate(0.0F, 0.15F, 0.0F);
			final Vector3f p = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (int i = 0; i < 3; i++) {
				final float back = i * 0.35F;
				final float half = 0.11F * (1.0F - i * 0.28F);
				final Matrix4f turned = new Matrix4f(m).translate(-state.way.x * back, -state.way.y * back, -state.way.z * back)
					.rotateXYZ(state.time * 7.0F + i, state.time * 5.0F, state.time * 3.0F);
				for (int j = 0; j < 3; j++) {
					turned.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				turned.transformPosition(0.0F, 0.0F, 0.0F, p);
				Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(i == 0 ? 0.95F : 0.55F - i * 0.15F, i == 0 ? 0.7F : 0.3F));
			}
		});
	}
}
