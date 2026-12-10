package com.jaymoskitchen.pw.client.finisher;

import net.minecraft.client.Minecraft;

/** Stand-in for Powers' FinisherClient in Kitchen's port: Vanilla+ has none of it. */
public final class FinisherClient {
	private FinisherClient() {}

	public static boolean aimingAtHelpless(Minecraft minecraft) { return false; }
}
