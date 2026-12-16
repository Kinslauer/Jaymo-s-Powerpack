package com.jaymoskitchen.client.freerun;

import com.jaymoskitchen.freerun.KitchenFreerun;

/** The client half of Kitchen's freerunning ({@link KitchenFreerun}): keys, poses and the moves' own client ticks, in Powers' order. */
public final class KitchenFreerunClient {
	private KitchenFreerunClient() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		com.jaymoskitchen.pw.client.stamina.DodgeClient.init();
		com.jaymoskitchen.pw.client.KeyClashes.register();
		com.jaymoskitchen.pw.client.MountClimbPose.init();
		com.jaymoskitchen.pw.client.SeatSteps.init();
		com.jaymoskitchen.pw.client.CrawlTaps.init();
		com.jaymoskitchen.pw.client.LedgeClient.init();
		com.jaymoskitchen.pw.client.freerun.FreerunClient.init();
		com.jaymoskitchen.pw.client.freerun.CoreMotionClient.init();
		com.jaymoskitchen.pw.client.freerun.moves.RunMovesClient.init();
		com.jaymoskitchen.pw.client.freerun.CameraFollow.init();
		// over the shoulder on F7, O swaps shoulders (stands aside for Shoulder Surfing Reloaded)
		com.jaymoskitchen.pw.client.camera.ShoulderCamera.init();
		// First-person Model (bundled in the 26.4 jar) set up as in Reason: off in panoramas, its toggle key off F5/F6
		com.jaymoskitchen.pw.client.power.web.FirstPersonCompat.hideInPanoramas();
		com.jaymoskitchen.pw.client.FirstPersonKeys.init();
	}
}
