package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.jaymospowers.client.power.nanite.look.ScanPulse;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Creatures your scan pulse found, and ones you've tagged, glow through walls (only on your screen). */
@Mixin(Minecraft.class)
public abstract class ScanGlowMixin {
	@ModifyReturnValue(method = "shouldEntityAppearGlowing", at = @At("RETURN"))
	private boolean nanotech$scanned(final boolean original, @Local(argsOnly = true) final Entity entity) {
		return original || ScanPulse.lit(entity) || com.jaymospowers.client.power.nanite.gadget.TrackerClient.tagged(entity);
	}
}
