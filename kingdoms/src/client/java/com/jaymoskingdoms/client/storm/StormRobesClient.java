package com.jaymoskingdoms.client.storm;

import com.jaymoskingdoms.storm.StormGear;
import com.jaymoskingdoms.storm.StormSpells;
import net.minecraft.world.item.Item;
import net.rpg_foundation.armor_api.client.ArmorRenderers;
import net.rpg_foundation.armor_api.client.GeoArmorRenderer;

/**
 * The storm robes as worn: each set's model ({@code geo/<robe>.geo.json}) and texture ({@code textures/armor/<robe>.png}),
 * with its glowing threads ({@code _glowmask}), drawn by Armor Model API. Called only when Armor Model API and Spell Engine
 * are both there ({@link StormClient}). Ported from Stormcaller's armour renderers (MIT, Drehverschluss).
 */
final class StormRobesClient {
	private StormRobesClient() {
	}

	static void register() {
		for (String robe : new String[] {"lightning_robe", "netherite_lightning_robe", "fulgurite_robe", "stormweave_robe"}) {
			Item[] pieces = StormGear.robe(robe).toArray(new Item[0]);
			if (pieces.length > 0) {
				ArmorRenderers.register(GeoArmorRenderer.of(StormSpells.id("geo/" + robe + ".geo.json"),
					StormSpells.id("textures/armor/" + robe + ".png")).glow(), pieces);
			}
		}
	}
}
