package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.blasts.ThrownBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.FallingBlockRenderer;
import net.minecraft.client.renderer.entity.state.FallingBlockRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.item.FallingBlockEntity;
import org.joml.Quaternionf;

/**
 * A block thrown by a blast ({@link ThrownBlock}) drawn as a falling block is, but tumbling about its middle while it
 * flies (after Incoming's {@code DebrisRenderer}, GNU GPL v3), and still once it's down.
 */
public final class ThrownBlockRenderer extends FallingBlockRenderer {
	/** Degrees to radians. */
	private static final float RAD = (float) (Math.PI / 180.0);

	public static final class State extends FallingBlockRenderState {
		float turnX, turnZ;
	}

	public ThrownBlockRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public FallingBlockRenderState createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(FallingBlockEntity entity, FallingBlockRenderState state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		if (state instanceof State s) {
			if (entity instanceof ThrownBlock thrown && !thrown.onGround()) {
				float t = thrown.tickCount + partialTicks;
				s.turnX = t * thrown.spinX() * RAD;
				s.turnZ = t * thrown.spinZ() * RAD;
			} else {
				s.turnX = 0.0F;
				s.turnZ = 0.0F;
			}
		}
	}

	@Override
	public void submit(FallingBlockRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (!(state instanceof State s) || s.turnX == 0.0F && s.turnZ == 0.0F) {
			super.submit(state, poseStack, collector, camera);
			return;
		}
		// turned about the block's middle (vanilla draws it from its foot)
		poseStack.pushPose();
		poseStack.translate(0.0F, 0.5F, 0.0F);
		poseStack.rotate(new Quaternionf().rotationXYZ(s.turnX, 0.0F, s.turnZ));
		poseStack.translate(0.0F, -0.5F, 0.0F);
		super.submit(state, poseStack, collector, camera);
		poseStack.popPose();
	}
}
