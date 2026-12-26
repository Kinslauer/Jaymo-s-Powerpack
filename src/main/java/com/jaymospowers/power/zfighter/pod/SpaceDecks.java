package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.power.zfighter.farwatch.FarwatchStation;
import net.minecraft.world.entity.Entity;

/** Where in deep space there is air to breathe and weight under you: in the Farwatch's rock and on a trade stop's decks. */
public final class SpaceDecks {
	private SpaceDecks() {
	}

	public static boolean sheltered(Entity entity) {
		return FarwatchStation.inside(entity) || SpaceStops.inside(entity);
	}
}
