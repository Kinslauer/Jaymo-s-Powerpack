package com.jaymoskingdoms.client.mixin.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.gritshell.Mudding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Muddy hearts: while the gritshell's mud is on you, your plain hearts are drawn in the Gritshell mod's swampy heart
 * (poisoned, withered, frozen and absorbing hearts and the empty containers stay as they are).
 */
@Mixin(Hud.class)
abstract class HudSwampyHeartMixin {
	@ModifyArg(method = "extractHeart", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"),
		index = 1)
	private Identifier jaymoskingdoms$swampy(Identifier sprite) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !Mudding.heartsMucky(minecraft.player) || !"minecraft".equals(sprite.getNamespace())) {
			return sprite;
		}
		String path = sprite.getPath();
		return switch (path) {
			case "hud/heart/full", "hud/heart/hardcore_full" -> JaymosKingdoms.id("gritshell/swampy_heart_full");
			case "hud/heart/half", "hud/heart/hardcore_half" -> JaymosKingdoms.id("gritshell/swampy_heart_half");
			case "hud/heart/full_blinking", "hud/heart/hardcore_full_blinking" -> JaymosKingdoms.id("gritshell/swampy_heart_full_blinking");
			case "hud/heart/half_blinking", "hud/heart/hardcore_half_blinking" -> JaymosKingdoms.id("gritshell/swampy_heart_half_blinking");
			default -> sprite;
		};
	}
}
