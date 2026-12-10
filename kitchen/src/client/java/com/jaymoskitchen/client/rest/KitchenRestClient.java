package com.jaymoskitchen.client.rest;

import com.jaymoskitchen.freerun.KitchenFreerun;

/** The client's side of {@link com.jaymoskitchen.rest.KitchenRest}: the ] key and wheel, emotes and expressions, a shared bed. */
public final class KitchenRestClient {
	private KitchenRestClient() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		com.jaymoskitchen.pw.client.hud.HudBars.init();
		com.jaymoskitchen.pw.client.MeditateClient.init();
		com.jaymoskitchen.pw.client.ExpressionBuild.init();
		com.jaymoskitchen.pw.client.hud.BirdCallHud.init();
		CuddleClient.init();
	}
}
