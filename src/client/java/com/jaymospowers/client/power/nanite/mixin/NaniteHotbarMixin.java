package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nano tools: when the hotbar slot you're on is empty and your hand is a nano tool, the slot shows the
 * tool (a nanite pick), so you can see it's there. Like the suit's armor slots, it's a picture,
 * not an item.
 */
@Mixin(Hud.class)
public abstract class NaniteHotbarMixin {
	private static final Identifier TOOL = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "hud/nanite_tool");

	@Inject(method = "extractItemHotbar", at = @At("TAIL"))
	private void nanotech$toolInHand(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker, final CallbackInfo ci) {
		final Player player = Minecraft.getInstance().player;
		if (player == null || Minecraft.getInstance().getCameraEntity() != player || !player.getMainHandItem().isEmpty() || !NanoTools.on(player)) {
			return;
		}
		final int x = graphics.guiWidth() / 2 - 90 + player.getInventory().getSelectedSlot() * 20 + 2;
		final int y = graphics.guiHeight() - 16 - 3;
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, TOOL, x, y, 16, 16, 0.8F);
	}
}
