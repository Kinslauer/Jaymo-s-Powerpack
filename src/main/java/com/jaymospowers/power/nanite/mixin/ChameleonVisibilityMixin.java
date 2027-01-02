package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.ChameleonRules;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A blended-in chameleon is stealth cover (Andy's nanite pick G4), as the Rig's cloak is: the share of a mob's sight range
 * it's seen at is cut, and Kingdoms' Senses (light, sneaking, the view cone) multiply on top, so it hides better still in
 * the dark or behind a mob's back. Up close a mob still makes it out (ChameleonRules.lost).
 */
@Mixin(LivingEntity.class)
abstract class ChameleonVisibilityMixin {
	/** The share of sight a blended-in body is seen at. */
	private static final double BLENDED = 0.3;

	@ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
	private double nanotech$chameleonCover(double seen, ServerLevel level, Entity targeting) {
		if ((Object) this instanceof Player player && ChameleonRules.blending(player)) {
			return seen * BLENDED;
		}
		return seen;
	}
}
