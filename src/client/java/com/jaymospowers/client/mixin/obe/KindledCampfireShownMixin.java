package com.jaymospowers.client.mixin.obe;

import com.jaymospowers.ground.Kindling;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Optimized block entities (LGPL-3, maDU59, shipped unchanged) never draws a campfire with no food on it, so the bundle of
 * {@link Kindling} tucked in one couldn't be seen. One with a bundle in it is drawn. Skipped when the mod isn't there or its
 * code has changed.
 */
@Pseudo
@Mixin(targets = "fr.madu59.obe.client.renderer.blockentity.SpecialBlockEntityRenderingManager", remap = false)
abstract class KindledCampfireShownMixin {
	@ModifyReturnValue(method = "shouldSkipRendering", require = 0, remap = false, at = @At("RETURN"))
	private static boolean jaymospowers$kindlingIsSeen(boolean skipped, BlockEntity entity) {
		return skipped && !(entity instanceof CampfireBlockEntity && entity.hasAttached(Kindling.KINDLED));
	}
}
