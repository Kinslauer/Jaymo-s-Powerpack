package com.jaymoskitchen.pw.client.power.zfighter;

/**
 * Stand-in for Powers' impact-frame setting in Kitchen's port: Vanilla+ has no Z Fighter flash of its own, and Fiery
 * Combat's impact frames ({@code FieryFeedback}) stay on.
 */
public final class ZFighterImpactFramesClient {
	private ZFighterImpactFramesClient() {}

	public static boolean enabled() {
		return true;
	}
}
