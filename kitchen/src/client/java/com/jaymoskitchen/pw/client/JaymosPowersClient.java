package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.client.KeyMapping;

/** Stand-in for Powers' client entry: the freerun keys sit in Kitchen's own "Moves" group in the controls. */
public final class JaymosPowersClient {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(JaymosKitchen.id("moves"));

	private JaymosPowersClient() {
	}
}
