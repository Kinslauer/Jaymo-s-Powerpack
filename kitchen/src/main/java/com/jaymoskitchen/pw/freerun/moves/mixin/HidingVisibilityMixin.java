package com.jaymoskitchen.pw.freerun.moves.mixin;

import com.jaymoskitchen.pw.freerun.moves.Hiding;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hiding in leaves or hay ({@link Hiding}): mobs barely see you. Targeting scales a mob's follow range by this, and
 * never below two blocks, so only one right beside you finds you.
 */
@Mixin(LivingEntity.class)
abstract class HidingVisibilityMixin {
	@ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
	private double jaymoskitchen$hidden(double seen, ServerLevel level, Entity targeting) {
		if ((Object)this instanceof Player player && Hiding.hidden(player)) {
			return 0.0;
		}
		return seen;
	}
}
