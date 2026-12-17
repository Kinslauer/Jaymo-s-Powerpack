package com.jaymospowers.combat;

import com.jaymospowers.core.Powers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Player;

/**
 * Powers' keys that can go on the RPG skill bar (Dege, 2026-12-13: "Any other skills should be able to go on the toolbar
 * as well"; picks page "Rebind and takedowns windows"), for Jaymo's Kingdoms' skill bar source, by reflection: each power
 * key ({@link #POWER} plus R, G, V, B, Z, C or X) and each saved stance ({@link #STANCE} plus 1 to 4). (The Takedowns
 * window's key is gone with the window, Andy, 2026-12-17: kill and spare are Shift + left and right click.) They start hidden there; the player adds the ones they want on the Skill Bar page. A bar
 * key works the move on the client, as its own key would ({@code client.BarKeysClient}): the server casts nothing.
 */
public final class BarKeys {
	public static final String POWER = "power_", STANCE = "stance_";
	/** The power keys, as the bar names them, in {@code client.ReadyMove#SLOTS}' order. */
	public static final String[] LETTERS = {"r", "g", "v", "b", "z", "c", "x"};

	private BarKeys() {
	}

	/**
	 * The keys {@code player} could have on the bar just now: every power key while they have a power (the client leaves
	 * out the ones not unlocked yet), and each stance they've saved.
	 */
	public static List<String> keys(Player player) {
		List<String> out = new ArrayList<>();
		if (Powers.of(player) != null) {
			for (String letter : LETTERS) {
				out.add(POWER + letter);
			}
		}
		for (int place = 0; place < StringStances.MAX; place++) {
			if (StringStances.stance(player, place) != null) {
				out.add(STANCE + (place + 1));
			}
		}
		return out;
	}
}
