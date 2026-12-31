package com.jaymoskingdoms.client.mixin.mca;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.Config;
import net.conczin.mca.MCAClient;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * MCA leaves first-person arms alone when First-person Model is installed, since that mod shows your body's arms instead.
 * But it hands some things back to the usual first-person hands (guns, muskets, the fishing rod, maps), and then nobody drew
 * your arm. First-person Model cancels those hands itself whenever it shows the body, so MCA may always draw them when asked.
 * The other mods on MCA's list are still minded.
 */
@Mixin(value = MCAClient.class, remap = false)
abstract class McaFirstPersonArmsMixin {
	@ModifyReturnValue(method = "renderArms", at = @At("RETURN"), require = 0)
	private static boolean jaymoskingdoms$besideFirstPersonModel(boolean draws, UUID uuid, String key) {
		if (draws || !MCAClient.useVillagerRenderer(uuid)) {
			return draws;
		}
		for (Map.Entry<String, String> entry : Config.getInstance().playerRendererBlacklist.entrySet()) {
			if (!"firstperson".equals(entry.getKey()) && ("arms".equals(entry.getValue()) || key.equals(entry.getValue()))
				&& FabricLoader.getInstance().isModLoaded(entry.getKey())) {
				return false;
			}
		}
		return true;
	}
}
