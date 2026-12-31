package com.jaymospowers.power.arsenal.mixin;

import com.jaymospowers.power.arsenal.ArsenalVoid;
import com.jaymospowers.power.arsenal.Riftstrider;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymospowers.power.arsenal.VoidCrown;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Summoned weapons in corrupted hands cut deeper (see ArsenalVoid#modifyDamage); the Void Crown picks its heads. */
@Mixin(LivingEntity.class)
abstract class ArsenalLivingEntityMixin {
	@ModifyReturnValue(method = "canGlide", at = @At("RETURN"))
	private boolean jaymospowers$riftGlide(boolean original) {
		return original || (Object) this instanceof Player player && Riftstrider.active(player)
			&& !player.onGround() && !player.isPassenger() && !player.hasEffect(MobEffects.LEVITATION);
	}

	// The vanilla wear step picks a random equipped glider. A rift has no item to wear down.
	@Inject(method = "updateFallFlying", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$riftWingWear(CallbackInfo ci) {
		if ((Object) this instanceof Player player && !player.level().isClientSide() && Riftstrider.active(player)
				&& !player.onGround() && !player.isPassenger() && !player.hasEffect(MobEffects.LEVITATION)) {
			player.checkFallDistanceAccumulation();
			if ((player.getFallFlyingTicks() + 1) % 10 == 0) {
				player.gameEvent(net.minecraft.world.level.gameevent.GameEvent.ELYTRA_GLIDE);
			}
			ci.cancel();
		}
	}

	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymospowers$arsenalVoidEdge(float damage, @Local(argsOnly = true) DamageSource source) {
		// (and the Far stance's charged shots land harder: ArsenalFar; Dreadnaught reduces incoming hits: ArsenalGuard)
		float out = com.jaymospowers.power.arsenal.ArsenalFar.modifyDamage(source, ArsenalVoid.modifyDamage((LivingEntity) (Object) this, source, damage));
		if ((Object) this instanceof net.minecraft.server.level.ServerPlayer player) {
			out = com.jaymospowers.power.arsenal.ArsenalGuard.modifyDamage(player, out);
		}
		return out;
	}

	/** The Void Crown won't go on a head the void hasn't taken (armour slot clicks and shift-clicks, both sides). */
	@Inject(method = "isEquippableInSlot", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$voidCrownRefuses(ItemStack stack, EquipmentSlot slot, CallbackInfoReturnable<Boolean> cir) {
		if (VoidCrown.refuses((LivingEntity) (Object) this, stack, slot)) {
			cir.setReturnValue(false);
		}
	}
}
