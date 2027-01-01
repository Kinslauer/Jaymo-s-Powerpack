package com.jaymoskingdoms.client;

import com.jaymoskingdoms.fight.combat.ThrownNet;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a {@link ThrownNet} in flight as an animated 3D weighted rope net ({@link NetRender#submitFlying}) instead of a
 * flat spinning item sprite.
 */
public final class ThrownNetRenderer extends EntityRenderer<ThrownNet, ThrownNetRenderer.State> {
	public static final class State extends EntityRenderState {
		Vec3 velocity = new Vec3(0.0, 0.0, 1.0);
		float age;
	}

	public ThrownNetRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(ThrownNet entity, float partialTick) {
		return super.getBoundingBoxForCulling(entity, partialTick).inflate(1.25);
	}

	@Override
	public void extractRenderState(ThrownNet entity, State state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		state.velocity = entity.getDeltaMovement();
		state.age = entity.tickCount + partialTick;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		NetRender.submitFlying(poseStack, collector, state.velocity, state.age, state.lightCoords);
	}
}
