package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.gritshell.Gritshells;
import com.jaymoskingdoms.gritshell.ShellCrack;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.rpg_foundation.armor_api.client.ArmorRenderLayer;
import net.rpg_foundation.armor_api.client.ArmorRenderers;
import net.rpg_foundation.armor_api.client.GeoArmorRenderer;

/**
 * The worn Shell, on the Gritshell mod's shell armour model ({@code geo/gritshell_shell.geo.json}, MIT, art by Rofoo):
 * the whole shell skin, with the skin of its crack stage over it as it wears. Drawn by Armor Model API.
 */
final class ShellArmourLook {
	private ShellArmourLook() {
	}

	static net.minecraft.resources.Identifier skin(ShellCrack crack) {
		return JaymosKingdoms.id("textures/armor/gritshell_shell_" + crack.key + ".png");
	}

	static void register() {
		if (!FabricLoader.getInstance().isModLoaded("armor_model_api")) {
			return;
		}
		ArmorRenderLayer cracks = ctx -> {
			ShellCrack crack = ShellCrack.of(ctx.stack());
			if (crack != ShellCrack.NONE) {
				ctx.submit(RenderTypes.armorCutoutNoCull(skin(crack)), ctx.light(), -1, null);
			}
		};
		ArmorRenderers.register(GeoArmorRenderer.of(JaymosKingdoms.id("geo/gritshell_shell.geo.json"), skin(ShellCrack.NONE)).layer(cracks),
			Gritshells.SHELL);
	}
}
