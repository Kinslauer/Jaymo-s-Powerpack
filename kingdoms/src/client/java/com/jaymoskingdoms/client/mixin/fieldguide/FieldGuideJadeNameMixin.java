package com.jaymoskingdoms.client.mixin.fieldguide;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Jade names only what you know (Andy's pick): Field Guide already puts a creature with no page under a stand-in name in
 * Jade's panel (its {@code hideUndiscoveredInJade}, set by Powers' FieldGuidePreset); the stand-in is ours, "Unknown beast",
 * rather than its "???". People have no pages ({@link com.jaymoskingdoms.fieldguide.Chapters}), so they are left to
 * Introductions.
 */
@Mixin(targets = "com.evandev.fieldguide.compat.jade.JadeCompat", remap = false)
abstract class FieldGuideJadeNameMixin {
	@ModifyArg(method = "onTooltipCollected", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/chat/Component;translatable(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;"), index = 0)
	private static String jaymoskingdoms$unknownBeast(String key) {
		return "fieldguide.undiscovered".equals(key) ? "jade.jaymoskingdoms.unknown_beast" : key;
	}
}
