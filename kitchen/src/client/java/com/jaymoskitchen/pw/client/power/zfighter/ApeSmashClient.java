package com.jaymoskitchen.pw.client.power.zfighter;

import net.minecraft.client.Minecraft;

/** Stand-in for Powers' ApeSmashClient in Kitchen's port: Vanilla+ has none of it. */
public final class ApeSmashClient {
	private ApeSmashClient() {}

	public static boolean holdsAttack(Minecraft minecraft) { return false; }
}
