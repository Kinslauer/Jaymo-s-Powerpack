package com.jaymospowers.mixin;

import com.jaymospowers.fight.Shields;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Right click passes a shield by ({@link Shields#keyOnly}), so the other hand's item gets the click. */
@Mixin(Item.class)
abstract class ShieldUseMixin {
	@ModifyExpressionValue(method = "use", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;has(Lnet/minecraft/core/component/DataComponentType;)Z"))
	private boolean jaymospowers$blockIsTheGuardKeys(boolean blocks, @Local(argsOnly = true) Player player, @Local(argsOnly = true) InteractionHand hand) {
		return blocks && !Shields.keyOnly(player, hand);
	}
}
