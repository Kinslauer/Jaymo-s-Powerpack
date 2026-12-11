package com.jaymoskitchen.client.fishing;

import com.jaymoskitchen.freerun.KitchenFreerun;

/** The client half of {@link com.jaymoskitchen.fishing.KitchenFishing}: off with Powers installed. */
public final class KitchenFishingClient {
	private KitchenFishingClient() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		com.jaymoskitchen.pw.client.fishing.FishingRealClient.init();
	}
}
