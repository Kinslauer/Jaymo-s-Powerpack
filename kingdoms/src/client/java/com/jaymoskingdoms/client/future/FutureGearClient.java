package com.jaymoskingdoms.client.future;

import com.jaymoskingdoms.FutureGear;
import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.world.item.Item;
import net.rpg_foundation.armor_api.client.ArmorRenderers;
import net.rpg_foundation.armor_api.client.GeoArmorRenderer;

/**
 * The future's people's gear as worn ({@link FutureGear}): each piece's model ({@code geo/future/<model>.geo.json}) with
 * its skin ({@code textures/armor/future/<piece>.png}), drawn by Armor Model API. Powers' plate carrier, flat until now,
 * is drawn with the militia's olive carrier (Andy's pick: the same item and stats, a 3D look). Only called with Armor
 * Model API loaded.
 */
public final class FutureGearClient {
	private FutureGearClient() {
	}

	public static void register() {
		for (FutureGear.Piece piece : FutureGear.Piece.values()) {
			Item item = piece.item();
			if (item != null) {
				ArmorRenderers.register(GeoArmorRenderer.of(JaymosKingdoms.id("geo/future/" + piece.model + ".geo.json"),
					JaymosKingdoms.id("textures/armor/future/" + piece.id + ".png")), item);
			}
		}
		FutureGear.powersCarrier().ifPresent(carrier -> ArmorRenderers.register(GeoArmorRenderer.of(JaymosKingdoms.id("geo/future/plate_carrier.geo.json"),
			JaymosKingdoms.id("textures/armor/future/plate_carrier.png")), carrier));
	}
}
