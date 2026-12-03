package com.jaymospowers.client;

import com.jaymospowers.core.Emotes;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.arsenal.ArsenalPower;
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
 * you (an Arsenal's is its own, {@link #showman}); the clap, both hands up in front of the chest, snapped together at each clap and opening again; the whistle, the
 * main hand's fingers at the lips, the head tipped up a little; and the gestures from snap to stomp ({@link #gesture}).
 * Read onto the render state with the meditating pose, and
 * laid on right after it.
 */
public final class EmotePose {
	/** How far into the wave (ticks), or none. */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymospowers:emote");
	/** How far into the taunt's beckon (ticks), or none. */
	public static final RenderStateDataKey<Float> BECKON = RenderStateDataKey.create(() -> "jaymospowers:beckon");
	/** The taunter is an Arsenal: the beckon is the showman's ({@link #showman}). */
	public static final RenderStateDataKey<Boolean> SHOWMAN = RenderStateDataKey.create(() -> "jaymospowers:showman");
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
		state.setData(SHOWMAN, b >= 0.0F && Powers.has((Player) entity, ArsenalPower.INSTANCE) ? Boolean.TRUE : null);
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
			if (state.getData(SHOWMAN) != null) {
				showman(h, beckon);
			} else {
				beckon(h, state, beckon);
			}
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
	 * and stamped down).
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
			default -> {
			}
		}
	}
}
