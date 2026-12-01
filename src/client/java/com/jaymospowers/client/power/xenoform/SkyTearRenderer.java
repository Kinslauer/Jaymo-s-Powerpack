package com.jaymospowers.client.power.xenoform;

import com.jaymospowers.client.power.arsenal.RiftPortals;
import com.jaymospowers.power.xenoform.SkyTear;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A tear in the sky ({@link SkyTear}): a void rift (RiftPortals, the void's starfield ringed in purple fading to black),
 * flat and facing down, a little wider than long, opening out and later shrinking shut.
 */
public final class SkyTearRenderer extends EntityRenderer<SkyTear, SkyTearRenderer.State> {
	/** Its radii when wide open (blocks). */
	static final double RX = 7.0, RZ = 4.5;
	private static final Vec3 RIGHT = new Vec3(1.0, 0.0, 0.0), FORWARD = new Vec3(0.0, 0.0, 1.0), DOWN = new Vec3(0.0, -1.0, 0.0);

	public static final class State extends EntityRenderState {
		float open;
		float spin;
		float yaw;
	}

	public SkyTearRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(SkyTear entity, float partialTicks) {
		return super.getBoundingBoxForCulling(entity, partialTicks).inflate(RX, 2.0, RX);
	}

	@Override
	public void extractRenderState(SkyTear entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.open = entity.openness(partialTicks);
		state.spin = (entity.tickCount + partialTicks) * 0.03F;
		// each tear lies its own way
		state.yaw = (float) (entity.getId() * 0.7 % (Math.PI * 2.0));
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.open > 0.01F) {
			Vec3 right = RIGHT.yRot(state.yaw), forward = FORWARD.yRot(state.yaw);
			// a ragged edge: it breathes a little
			double breathe = 1.0 + 0.04 * Math.sin(state.spin * 3.0);
			RiftPortals.disc(collector, poseStack, Vec3.ZERO, right, forward, DOWN, RX * state.open * breathe, RZ * state.open, state.spin, true);
		}
		super.submit(state, poseStack, collector, camera);
	}
}
