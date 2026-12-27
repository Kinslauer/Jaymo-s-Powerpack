package com.jaymospowers.client;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Emotes;
import com.jaymospowers.core.Powers;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * An emote from the ] wheel ({@link Emotes}) drawn on a player: the wave, the main hand raised high and swung side to
 * side, eased in and out; or the taunt, with a pose per power ({@link #taunt}, falling back to the shared
 * {@link #beckon}); the clap, both hands up in front of the chest, snapped together at each clap and opening again;
 * the whistle, the main hand's fingers at the lips, the head tipped up a little; and the gestures from snap to stomp
 * ({@link #gesture}). Read onto the render state with the meditating pose, and laid on right after it.
 */
public final class EmotePose {
	/** How far into the wave (ticks), or none. */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymospowers:emote");
	/** How far into the taunt (ticks), or none. */
	public static final RenderStateDataKey<Float> BECKON = RenderStateDataKey.create(() -> "jaymospowers:beckon");
	/** Which power the taunter holds (for per-power taunt poses), or null for the shared beckon. */
	public static final RenderStateDataKey<Identifier> TAUNT_POWER = RenderStateDataKey.create(() -> "jaymospowers:taunt_power");
	/** How long since the last clap (ticks), or none. */
	public static final RenderStateDataKey<Float> CLAP = RenderStateDataKey.create(() -> "jaymospowers:clap");
	/** How far into the whistle (ticks), or none. */
	public static final RenderStateDataKey<Float> WHISTLE = RenderStateDataKey.create(() -> "jaymospowers:whistle");
	/** Which gesture (snap to stomp, {@link Emotes#SNAP}..), and how far into it (ticks), or none. */
	public static final RenderStateDataKey<Integer> GESTURE = RenderStateDataKey.create(() -> "jaymospowers:gesture");
	public static final RenderStateDataKey<Float> GESTURE_T = RenderStateDataKey.create(() -> "jaymospowers:gesture_t");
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
		Power power = b >= 0.0F ? Powers.of((Player) entity) : null;
		state.setData(TAUNT_POWER, power != null ? power.id() : null);
		float c = entity instanceof Player player ? Emotes.clapping(player, partialTicks) : -1.0F;
		state.setData(CLAP, c >= 0.0F ? c : null);
		float w = entity instanceof Player player ? Emotes.whistling(player, partialTicks) : -1.0F;
		state.setData(WHISTLE, w >= 0.0F ? w : null);
		float g = entity instanceof Player player ? Emotes.gestureTime(player, partialTicks) : -1.0F;
		state.setData(GESTURE, g >= 0.0F ? Emotes.gesture((Player)entity) : null);
		state.setData(GESTURE_T, g >= 0.0F ? g : null);
		ExpressionPose.extract(entity, state, partialTicks);
	}

	/**
	 * An emote is showing on {@code state}: {@code PoseTakeover} then holds Fresh Animations and Touch'n Motion off the
	 * body, which would otherwise animate the arms back down over the pose (Andy's test, 2026-12-03: none of them showed).
	 */
	public static boolean on(AvatarRenderState state) {
		return state.getData(KEY) != null || state.getData(BECKON) != null || state.getData(CLAP) != null || state.getData(WHISTLE) != null
			|| state.getData(GESTURE) != null || ExpressionPose.on(state);
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		Float beckon = state.getData(BECKON);
		if (beckon != null) {
			taunt(h, state, state.getData(TAUNT_POWER), beckon);
		}
		Float clap = state.getData(CLAP);
		if (clap != null) {
			clap(h, clap);
		}
		Float whistle = state.getData(WHISTLE);
		if (whistle != null) {
			whistle(h, state, whistle);
		}
		Integer gesture = state.getData(GESTURE);
		Float gt = state.getData(GESTURE_T);
		if (gesture != null && gt != null) {
			gesture(h, state, gesture, gt);
		}
		ExpressionPose.apply(h, state);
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

	/** Chooses the taunt pose for {@code powerId}, falling back to the shared {@link #beckon}. */
	private static void taunt(HumanoidModel<?> h, AvatarRenderState state, Identifier powerId, float t) {
		if (powerId == null) {
			beckon(h, state, t);
			return;
		}
		switch (powerId.getPath()) {
			case "arsenal" -> showman(h, t);
			case "darktide" -> darktideTaunt(h, state, t);
			case "wind" -> windTaunt(h, t);
			case "zfighter" -> zfighterTaunt(h, t);
			case "chrono" -> chronoTaunt(h, state, t);
			case "smoke" -> smokeTaunt(h, state, t);
			case "web" -> webTaunt(h, state, t);
			case "cryo" -> cryoTaunt(h, state, t);
			case "gravity" -> gravityTaunt(h, t);
			case "resonance" -> resonanceTaunt(h, state, t);
			case "xenoform" -> xenoformTaunt(h, state, t);
			default -> beckon(h, state, t);
		}
	}

	/** Darktide: off arm behind the back, slight lean back, main hand sweeping a slow beckon. */
	private static void darktideTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float curl = Math.max(0.0F, Mth.sin(t * 0.36F));
		h.body.xRot = Mth.lerp(k, h.body.xRot, -0.08F);
		main.xRot = Mth.lerp(k, main.xRot, -1.55F + 0.55F * curl);
		main.yRot = Mth.lerp(k, main.yRot, -out * 0.3F);
		main.zRot = Mth.lerp(k, main.zRot, out * 0.15F);
		off.xRot = Mth.lerp(k, off.xRot, 0.45F);
		off.yRot = Mth.lerp(k, off.yRot, -out * 0.55F);
		off.zRot = Mth.lerp(k, off.zRot, -out * 0.2F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, 0.1F);
	}

	/** Wind Control: hovers gently off the ground with arms folded across the chest and chin raised. */
	private static void windTaunt(HumanoidModel<?> h, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		float lift = -2.0F + 0.55F * Mth.sin(t * 0.25F);
		h.body.y = Mth.lerp(k, h.body.y, lift);
		h.head.y = Mth.lerp(k, h.head.y, lift);
		h.head.xRot = Mth.lerp(k, h.head.xRot, -0.2F);
		h.rightArm.y = Mth.lerp(k, h.rightArm.y, 2.0F + lift);
		h.leftArm.y = Mth.lerp(k, h.leftArm.y, 2.0F + lift);
		h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -0.95F);
		h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, -0.85F);
		h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.15F);
		h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -0.95F);
		h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.85F);
		h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, -0.15F);
		h.rightLeg.y = Mth.lerp(k, h.rightLeg.y, 12.0F + lift);
		h.leftLeg.y = Mth.lerp(k, h.leftLeg.y, 12.0F + lift);
		h.rightLeg.xRot = Mth.lerp(k, h.rightLeg.xRot, 0.2F);
		h.leftLeg.xRot = Mth.lerp(k, h.leftLeg.xRot, 0.35F);
		h.rightLeg.zRot = Mth.lerp(k, h.rightLeg.zRot, 0.08F);
		h.leftLeg.zRot = Mth.lerp(k, h.leftLeg.zRot, -0.08F);
	}

	/** Z Fighter: wide martial stance, leaning in, fists pressed together cracking knuckles twice. */
	private static void zfighterTaunt(HumanoidModel<?> h, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		float crack = Math.max(0.0F, Mth.sin(t * 0.45F));
		h.body.xRot = Mth.lerp(k, h.body.xRot, 0.12F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, 0.15F);
		h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -1.25F);
		h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, -0.65F - 0.14F * crack);
		h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, -0.15F);
		h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -1.25F);
		h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.65F + 0.14F * crack);
		h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, 0.15F);
		h.rightLeg.zRot = Mth.lerp(k, h.rightLeg.zRot, 0.18F);
		h.leftLeg.zRot = Mth.lerp(k, h.leftLeg.zRot, -0.18F);
	}

	/** Chronokinesis: off wrist held up across the chest, main hand tapping it impatiently while looking down. */
	private static void chronoTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float tap = Math.max(0.0F, Mth.sin(t * 0.65F));
		off.xRot = Mth.lerp(k, off.xRot, -1.2F);
		off.yRot = Mth.lerp(k, off.yRot, out * 0.85F);
		off.zRot = Mth.lerp(k, off.zRot, 0.0F);
		main.xRot = Mth.lerp(k, main.xRot, -1.35F + 0.25F * tap);
		main.yRot = Mth.lerp(k, main.yRot, -out * 0.55F);
		main.zRot = Mth.lerp(k, main.zRot, 0.0F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, 0.35F);
	}

	/** Smoke: casual lean back, head cocked, off hand on hip, main hand lazily beckoning. */
	private static void smokeTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float curl = Math.max(0.0F, Mth.sin(t * 0.38F));
		h.body.xRot = Mth.lerp(k, h.body.xRot, -0.12F);
		h.head.zRot = Mth.lerp(k, h.head.zRot, out * 0.22F);
		off.xRot = Mth.lerp(k, off.xRot, 0.15F);
		off.yRot = Mth.lerp(k, off.yRot, 0.0F);
		off.zRot = Mth.lerp(k, off.zRot, -out * 0.35F);
		main.xRot = Mth.lerp(k, main.xRot, -1.4F + 0.65F * curl);
		main.yRot = Mth.lerp(k, main.yRot, -out * 0.2F);
		main.zRot = Mth.lerp(k, main.zRot, out * 0.15F);
	}

	/** Web Slinger: low crouch, off hand propped on knee, main hand flicking a jaunty two-finger salute. */
	private static void webTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float flick = t > 10.0F ? Mth.clamp((t - 10.0F) / 6.0F, 0.0F, 1.0F) : 0.0F;
		h.body.xRot = Mth.lerp(k, h.body.xRot, 0.28F);
		h.body.y = Mth.lerp(k, h.body.y, 2.0F);
		h.head.y = Mth.lerp(k, h.head.y, 2.6F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, -0.15F);
		h.rightArm.y = Mth.lerp(k, h.rightArm.y, 3.8F);
		h.leftArm.y = Mth.lerp(k, h.leftArm.y, 3.8F);
		off.xRot = Mth.lerp(k, off.xRot, -0.6F);
		off.yRot = Mth.lerp(k, off.yRot, 0.0F);
		off.zRot = Mth.lerp(k, off.zRot, -out * 0.25F);
		main.xRot = Mth.lerp(k, main.xRot, -2.35F + 0.45F * flick);
		main.yRot = Mth.lerp(k, main.yRot, -out * (0.35F - 0.35F * flick));
		main.zRot = Mth.lerp(k, main.zRot, out * (0.15F + 0.3F * flick));
		h.rightLeg.z = Mth.lerp(k, h.rightLeg.z, 2.5F);
		h.leftLeg.z = Mth.lerp(k, h.leftLeg.z, 2.5F);
		h.rightLeg.zRot = Mth.lerp(k, h.rightLeg.zRot, 0.2F);
		h.leftLeg.zRot = Mth.lerp(k, h.leftLeg.zRot, -0.2F);
	}

	/** Cryokinesis: tall, composed brush-off — off arm behind the back, main palm sweeping coldly aside. */
	private static void cryoTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float sweep = Mth.sin(t * 0.35F);
		off.xRot = Mth.lerp(k, off.xRot, 0.35F);
		off.yRot = Mth.lerp(k, off.yRot, -out * 0.45F);
		off.zRot = Mth.lerp(k, off.zRot, 0.0F);
		main.xRot = Mth.lerp(k, main.xRot, -1.45F);
		main.yRot = Mth.lerp(k, main.yRot, -out * (0.1F + 0.45F * sweep));
		main.zRot = Mth.lerp(k, main.zRot, out * 0.1F);
		h.head.yRot = Mth.lerp(k, h.head.yRot, -out * 0.18F);
		h.head.xRot = Mth.lerp(k, h.head.xRot, -0.1F);
	}

	/** Gravity: slight levitation with both arms wide, palms pressing slowly downward. */
	private static void gravityTaunt(HumanoidModel<?> h, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		float lift = -1.2F;
		float press = 0.3F * Mth.sin(t * 0.22F);
		h.body.y = Mth.lerp(k, h.body.y, lift);
		h.head.y = Mth.lerp(k, h.head.y, lift);
		h.head.xRot = Mth.lerp(k, h.head.xRot, -0.18F);
		h.rightArm.y = Mth.lerp(k, h.rightArm.y, 2.0F + lift);
		h.leftArm.y = Mth.lerp(k, h.leftArm.y, 2.0F + lift);
		h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -1.1F + press);
		h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, 0.0F);
		h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.55F);
		h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -1.1F + press);
		h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.0F);
		h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, -0.55F);
		h.rightLeg.y = Mth.lerp(k, h.rightLeg.y, 12.0F + lift);
		h.leftLeg.y = Mth.lerp(k, h.leftLeg.y, 12.0F + lift);
	}

	/** Resonance: leaning in with the main hand cupped to the ear. */
	private static void resonanceTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		h.body.xRot = Mth.lerp(k, h.body.xRot, 0.15F);
		h.head.zRot = Mth.lerp(k, h.head.zRot, -out * 0.25F);
		main.xRot = Mth.lerp(k, main.xRot, -2.25F);
		main.yRot = Mth.lerp(k, main.yRot, -out * 0.15F);
		main.zRot = Mth.lerp(k, main.zRot, out * 0.35F);
		off.xRot = Mth.lerp(k, off.xRot, -0.35F);
		off.yRot = Mth.lerp(k, off.yRot, 0.0F);
		off.zRot = Mth.lerp(k, off.zRot, -out * 0.45F);
	}

	/** Xenoform: wide stance, off wrist presented, main hand tapping the wrist band confidently. */
	private static void xenoformTaunt(HumanoidModel<?> h, AvatarRenderState state, float t) {
		float k = ease(t, Emotes.TAUNT_TICKS);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float slap = Math.max(0.0F, Mth.sin(t * 0.38F));
		off.xRot = Mth.lerp(k, off.xRot, -1.25F);
		off.yRot = Mth.lerp(k, off.yRot, out * 0.6F);
		off.zRot = Mth.lerp(k, off.zRot, 0.0F);
		main.xRot = Mth.lerp(k, main.xRot, -1.75F + 0.55F * slap);
		main.yRot = Mth.lerp(k, main.yRot, -out * 0.45F);
		main.zRot = Mth.lerp(k, main.zRot, 0.0F);
		h.rightLeg.zRot = Mth.lerp(k, h.rightLeg.zRot, 0.15F);
		h.leftLeg.zRot = Mth.lerp(k, h.leftLeg.zRot, -0.15F);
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

	/**
	 * An Arsenal's beckon (Andy, 2026-12-03, from a clip he sent: "the gif can also be a taunt animation ... only arsenal"):
	 * dropped into a wide crouch, leaning in, both hands up before the chest, palms up, both curling toward you twice
	 * together. Set, not added (the pose may be laid twice on one model); the crouch is HumanoidModel's own numbers, with
	 * the legs set wide.
	 */
	private static void showman(HumanoidModel<?> h, float t) {
		float k = Mth.clamp(Math.min(t, Emotes.TAUNT_TICKS - t) / EASE, 0.0F, 1.0F);
		k = k * k * (3.0F - 2.0F * k);
		float curl = Math.max(0.0F, Mth.sin(t * 0.42F));
		h.body.xRot = Mth.lerp(k, h.body.xRot, 0.45F);
		h.body.y = Mth.lerp(k, h.body.y, 3.2F);
		h.head.y = Mth.lerp(k, h.head.y, 4.2F);
		// the head held up to look at the one taunted, against the lean
		h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.35F);
		h.rightArm.y = Mth.lerp(k, h.rightArm.y, 5.2F);
		h.leftArm.y = Mth.lerp(k, h.leftArm.y, 5.2F);
		h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -1.7F + 0.75F * curl);
		h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, -0.3F);
		h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.1F);
		h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -1.7F + 0.75F * curl);
		h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.3F);
		h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, -0.1F);
		h.rightLeg.z = Mth.lerp(k, h.rightLeg.z, 4.0F);
		h.leftLeg.z = Mth.lerp(k, h.leftLeg.z, 4.0F);
		h.rightLeg.y = Mth.lerp(k, h.rightLeg.y, 12.2F);
		h.leftLeg.y = Mth.lerp(k, h.leftLeg.y, 12.2F);
		h.rightLeg.xRot = Mth.lerp(k, h.rightLeg.xRot, 0.0F);
		h.leftLeg.xRot = Mth.lerp(k, h.leftLeg.xRot, 0.0F);
		h.rightLeg.zRot = Mth.lerp(k, h.rightLeg.zRot, 0.3F);
		h.leftLeg.zRot = Mth.lerp(k, h.leftLeg.zRot, -0.3F);
	}

	/** Eased 0..1..0 over a gesture {@code length} ticks long. */
	static float ease(float t, float length) {
		float k = Mth.clamp(Math.min(t, length - t) / EASE, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/**
	 * The gestures: snap (main hand out at chest height, the fingers flicking at the snap); shush (a finger to the lips,
	 * head bowed a touch); cheer (both arms flung up, pumping); bow (a bend at the waist, head down, arms hanging); laugh
	 * (head thrown back and shaking, hands at the belly); bird call (both hands cupped at the mouth); stomp (a knee raised
	 * and stamped down). And the Hails wheel's slights: rude (the main thumb to the nose, the hand waggled, the head
	 * cocked back); spit (the head drawn back and snapped forward and down); wave off (the chin up, the head turned
	 * aside, the main hand brought across and flicked away backhand). And the hair tie ({@link #tieHair}), and the untie (the tie run back).
	 */
	private static void gesture(HumanoidModel<?> h, AvatarRenderState state, int kind, float t) {
		float length = Emotes.TICKS[kind - Emotes.SNAP];
		float k = ease(t, length);
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		switch (kind) {
			case Emotes.SNAP -> {
				k = ease(t, length) > 0.0F ? Mth.clamp(Math.min(t, length - t) / 3.0F, 0.0F, 1.0F) : 0.0F;
				float flick = t > 3.0F && t < 6.0F ? 0.25F : 0.0F;
				main.xRot = Mth.lerp(k, main.xRot, -1.25F - flick);
				main.yRot = Mth.lerp(k, main.yRot, -out * 0.15F);
				main.zRot = Mth.lerp(k, main.zRot, out * flick);
			}
			case Emotes.SHUSH -> {
				main.xRot = Mth.lerp(k, main.xRot, -2.05F);
				main.yRot = Mth.lerp(k, main.yRot, -out * 0.45F);
				main.zRot = Mth.lerp(k, main.zRot, 0.0F);
				h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot + 0.12F);
			}
			case Emotes.CHEER -> {
				float pump = 0.18F * Mth.sin(t * 0.7F);
				h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -2.85F + pump);
				h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, 0.0F);
				h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.35F);
				h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -2.85F - pump);
				h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.0F);
				h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, -0.35F);
				h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.25F);
			}
			case Emotes.BOW -> {
				if (state.isCrouching) {
					h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot + 0.4F);
					return;
				}
				// as the crouch bends the body (HumanoidModel's own numbers), a little deeper, the legs left straight
				h.body.xRot = Mth.lerp(k, h.body.xRot, 0.6F);
				// (set, not added: the pose may be laid twice on one model, for the layers and for the draw)
				h.body.y = Mth.lerp(k, h.body.y, 3.2F);
				h.head.y = Mth.lerp(k, h.head.y, 4.2F);
				h.head.xRot = Mth.lerp(k, h.head.xRot, 0.5F);
				h.rightArm.y = Mth.lerp(k, h.rightArm.y, 5.2F);
				h.leftArm.y = Mth.lerp(k, h.leftArm.y, 5.2F);
				h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, 0.6F);
				h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, 0.6F);
				h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.05F);
				h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, -0.05F);
				h.rightLeg.z = Mth.lerp(k, h.rightLeg.z, 4.0F);
				h.leftLeg.z = Mth.lerp(k, h.leftLeg.z, 4.0F);
				h.rightLeg.y = Mth.lerp(k, h.rightLeg.y, 12.2F);
				h.leftLeg.y = Mth.lerp(k, h.leftLeg.y, 12.2F);
			}
			case Emotes.LAUGH -> {
				float shake = Math.abs(Mth.sin(t * 1.4F));
				h.head.xRot = Mth.lerp(k, h.head.xRot, -0.35F - 0.12F * shake);
				h.body.xRot = Mth.lerp(k, h.body.xRot, -0.05F * shake);
				h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -0.55F);
				h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, -0.55F);
				h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.0F);
				h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -0.55F);
				h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.55F);
				h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, 0.0F);
			}
			case Emotes.BIRD_CALL -> {
				h.rightArm.xRot = Mth.lerp(k, h.rightArm.xRot, -2.1F);
				h.rightArm.yRot = Mth.lerp(k, h.rightArm.yRot, -0.5F);
				h.rightArm.zRot = Mth.lerp(k, h.rightArm.zRot, 0.0F);
				h.leftArm.xRot = Mth.lerp(k, h.leftArm.xRot, -2.1F);
				h.leftArm.yRot = Mth.lerp(k, h.leftArm.yRot, 0.5F);
				h.leftArm.zRot = Mth.lerp(k, h.leftArm.zRot, 0.0F);
				h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.15F);
			}
			case Emotes.STOMP -> {
				// up over the first ticks, down hard at the stamp
				float lift = t < 4.0F ? t / 4.0F : Math.max(0.0F, 1.0F - (t - 4.0F) / 1.5F);
				ModelPart leg = right ? h.rightLeg : h.leftLeg;
				leg.xRot = Mth.lerp(lift, leg.xRot, -1.0F);
				leg.z = Mth.lerp(lift, leg.z, -2.0F);
				off.xRot = Mth.lerp(lift, off.xRot, 0.25F);
				main.zRot = Mth.lerp(lift, main.zRot, out * 0.2F);
			}
			case Emotes.RUDE -> {
				// the thumb at the nose, the fingers waggled (the whole hand rocking), the head cocked back at them
				float waggle = 0.14F * Mth.sin(t * 1.6F);
				main.xRot = Mth.lerp(k, main.xRot, -2.3F);
				main.yRot = Mth.lerp(k, main.yRot, -out * 0.55F);
				main.zRot = Mth.lerp(k, main.zRot, out * (0.1F + waggle));
				h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.12F);
				h.head.zRot = Mth.lerp(k, h.head.zRot, out * 0.12F);
			}
			case Emotes.SPIT -> {
				// drawn back over the first two ticks, snapped forward and down by the fourth (the gob goes as it starts)
				float nod = t < 2.0F ? -0.3F * t / 2.0F : Mth.lerp(Mth.clamp((t - 2.0F) / 2.0F, 0.0F, 1.0F), -0.3F, 0.45F);
				h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot + nod);
				h.body.xRot = Mth.lerp(k, h.body.xRot, Math.max(0.0F, nod) * 0.3F);
			}
			case Emotes.WAVE_OFF -> {
				// the hand brought in across the chest, then flicked out away backhand; the chin up, the head turned aside
				float flick = Mth.clamp((t - 6.0F) / 5.0F, 0.0F, 1.0F);
				flick = flick * flick * (3.0F - 2.0F * flick);
				main.xRot = Mth.lerp(k, main.xRot, -1.35F + 0.2F * flick);
				main.yRot = Mth.lerp(k, main.yRot, out * Mth.lerp(flick, -0.7F, 0.45F));
				main.zRot = Mth.lerp(k, main.zRot, out * 0.35F * flick);
				h.head.xRot = Mth.lerp(k, h.head.xRot, h.head.xRot - 0.25F);
				h.head.yRot = Mth.lerp(k, h.head.yRot, h.head.yRot - out * 0.35F);
			}
			case Emotes.KNOCK -> {
				// the fist up before the face, rapped forward twice
				float rap = 0.35F * Math.max(0.0F, Mth.sin((t - 3.0F) * 1.05F));
				main.xRot = Mth.lerp(k, main.xRot, -1.75F + (t > 3.0F && t < 15.0F ? rap : 0.0F));
				main.yRot = Mth.lerp(k, main.yRot, -out * 0.2F);
				main.zRot = Mth.lerp(k, main.zRot, 0.0F);
			}
			case Emotes.TIE_HAIR -> tieHair(h, t, length, main, off, out);
			// (the untie: the tie run back, quicker; the pull loosens it, the loops unwind and the hands spread to let it fall)
			case Emotes.UNTIE_HAIR -> {
				float tie = Emotes.TICKS[Emotes.TIE_HAIR - Emotes.SNAP];
				tieHair(h, tie * (1.0F - t / length), tie, main, off, out);
			}
			default -> {
			}
		}
	}

	/**
	 * The hair tie (Andy, 2026-12-12: "a gesture to tie your hair up like this villager did"): both hands go up behind the
	 * head, wide at first, and sweep in together to gather the hair at the back; the off hand holds it there while the main
	 * hand loops the tie round it three times; then both pull apart a little to snug it and come down. The head dips forward
	 * for it and lifts again with the pull. Its own easing: a slower reach up and let down than the other gestures'.
	 */
	private static void tieHair(HumanoidModel<?> h, float t, float length, ModelPart main, ModelPart off, float out) {
		float w = Math.min(smooth(t / 8.0F), smooth((length - t) / 7.0F));
		if (w <= 0.0F) {
			return;
		}
		// wide behind the head to begin with, swept in together as the hair is gathered
		float gather = smooth((t - 6.0F) / 10.0F);
		float across = Mth.lerp(gather, 0.25F, 0.6F), wide = Mth.lerp(gather, 0.7F, 0.38F);
		// the main hand's loops round the tail, faded in and out so they start and stop at rest
		float looping = Mth.sin(Mth.clamp((t - 18.0F) / 24.0F, 0.0F, 1.0F) * Mth.PI);
		float a = (t - 18.0F) * 0.8F;
		float loopX = 0.18F * Mth.sin(a) * looping, loopZ = 0.12F * Mth.cos(a) * looping;
		// the pull that snugs it, both hands out a little
		float pull = Mth.sin(Mth.clamp((t - 42.0F) / 6.0F, 0.0F, 1.0F) * Mth.PI);
		main.xRot = Mth.lerp(w, main.xRot, -2.8F + loopX + 0.15F * pull);
		main.yRot = Mth.lerp(w, main.yRot, -out * across);
		main.zRot = Mth.lerp(w, main.zRot, out * (wide + loopZ + 0.25F * pull));
		off.xRot = Mth.lerp(w, off.xRot, -2.8F + 0.15F * pull);
		off.yRot = Mth.lerp(w, off.yRot, out * across);
		off.zRot = Mth.lerp(w, off.zRot, -out * (wide + 0.25F * pull));
		h.head.xRot = Mth.lerp(w, h.head.xRot, h.head.xRot + 0.28F * gather - 0.12F * pull);
		h.head.zRot = Mth.lerp(w, h.head.zRot, h.head.zRot + out * 0.06F * looping);
	}

	/** Smoothstep of {@code x}, clamped to 0..1. */
	private static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
