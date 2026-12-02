package com.jaymoskingdoms.client.bosses;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.titans.Element;
import com.jaymoskingdoms.titans.TitanArmour;
import net.rpg_foundation.armor_api.client.ArmorRenderers;
import net.rpg_foundation.armor_api.client.GeoArmorRenderer;

/**
 * The Titan armour as worn: the source's model ({@code geo/titan_armour.geo.json}, its stage two and three parts in
 * {@code titan_armour_stage2} and {@code _stage3}, which a piece names on itself as it climbs) with each element's skin
 * ({@code textures/armor/titan_armour_<element>.png}) and its glow ({@code _glowmask}), drawn by Armor Model API. Called only
 * when Armor Model API is there ({@link TitansClient}). Model and skins ported from Celestial Ascent by lonitys (GNU GPL v3).
 */
final class TitanArmourClient {
	private TitanArmourClient() {
	}

	static void register() {
		for (Element element : Element.values()) {
			ArmorRenderers.register(GeoArmorRenderer.of(JaymosKingdoms.id("geo/titan_armour.geo.json"),
				JaymosKingdoms.id("textures/armor/titan_armour_" + element.key + ".png")).glow(), TitanArmour.ITEMS.get(element));
		}
	}
}
