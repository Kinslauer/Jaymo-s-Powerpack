package com.jaymospowers.client.finisher;

import com.jaymospowers.core.finisher.Ambushes;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.scene.Spots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Whom the spot you're in offers a takedown on ({@link Ambushes}), for the clicks and the hint: the one you look at, though
 * they're further off than a blow goes, or, where you couldn't be looking at them, the one on the hatch over you or past
 * your cover. Worked out once a tick and only with Shift down.
 */
public final class AmbushClient {
	/** How often the ones you aren't looking at are looked for (ticks). */
	private static final int ROUND_EVERY = 3;
	private static int at = -1;
	private static @Nullable LivingEntity now;

	private AmbushClient() {
	}

	public static @Nullable LivingEntity candidate(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isShiftKeyDown() || player.isSpectator() || Finishers.busy(player)) {
			now = null;
			at = -1;
			return null;
		}
		if (at == player.tickCount) {
			return now;
		}
		at = player.tickCount;
		LivingEntity seen = TakedownsClient.lookedAt(player, Spots.LINE_FAR);
		if (seen != null && offered(player, seen)) {
			now = seen;
		} else if (player.tickCount % ROUND_EVERY == 0) {
			now = Ambushes.unseenBy(player);
		} else if (now != null && (!now.isAlive() || !offered(player, now))) {
			now = null;
		}
		return now;
	}

	private static boolean offered(LocalPlayer player, LivingEntity body) {
		return Ambushes.offers(player, body, false) || Ambushes.offers(player, body, true);
	}
}
