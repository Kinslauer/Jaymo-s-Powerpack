package com.jaymospowers.client.armory;

import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.wounds.Downed;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Lying on your back with a gun, your own view shows your body's own arms and guns, as everyone else sees them. Andy (2026-12-31): "you
 * see how the arms are visible beside the body, then the flintlocks are drawn much smaller above the torso. They should be consistent with
 * the third person player model". Down the sights or reloading, TaCZ's close-up is back: that's where the sights and the hands' work are.
 */
public final class GunOnBack {
	/** Worked out once a tick: First-person Model asks each time the held item is read, so asking after the item there would never end. */
	private static boolean shown;

	private GunOnBack() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> shown = now(client.player));
	}

	/** Whether that's how your guns are drawn now. */
	public static boolean shown() {
		return shown;
	}

	private static boolean now(@Nullable LocalPlayer player) {
		return player != null && TaczFirstPerson.holdingGun(player) && Crawl.supine(player) && !Downed.isDowned(player) && FirstPersonCompat.bodyShown()
			&& !TaczOneHand.reloading(player) && (TaczOneHand.brace(player.getMainHandItem(), player.getOffhandItem()) || !GunHandling.aimingDownSights(player));
	}
}
