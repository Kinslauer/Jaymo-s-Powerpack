// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.client.nethermaw;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.nethermaw.NethermawEntity;
import com.jaymoskingdoms.nethermaw.Nethermaws;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Draws the Nethermaw on its own model ({@link NethermawModel}), its glowing vents over it ({@link NethermawGlowLayer}). */
public final class NethermawRenderer extends MobRenderer<NethermawEntity, NethermawRenderState, NethermawModel> {
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/nethermaw/nethermaw.png");

	private NethermawRenderer(EntityRendererProvider.Context context) {
		super(context, new NethermawModel(NethermawModel.createBodyLayer().bakeRoot()), 0.0F);
		this.addLayer(new NethermawGlowLayer(this));
	}

	@Override
	public NethermawRenderState createRenderState() {
		return new NethermawRenderState();
	}

	@Override
	public void extractRenderState(NethermawEntity maw, NethermawRenderState state, float partialTicks) {
		super.extractRenderState(maw, state, partialTicks);
		state.mouthOpen = maw.getMouthOpen(partialTicks);
		state.dock = maw.getDockAmount(partialTicks);
		state.phase = maw.getSwimPhase(partialTicks);
		state.warning = maw.isWarning() ? 1.0F : 0.0F;
		state.intensity = maw.getSwimIntensity(partialTicks);
		state.yawn = maw.getYawn(partialTicks);
		state.flare = maw.getFlare(partialTicks);
		state.blink = maw.getBlink(partialTicks);
		state.bob = maw.getBob(partialTicks);
		state.pitch = maw.getVisualPitch(partialTicks);
		state.roll = maw.getVisualRoll(partialTicks);
		state.glow = maw.getGlowPulse(partialTicks);
		state.lagTail1 = maw.lagYawDelta(5, 0, partialTicks);
		state.lagTail2 = maw.lagYawDelta(9, 5, partialTicks);
		state.lagTail3 = maw.lagYawDelta(14, 9, partialTicks);
		state.lead = -0.6F * maw.lagYawDelta(0, 2, partialTicks);
		for (int eye = 0; eye < 2; eye++) {
			state.pupilX[eye] = maw.getPupilX(eye, partialTicks);
			state.pupilY[eye] = maw.getPupilY(eye, partialTicks);
		}
		state.dive.copyFrom(maw.diveAnimation);
		state.breach.copyFrom(maw.breachAnimation);
		state.shake.copyFrom(maw.shakeAnimation);
	}

	@Override
	protected void setupRotations(NethermawRenderState state, PoseStack poseStack, float bodyRot, float scale) {
		super.setupRotations(state, poseStack, bodyRot, scale);
		poseStack.translate(0.0F, state.bob, 0.0F);
		poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
		poseStack.rotate(Axis.ZP.rotationDegrees(state.roll + 1.2F * Mth.sin(state.ageInTicks * 0.045F)));
	}

	@Override
	public Identifier getTextureLocation(NethermawRenderState state) {
		return TEXTURE;
	}

	@Override
	protected boolean shouldShowName(NethermawEntity maw, double distanceSq) {
		return false;
	}

	/** Its head, tail and fins reach far past its box. */
	@Override
	protected AABB getBoundingBoxForCulling(NethermawEntity maw, float partialTicks) {
		return maw.getBoundingBoxForCulling();
	}

	public static void register() {
		EntityRenderers.register(Nethermaws.NETHERMAW, NethermawRenderer::new);
		EntityRenderers.register(Nethermaws.NETHERMAW_SEGMENT, NoopRenderer::new);
		ClientTickEvents.END_CLIENT_TICK.register(NethermawRumbleSound::tick);
	}
}
