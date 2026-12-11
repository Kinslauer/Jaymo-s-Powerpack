package com.jaymoskitchen.pw.client.armory;

import com.jaymoskitchen.pw.armory.ThrownWeapon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * A thrown weapon ({@link ThrownWeapon}), drawn as its item, as Powers draws it: point first along its flight (a sprite has
 * its tip in the top-right corner, so it's rolled 45 degrees, and drawn back along its flight so only the tip sinks into
 * what it hits), or tumbling end over end.
 */
public class ThrownWeaponRenderer extends EntityRenderer<ThrownWeapon, ThrownWeaponRenderer.State> {
	public static class State extends ThrownItemRenderState {
		float yRot;
		float xRot;
		boolean spins;
	}

	/** Tumbling weapons turn this many degrees a tick. */
	private static final float SPIN_DEGREES = 40.0F;
	private static final float SCALE = 1.1F;
	/** How far a sprite's tip reaches past its middle (model pixels), and how deep it sinks in (blocks). */
	private static final float SPRITE_TIP = 11.3F, TIP_SINK = 0.2F;

	private final ItemModelResolver itemModelResolver;

	public ThrownWeaponRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.itemModelResolver = context.getItemModelResolver();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ThrownWeapon entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.yRot = entity.getYRot(partialTicks);
		state.xRot = entity.getXRot(partialTicks);
		state.spins = entity.spins();
		this.itemModelResolver.updateForNonLiving(state.item, entity.getItem(), ItemDisplayContext.NONE, entity);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, state.yRot - 90.0F);
		poseStack.rotateDegrees(Axis.ZP, state.xRot);
		if (!state.spins) {
			poseStack.translate(TIP_SINK - SPRITE_TIP * SCALE / 16.0F, 0.0F, 0.0F);
		}
		poseStack.rotateDegrees(Axis.ZN, 45.0F);
		if (state.spins) {
			poseStack.rotateDegrees(Axis.ZN, state.ageInTicks * SPIN_DEGREES);
		}
		poseStack.scale(SCALE, SCALE, SCALE);
		state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
