package com.jaymospowers.mixin;

import com.jaymospowers.baubles.HandPlace;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A fist weapon worn on the hands ({@link HandPlace}) strikes and guards while the main hand is empty: it is the weapon of
 * a blow, and the item in use while the guard is up (nothing else sees it in the hand).
 */
@Mixin(LivingEntity.class)
abstract class WornFistsLivingMixin {
	@ModifyReturnValue(method = "getWeaponItem", at = @At("RETURN"))
	private ItemStack jaymospowers$wornFists(ItemStack weapon) {
		return weapon.isEmpty() && (Object)this instanceof Player player ? HandPlace.fists(player) : weapon;
	}

	@WrapOperation(method = {"startUsingItem", "updatingUsingItem", "releaseUsingItem", "onSyncedDataUpdated"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack jaymospowers$guardWithFists(LivingEntity self, InteractionHand hand, Operation<ItemStack> original) {
		ItemStack held = original.call(self, hand);
		return held.isEmpty() && hand == InteractionHand.MAIN_HAND && self instanceof Player player ? HandPlace.fists(player) : held;
	}

	/** Starting to use an item tells everyone it is held: a worn one isn't. */
	@WrapOperation(method = "startUsingItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;updatePlayersWithNewEquipment(Lnet/minecraft/server/level/ServerLevel;Ljava/util/List;)V"))
	private void jaymospowers$notHeld(LivingEntity self, ServerLevel level, List<?> changes, Operation<Void> original, InteractionHand hand) {
		if (!self.getItemInHand(hand).isEmpty()) {
			original.call(self, level, changes);
		}
	}
}
