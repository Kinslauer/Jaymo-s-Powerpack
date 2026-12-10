package com.jaymoskitchen.pw.client.power.chrono;

import net.minecraft.client.player.LocalPlayer;

/** Stand-in for Powers' ChronoFlowClient in Kitchen's port: Vanilla+ has none of it. */
public final class ChronoFlowClient {
	private ChronoFlowClient() {}

	public static boolean ownsAttack(LocalPlayer player) { return false; }
}
