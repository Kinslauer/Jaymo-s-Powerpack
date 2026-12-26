package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two foes of the Blossom land have a bar of their own, theblackchimera's ({@code kingdoms/art/pyre_keeper-CREDITS.md}), told by
 * the name on it; every other bar is the game's.
 */
@Mixin(BossHealthOverlay.class)
abstract class BossBarArtMixin {
	/** His bars are a little shorter than the game's (182): each sits in the middle of that. */
	@Unique
	private static final int jaymoskingdoms$WIDTH = 174, jaymoskingdoms$HEIGHT = 5, jaymoskingdoms$IN = 4;
	@Unique
	private static final Map<String, Identifier[]> jaymoskingdoms$BARS = Map.of(
		"entity.jaymoskingdoms.pyre_keeper", jaymoskingdoms$bar("pyre_keeper"),
		"boss.jaymoskingdoms.outlaw_lord", jaymoskingdoms$bar("outlaw_lord"));

	@Unique
	private static Identifier[] jaymoskingdoms$bar(String name) {
		return new Identifier[] {JaymosKingdoms.id("boss_bar/" + name + "_background"), JaymosKingdoms.id("boss_bar/" + name + "_progress")};
	}

	@Inject(method = "extractBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/world/BossEvent;)V", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$ownArt(GuiGraphicsExtractor graphics, int x, int y, BossEvent event, CallbackInfo ci) {
		Identifier[] art = event.getName().getContents() instanceof TranslatableContents named ? jaymoskingdoms$BARS.get(named.getKey()) : null;
		if (art == null) {
			return;
		}
		ci.cancel();
		int left = x + jaymoskingdoms$IN, full = Math.round(event.getProgress() * jaymoskingdoms$WIDTH);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, art[0], left, y, jaymoskingdoms$WIDTH, jaymoskingdoms$HEIGHT);
		if (full > 0) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, art[1], jaymoskingdoms$WIDTH, jaymoskingdoms$HEIGHT, 0, 0, left, y, full, jaymoskingdoms$HEIGHT);
		}
	}
}
