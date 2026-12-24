package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.climate.BodyHeat;
import com.jaymoskitchen.climate.ColdHands;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Iced hearts (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's frozen hearts, by Mikul, written afresh): while you're
 * freezing, the first hearts of your health bar are drawn in the game's own frozen hearts, more the deeper the cold, up to
 * {@link ColdHands#ICED_HEARTS} of the bar ({@link ColdHands#depth}); those hearts heal slower too (on the server). Which
 * heart is being drawn comes from where it is drawn: ten to a row from the bar's left end, rows stacked up from the bar's
 * place over the hotbar, as the game lays them out. Only plain hearts are iced: poisoned, withered, absorbing hearts and
 * the empty containers stay as they are.
 */
@Mixin(Hud.class)
abstract class FrozenHeartsMixin {
	@ModifyArg(method = "extractHeart", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"),
		index = 1)
	private Identifier jaymoskitchen$iced(RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !"minecraft".equals(sprite.getNamespace())) {
			return sprite;
		}
		String path = sprite.getPath();
		if (!path.startsWith("hud/heart/full") && !path.startsWith("hud/heart/half") && !path.startsWith("hud/heart/hardcore_")) {
			return sprite;
		}
		float depth = ColdHands.depth(BodyHeat.body(player));
		if (depth <= 0.0F) {
			return sprite;
		}
		float maxHealth = Math.max(player.getMaxHealth(), player.getHealth());
		int iced = Mth.ceil(maxHealth * ColdHands.ICED_HEARTS * depth / 2.0F);
		if (iced <= 0) {
			return sprite;
		}
		// which heart this is, from where the game draws it
		int left = minecraft.getWindow().getGuiScaledWidth() / 2 - 91;
		int top = minecraft.getWindow().getGuiScaledHeight() - 39;
		int rows = Mth.ceil((maxHealth + Mth.ceil(player.getAbsorptionAmount())) / 2.0F / 10.0F);
		int rowHeight = Math.max(10 - (rows - 2), 3);
		int column = Mth.clamp(Math.floorDiv(x - left + 2, 8), 0, 9);
		int row = Math.max(0, Math.round((top - y) / (float) rowHeight));
		if (row * 10 + column >= iced) {
			return sprite;
		}
		// hud/heart/full -> hud/heart/frozen_full, hud/heart/hardcore_half_blinking -> hud/heart/frozen_hardcore_half_blinking
		return Identifier.withDefaultNamespace("hud/heart/frozen_" + path.substring("hud/heart/".length()));
	}
}
