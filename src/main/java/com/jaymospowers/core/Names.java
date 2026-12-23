package com.jaymospowers.core;

import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (2026-12-23) Andy: "there should also be no mention of player names. only ever the custom, randomized if they default".
 * {@link Entity#getName()} is a player's account name, so a line, a label or a record that names someone goes through
 * here instead: a player by their display name (with Jaymo's Kingdoms, the character name they picked in MCA's creator,
 * or the random one they were given for keeping their username; a costume's while masked), anyone else by their own.
 * Commands and the server log still use account names.
 */
public final class Names {
	/**
	 * Set by Jaymo's Kingdoms ({@code PowersCompat.shipWalls}): a player's own character name, mask or no mask (what an
	 * unmasking reveals). Without Kingdoms there is none but the account name.
	 */
	public static @Nullable Function<Player, Component> trueName;

	private Names() {
	}

	/** Who {@code player} really is, under any mask: their character's name (with Kingdoms), never shown as their account name otherwise. */
	public static Component real(Player player) {
		Function<Player, Component> hook = trueName;
		return hook != null ? hook.apply(player) : player.getName();
	}

	/** What to call {@code e} in anything shown: never a player's account name. */
	public static Component of(Entity e) {
		return e instanceof Player p ? p.getDisplayName() : e.getName();
	}

	/** {@link #of} as plain text, for names kept in records (an owner, a maker, a catch's angler). */
	public static String plain(Entity e) {
		return of(e).getString();
	}
}
