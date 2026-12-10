package com.jaymoskingdoms.client.mixin.fieldguide;

import com.jaymoskingdoms.Temperaments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import snownee.jade.api.Accessor;
import snownee.jade.api.EntityAccessor;

/**
 * Jade names only what you know (Andy's pick): Field Guide already puts a creature with no page under a stand-in name in
 * Jade's panel (its {@code hideUndiscoveredInJade}, set by Powers' FieldGuidePreset); the stand-in is ours, "Unknown beast",
 * rather than its "???". People have no pages ({@link com.jaymoskingdoms.fieldguide.Chapters}), so they are left to
 * Introductions.
 * <p>
 * Andy (2026-12-08): a Brinholm hunter, an MCA man, showed as "Unknown beast" ("definetly not a beast"): MCA's villagers
 * weren't in the people tag, so the guide gave them a page and hid them. They are now; and whatever the tags say, a person
 * (a villager, a townsman, an illager, a witch, a piglin, a trader: {@link Temperaments#humanoid}) is never hidden as a beast.
 */
@Mixin(targets = "com.evandev.fieldguide.compat.jade.JadeCompat", remap = false)
abstract class FieldGuideJadeNameMixin {
	@ModifyArg(method = "onTooltipCollected", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/network/chat/Component;translatable(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;"), index = 0)
	private static String jaymoskingdoms$unknownBeast(String key) {
		return "fieldguide.undiscovered".equals(key) ? "jade.jaymoskingdoms.unknown_beast" : key;
	}

	@Inject(method = "isLocked", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$peopleNotBeasts(Accessor<?> accessor, CallbackInfoReturnable<Boolean> cir) {
		if (accessor instanceof EntityAccessor e && Temperaments.humanoid(e.getEntity())) {
			cir.setReturnValue(false);
		}
	}
}
