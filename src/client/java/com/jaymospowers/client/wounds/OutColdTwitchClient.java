package com.jaymospowers.client.wounds;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.wounds.OutColdTwitch;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Out cold, your keys twitch your body ({@link OutColdTwitch}): the press is caught as the game takes it
 * ({@code OutColdTwitchKeysMixin}), twitched here at once and sent on; others' twitches come back from the server. The
 * lying pose ({@code CrawlPose}) and the sit against a wall ({@link WallSit}) lay each twitch over the limp body.
 */
public final class OutColdTwitchClient {
	// ===== the knobs ================================================================================================
	/** How long a twitch takes, in and back out (milliseconds): a quick jerk, then easing back to limp. */
	static final float TWITCH_MS = 380.0F;
	/** How far each part jerks at the twitch's height (radians). */
	static final float HEAD_JERK = 0.35F, LEG_JERK = 0.45F, LEGS_JERK = 0.3F, SHOULDER_JERK = 0.25F, HAND_JERK = 0.45F;
	// ================================================================================================================

	/** Each body's twitches (entity id): when each part last started, by {@link OutColdTwitch.Part} (ms, 0 never). */
	private static final Map<Integer, long[]> TWITCHES = new HashMap<>();

	private OutColdTwitchClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(OutColdTwitch.Twitched.TYPE, (payload, context) -> start(payload.entity(), payload.part()));
		ClientTickEvents.END_CLIENT_TICK.register(OutColdTwitchClient::tick);
	}

	/** A key pressed ({@code KeyMapping.click}): out cold, the part it moves twitches, here and for everyone who sees you. */
	public static void pressed(InputConstants.Key key) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || !DownedOrbit.outCold(player)) {
			return;
		}
		OutColdTwitch.Part part = partFor(minecraft.options, key);
		if (part == null) {
			return;
		}
		start(player.getId(), (byte) part.ordinal());
		if (ClientPlayNetworking.canSend(OutColdTwitch.Press.TYPE)) {
			ClientPlayNetworking.send(new OutColdTwitch.Press((byte) part.ordinal()));
		}
	}

	/** The part {@code key} moves: forward the head, back both legs, left and right that leg, Jump the shoulders, attack and use the hands. */
	private static OutColdTwitch.@Nullable Part partFor(Options options, InputConstants.Key key) {
		if (bound(options.keyUp, key)) {
			return OutColdTwitch.Part.HEAD;
		}
		if (bound(options.keyDown, key)) {
			return OutColdTwitch.Part.LEGS;
		}
		if (bound(options.keyLeft, key)) {
			return OutColdTwitch.Part.LEFT_LEG;
		}
		if (bound(options.keyRight, key)) {
			return OutColdTwitch.Part.RIGHT_LEG;
		}
		if (bound(options.keyJump, key)) {
			return OutColdTwitch.Part.SHOULDERS;
		}
		if (bound(options.keyAttack, key)) {
			return OutColdTwitch.Part.LEFT_HAND;
		}
		if (bound(options.keyUse, key)) {
			return OutColdTwitch.Part.RIGHT_HAND;
		}
		return null;
	}

	private static boolean bound(KeyMapping mapping, InputConstants.Key key) {
		return KeyMappingHelper.getBoundKeyOf(mapping).equals(key);
	}

	private static void start(int entity, byte part) {
		if (part < 0 || part >= OutColdTwitch.Part.values().length) {
			return;
		}
		TWITCHES.computeIfAbsent(entity, id -> new long[OutColdTwitch.Part.values().length])[part] = Util.getMillis();
	}

	/** Twitches long over are forgotten; all of them on leaving a world. */
	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			TWITCHES.clear();
			return;
		}
		long now = Util.getMillis();
		for (Iterator<long[]> it = TWITCHES.values().iterator(); it.hasNext();) {
			boolean live = false;
			for (long at : it.next()) {
				live |= at != 0L && now - at < TWITCH_MS;
			}
			if (!live) {
				it.remove();
			}
		}
	}

	/** How far into its jerk this body's {@code part} is now (0 to 1): up fast, held a moment, eased back. */
	static float amount(long[] starts, OutColdTwitch.Part part, long now) {
		long at = starts[part.ordinal()];
		if (at == 0L) {
			return 0.0F;
		}
		float t = (now - at) / TWITCH_MS;
		return t < 0.0F || t >= 1.0F ? 0.0F : PoseBlend.bump(t, 0.0F, 0.12F, 0.25F, 1.0F);
	}

	/** Lays the twitches of body {@code id} over its limp pose {@code f} (past the springs, so they snap). */
	public static void shake(PoseBlend.Frame f, int id) {
		long[] starts = TWITCHES.get(id);
		if (starts == null) {
			return;
		}
		long now = Util.getMillis();
		float head = amount(starts, OutColdTwitch.Part.HEAD, now);
		float legs = amount(starts, OutColdTwitch.Part.LEGS, now);
		float leftLeg = amount(starts, OutColdTwitch.Part.LEFT_LEG, now);
		float rightLeg = amount(starts, OutColdTwitch.Part.RIGHT_LEG, now);
		float shoulders = amount(starts, OutColdTwitch.Part.SHOULDERS, now);
		float leftHand = amount(starts, OutColdTwitch.Part.LEFT_HAND, now);
		float rightHand = amount(starts, OutColdTwitch.Part.RIGHT_HAND, now);
		// the head lifts and jerks a little round (and with the shoulders)
		f.shake(PoseBlend.HEAD, -HEAD_JERK * head - SHOULDER_JERK * 0.5F * shoulders);
		f.shake(PoseBlend.HEAD + 1, HEAD_JERK * 0.4F * head);
		// the knees draw up
		f.shake(PoseBlend.LEFT_LEG, -LEG_JERK * leftLeg - LEGS_JERK * legs);
		f.shake(PoseBlend.RIGHT_LEG, -LEG_JERK * rightLeg - LEGS_JERK * legs);
		f.shake(PoseBlend.LEFT_LEG + 2, -0.15F * leftLeg);
		f.shake(PoseBlend.RIGHT_LEG + 2, 0.15F * rightLeg);
		// the shoulders hunch: both arms jerk in toward the body
		f.shake(PoseBlend.LEFT_ARM + 2, SHOULDER_JERK * shoulders);
		f.shake(PoseBlend.RIGHT_ARM + 2, -SHOULDER_JERK * shoulders);
		// a hand jerks up off the ground
		f.shake(PoseBlend.LEFT_ARM, -HAND_JERK * leftHand);
		f.shake(PoseBlend.LEFT_ARM + 2, -0.15F * leftHand);
		f.shake(PoseBlend.RIGHT_ARM, -HAND_JERK * rightHand);
		f.shake(PoseBlend.RIGHT_ARM + 2, 0.15F * rightHand);
	}
}
