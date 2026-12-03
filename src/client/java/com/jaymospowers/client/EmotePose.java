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
 * you; the clap, both hands up in front of the chest, snapped together at each clap and opening again; the whistle, the
 * main hand's fingers at the lips, the head tipped up a little. Read onto the render state with the meditating pose, and
 * laid on right after it.
 */
public final class EmotePose {
	/** How far into the wave (ticks), or none. */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymospowers:emote");
	/** How far into the taunt's beckon (ticks), or none. */
	public static final RenderStateDataKey<Float> BECKON = RenderStateDataKey.create(() -> "jaymospowers:beckon");
	/** How long since the last clap (ticks), or none. */
	public static final RenderStateDataKey<Float> CLAP = RenderStateDataKey.create(() -> "jaymospowers:clap");
	/** How far into the whistle (ticks), or none. */
	public static final RenderStateDataKey<Float> WHISTLE = RenderStateDataKey.create(() -> "jaymospowers:whistle");
	/** The clap: how far each arm turns in to bring the hands together, and how far apart they open between claps (radians). */
	private static final float CLAP_IN = 0.42F, CLAP_APART = 0.12F;
	/** Easing in and out (ticks), and how fast the hand swings (radians a tick). */
	private static final float EASE = 5.0F, SWING = 0.55F;

	private EmotePose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		float t = entity instanceof Player player ? Emotes.waving(player, partialTicks) : -1.0F;
		state.setData(KEY, t >= 0.0F ? t : null);
		float b = entity instanceof Player player ? Emotes.taunting(player, partialTicks) : -1.0F;
		state.setData(BECKON, b >= 0.0F ? b : null);
		float c = entity instanceof Player player ? Emotes.clapping(player, partialTicks) : -1.0F;
		state.setData(CLAP, c >= 0.0F ? c : null);
		float w = entity instanceof Player player ? Emotes.whistling(player, partialTicks) : -1.0F;
		state.setData(WHISTLE, w >= 0.0F ? w : null);
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		Float beckon = state.getData(BECKON);
		if (beckon != null) {
			beckon(h, state, beckon);
		}
		Float clap = state.getData(CLAP);
		if (clap != null) {
			clap(h, clap);
		}
		Float whistle = state.getData(WHISTLE);
		if (whistle != null) {
			whistle(h, state, whistle);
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

	/**
	 * The clap, {@code t} ticks after the last one: both forearms up before the chest, the hands meeting at the clap itself
	 * and opening out again over {@link Emotes#CLAP_OPEN} ticks; the arms ease down over the last few ticks of the hold.
	 */
	private static void clap(HumanoidModel<?> h, float t) {
		float k = Mth.clamp((Emotes.CLAP_HOLD - t) / EASE, 0.0F, 1.0F);
		k = k * k * (3.0F - 2.0F * k);
		float open = Mth.clamp(t / Emotes.CLAP_OPEN, 0.0F, 1.0F);
		open = 1.0F - (1.0F - open) * (1.0F - open);
		float in = CLAP_IN - CLAP_APART * open;
		h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -1.3F);
		h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, -in);
		h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.0F);
		h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -1.3F);
		h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, in);
		h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, 0.0F);
	}

	/** The whistle: the main hand brought up to the lips, the head tipped back a touch, eased in and out. */
	private static void whistle(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = Mth.clamp(Math.min(t, Emotes.WHISTLE_TICKS - t) / EASE, 0.0F, 1.0F);
		k = k * k * (3.0F - 2.0F * k);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart arm = right ? h.rightArm : h.leftArm;
		float out = right ? 1.0F : -1.0F;
		arm.xRot = Mth.lerp(k, arm.xRot, -2.3F);
		arm.yRot = Mth.lerp(k, arm.yRot, -out * 0.6F);
		arm.zRot = Mth.lerp(k, arm.zRot, out * 0.1F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.2F);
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
