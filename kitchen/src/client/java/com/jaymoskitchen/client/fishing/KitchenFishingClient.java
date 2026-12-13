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
		// (Andy, 2026-12-13) attack with a fish or a small animal hung by the tail: a click shakes it, a hold kills it
		com.jaymoskitchen.pw.client.TailHoldClient.init();
	}
}
