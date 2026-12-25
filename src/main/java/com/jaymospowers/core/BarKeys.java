package com.jaymospowers.core;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Player;

/**
 * Powers' keys that can go on the RPG skill bar (Dege, 2026-12-13: "Any other skills should be able to go on the toolbar
 * as well"; picks page "Rebind and takedowns windows"), for Jaymo's Kingdoms' skill bar source, by reflection: each power
 * key ({@link #POWER} plus R, G, V, B, Z, C or X). They start hidden there; the player adds the ones they want on the
 * Skill Bar page. A bar key works the move on the client, as its own key would ({@code client.BarKeysClient}): the
 * server casts nothing. (The saved string stances' keys went with the old fight, 2026-12-25.)
 */
public final class BarKeys {
	public static final String POWER = "power_";
	/** The power keys, as the bar names them, in {@code client.ReadyMove#SLOTS}' order. */
	public static final String[] LETTERS = {"r", "g", "v", "b", "z", "c", "x"};

	private BarKeys() {
	}

	/** The keys {@code player} could have on the bar just now: every power key while they have a power (the client leaves out the ones not unlocked yet). */
	public static List<String> keys(Player player) {
		List<String> out = new ArrayList<>();
		if (Powers.of(player) != null) {
			for (String letter : LETTERS) {
				out.add(POWER + letter);
			}
		}
		return out;
	}
}
