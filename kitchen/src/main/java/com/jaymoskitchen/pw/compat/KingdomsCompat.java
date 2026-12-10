package com.jaymoskitchen.pw.compat;

import org.jspecify.annotations.Nullable;

/** Stand-in for Powers' Kingdoms bridge: Kitchen's freerunning runs only without Powers (and so without Kingdoms). */
public final class KingdomsCompat {
	private KingdomsCompat() {
	}

	public static @Nullable Object call(String cls, String method, Class<?>[] types, @Nullable Object otherwise, Object... args) {
		return otherwise;
	}

	public static boolean spiritOut(net.minecraft.world.entity.player.Player player) {
		return false;
	}

	public static boolean hasEffect(net.minecraft.world.entity.LivingEntity entity, String effect) {
		return false;
	}

	public static boolean startBatCloud(net.minecraft.server.level.ServerPlayer player, Object how) {
		return false;
	}

	public static boolean knowsForms(net.minecraft.world.entity.player.Player player) {
		return false;
	}

	/** Kingdoms' villagers hearing a gesture: Kitchen has none to hear it. */
	public static void emoteHeard(net.minecraft.server.level.ServerPlayer player, String emote) {
	}

	/** Kingdoms' villagers reading an expression: Kitchen has none to read it. */
	public static void expressed(net.minecraft.server.level.ServerPlayer player, String expression, String topic, Object how) {
	}
}
