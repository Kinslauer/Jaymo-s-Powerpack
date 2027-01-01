package com.jaymospowers.client.power.xenoform.ultimate;

import com.jaymospowers.client.power.xenoform.EnderBody;
import com.jaymospowers.client.power.xenoform.XenoFormModels;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * Wyrm's Ultimate, Elder Wyrm: Wyrm's own small ender dragon ({@link EnderBody}), heavier: a crown of horns swept back off its head,
 * long spikes down its back and tail, a barb at the tail's end, and violet cracks that glow through its wings. It walks slower and
 * flies on slower wingbeats. The 2.0x of the Ultimate comes from the player's scale, as Wyrm's 1.2x does.
 *
 * <p>The change-in film zooms on, in order, {@code tail6}, {@code torso}, {@code neck0} and {@code crown}: those names are parts
 * of the body's mesh, each with everything that hangs off it.
 */
public final class UltimateElderWyrm extends XenoFormModels.UltimateModel {
	/** A beat of its wings (seconds), and its gait (radians of step to a unit of walkAnimationPos). */
	private static final float BEAT = 1.6F, GAIT = 1.4F;

	private final EnderBody dragon;

	public UltimateElderWyrm() {
		super(EnderBody.mesh(true), "wyrm", EnderBody.hide(), EnderBody.eyes());
		this.insigniaY = 1.8F * EnderBody.K;
		this.insigniaZ = -16.0F * EnderBody.K;
		this.insigniaSize = 0.55F;
		this.lit = EnderBody.lit();
		this.dragon = new EnderBody(this, "elder_wyrm", BEAT, GAIT, true);
	}

	@Override
	protected void pose(AvatarRenderState state) {
		super.pose(state);
		this.dragon.pose(state);
	}

	@Override
	public void submitExtras(AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		this.dragon.submit(state, poseStack, collector, light);
	}
}
