package com.jaymospowers.client.armory;

import com.jaymospowers.armory.LeadShot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** An old gun's shot in flight ({@link LeadShot}): a ball of lead drawn out along its line by its speed, or, stuck in a block, just the ball. */
public final class LeadShotRenderer extends EntityRenderer<LeadShot, LeadShotRenderer.State> {
	/** How much longer than it's wide it's drawn for each block a tick it flies at. */
	private static final float STREAK = 1.6F;

	static final class State extends EntityRenderState {
		float half, longer, yaw, pitch;
	}

	public LeadShotRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(LeadShot shot, State state, float partialTicks) {
		super.extractRenderState(shot, state, partialTicks);
		Vec3 way = shot.getDeltaMovement();
		state.half = LeadCube.half(shot.kind());
		state.longer = shot.stuck() ? 1.0F : 1.0F + (float) way.length() * STREAK;
		state.yaw = (float) (Mth.atan2(way.x, way.z) * Mth.RAD_TO_DEG);
		state.pitch = (float) (Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
	}

	/** (a streak, and no bigger than its box when it's looked for: always drawn while it's in range) */
	@Override
	protected boolean affectedByCulling(LeadShot shot) {
		return shot.stuck();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, state.yaw);
		poseStack.rotateDegrees(Axis.XP, -state.pitch);
		float half = state.half, along = state.half * state.longer;
		int light = state.lightCoords;
		collector.submitCustomGeometry(poseStack, LeadCube.TYPE, (pose, to) -> LeadCube.box(to, pose, 0.0F, 0.0F, 0.0F, half, half, along, LeadCube.LEAD, light));
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
