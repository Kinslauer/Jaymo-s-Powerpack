package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.combat.HitShare;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * The share of the last blow that got through its target's armour ({@link HitShare}), kept a moment so the camera kick
 * Combo Clash plays for that blow ({@code HitFeelMixin}) can be as heavy as the blow got: a blow armour turned kicks the
 * camera less (down to {@link #LEAST_KICK} of it), one that went clean through kicks it fully.
 */
public final class HitShareClient {
	/** A blow the armour turned completely still kicks this share. */
	static final float LEAST_KICK = 0.3F;
	/** A share heard this long ago (ms) belongs to an older blow. */
	static final long FRESH_MS = 400L;

	private static int target = -1;
	private static float share = 1.0F;
	private static long at;

	private HitShareClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(HitShare.Share.TYPE, (payload, context) -> context.client().execute(() -> {
			target = payload.target();
			share = payload.share();
			at = System.currentTimeMillis();
		}));
	}

	/** How much of its kick a blow just felt landing on {@code struck} keeps: 1 unless armour turned some of it. */
	public static float kick(int struck) {
		if (struck != target || System.currentTimeMillis() - at > FRESH_MS) {
			return 1.0F;
		}
		return LEAST_KICK + (1.0F - LEAST_KICK) * share;
	}
}
