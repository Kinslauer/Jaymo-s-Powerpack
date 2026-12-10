package com.jaymospowers.core;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.player.Player;

/**
 * What a night's sleep is worth, from Jaymo's Kingdoms' floor sleep (Andy, 2026-12-09: "no benefits for a nights sleep unless
 * near a fire"): 1 in a bed, half on the floor by a fire, nothing on the floor away from one. Without Kingdoms every night is
 * a bed's.
 */
public final class NightRest {
	private NightRest() {
	}

	/** The night {@code player} sleeps (or just woke from): 1 a bed's, 0.5 the floor by a fire, 0 the floor away from one. */
	@SuppressWarnings("unchecked")
	public static float strength(Player player) {
		Object f = FabricLoader.getInstance().getObjectShare().get("jaymoskingdoms:night_strength");
		return f instanceof java.util.function.ToDoubleFunction<?> s ? (float) ((java.util.function.ToDoubleFunction<Player>) s).applyAsDouble(player) : 1.0F;
	}

	/**
	 * Whether this night clears what a bed night clears outright (a beating, a refill, a cure): every bed night, every second
	 * floor night by a fire, never one away from a fire.
	 */
	@SuppressWarnings("unchecked")
	public static boolean clears(Player player) {
		Object f = FabricLoader.getInstance().getObjectShare().get("jaymoskingdoms:night_clears");
		return !(f instanceof java.util.function.Predicate<?> p) || ((java.util.function.Predicate<Player>) p).test(player);
	}
}
