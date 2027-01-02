package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktidePower;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Veil, and the shade: mobs only notice a Darktide user gone dark within the veil's range (their follow range is scaled down to it). */
@Mixin(LivingEntity.class)
abstract class DarktideVisibilityMixin {
	@ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
	private double jaymospowers$darktideVeil(double seen, ServerLevel level, Entity targeting) {
		if (!((Object) this instanceof Player player) || !(targeting instanceof LivingEntity looker)) {
			return seen;
		}
		double follow = looker.getAttributes().hasAttribute(Attributes.FOLLOW_RANGE) ? looker.getAttributeValue(Attributes.FOLLOW_RANGE) : 16.0;
		double range = DarktidePower.veilRange(player, follow);
		if (range < 0.0) {
			return seen;
		}
		if (follow > range) {
			return seen * range / follow;
		}
		return seen;
	}
}
