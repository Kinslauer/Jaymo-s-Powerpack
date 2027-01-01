package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.player.gear.GearDemands;
import com.jaymoskingdoms.player.gear.WeaponNeeds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (Weapon requirements, {@link GearDemands}) An archer short of what their bow asks draws it slower: the time it was held
 * counts for {@link WeaponNeeds#SHORT_PACE} less toward a full draw.
 */
@Mixin(BowItem.class)
abstract class BowDrawMixin {
	@WrapOperation(method = "releaseUsing", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/BowItem;getPowerForTime(I)F"))
	private float jaymoskingdoms$shortDraw(int ticks, Operation<Float> original, @Local(argsOnly = true) ItemStack bow,
		@Local(argsOnly = true) LivingEntity archer) {
		return original.call(GearDemands.shortWith(archer, bow) ? Math.round(ticks / WeaponNeeds.SHORT_PACE) : ticks);
	}
}
