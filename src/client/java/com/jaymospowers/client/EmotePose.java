package com.jaymospowers.client;

import com.jaymospowers.core.Emotes;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * An emote from the ] wheel ({@link Emotes}) drawn on a player: the wave, the main hand raised high and swung side to
 * side, eased in and out; or the taunt's beckon, the off hand held out palm up and the main hand curling twice toward
 * you. Read onto the render state with the meditating pose, and laid on right after it.
 */
public final class EmotePose {
	/** How far into the wave (ticks), or none. */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymospowers:emote");
	/** How far into the taunt's beckon (ticks), or none. */
	public static final RenderStateDataKey<Float> BECKON = RenderStateDataKey.create(() -> "jaymospowers:beckon");
	/** Easing in and out (ticks), and how fast the hand swings (radians a tick). */
	private static final float EASE = 5.0F, SWING = 0.55F;

	private EmotePose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		float t = entity instanceof Player player ? Emotes.waving(player, partialTicks) : -1.0F;
		state.setData(KEY, t >= 0.0F ? t : null);
		float b = entity instanceof Player player ? Emotes.taunting(player, partialTicks) : -1.0F;
		state.setData(BECKON, b >= 0.0F ? b : null);
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		Float beckon = state.getData(BECKON);
		if (beckon != null) {
			beckon(h, state, beckon);
		}
		Float t = state.getData(KEY);
		if (t == null) {
			return;
		}
		float k = Mth.clamp(Math.min(t, Emotes.WAVE_TICKS - t) / EASE, 0.0F, 1.0F);
		k = k * k * (3.0F - 2.0F * k);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart arm = right ? h.rightArm : h.leftArm;
		float out = right ? 1.0F : -1.0F;
		float sway = 0.3F + 0.35F * Mth.sin(t * SWING);
		arm.xRot = Mth.lerp(k, arm.xRot, -2.75F);
		arm.yRot = Mth.lerp(k, arm.yRot, 0.0F);
		arm.zRot = Mth.lerp(k, arm.zRot, out * sway);
	}

	/** The beckon: off hand out, palm up; the main hand out too, its forearm curling back toward you twice. */
	private static void beckon(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = Mth.clamp(Math.min(t, Emotes.TAUNT_TICKS - t) / EASE, 0.0F, 1.0F);
		k = k * k * (3.0F - 2.0F * k);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float curl = Math.max(0.0F, Mth.sin(t * 0.42F));
		main.xRot = Mth.lerp(k, main.xRot, -1.45F + 0.7F * curl);
		main.yRot = Mth.lerp(k, main.yRot, -out * 0.25F);
		main.zRot = Mth.lerp(k, main.zRot, 0.0F);
		off.xRot = Mth.lerp(k, off.xRot, -1.2F);
		off.yRot = Mth.lerp(k, off.yRot, out * 0.35F);
		off.zRot = Mth.lerp(k, off.zRot, 0.0F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.15F);
	}
}
