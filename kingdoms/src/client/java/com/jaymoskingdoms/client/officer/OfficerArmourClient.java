package com.jaymoskingdoms.client.officer;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.OfficerArmour;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.DyedItemColor;
import net.rpg_foundation.armor_api.client.ArmorRenderLayer;
import net.rpg_foundation.armor_api.client.ArmorRenderers;
import net.rpg_foundation.armor_api.client.GeoArmorRenderer;

/**
 * The officer's armour as worn ({@link OfficerArmour}): Mercenaries &amp; Artificers' Artillerist model
 * ({@code geo/officer.geo.json}, CC0) with each tier's skin ({@code textures/armor/officer_<tier>.png}), and over it the
 * stone, plume and trim ({@code officer_seal.png}) in the piece's dyed colour, the realm's. Drawn by Armor Model API.
 */
public final class OfficerArmourClient {
	private static final Identifier SEAL = JaymosKingdoms.id("textures/armor/officer_seal.png");

	private OfficerArmourClient() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("armor_model_api")) {
			return;
		}
		ArmorRenderLayer seal = ctx -> {
			DyedItemColor dyed = ctx.stack().get(DataComponents.DYED_COLOR);
			int rgb = dyed == null ? OfficerArmour.UNCOLOURED : dyed.rgb();
			ctx.submit(RenderTypes.armorCutoutNoCull(SEAL), ctx.light(), ARGB.opaque(rgb), null);
		};
		for (OfficerArmour.Tier tier : OfficerArmour.Tier.values()) {
			Item[] pieces = OfficerArmour.PIECES.get(tier).values().toArray(new Item[0]);
			ArmorRenderers.register(GeoArmorRenderer.of(JaymosKingdoms.id("geo/officer.geo.json"),
				JaymosKingdoms.id("textures/armor/officer_" + tier.name().toLowerCase(java.util.Locale.ROOT) + ".png")).layer(seal), pieces);
		}
	}
}
