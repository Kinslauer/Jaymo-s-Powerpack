package com.jaymospowers.mixin.holddroptothrow;

import com.jaymospowers.armory.ThrowPower;
import com.jaymospowers.armory.TwinBatons;
import com.jaymospowers.armory.WeaponThrowGate;
import com.jaymospowers.gear.belt.Throwables;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hold Drop to Throw KKP (optional, shipped unchanged): gates general weapon throws behind Kingdoms' Thrower skill
 * ({@link WeaponThrowGate}) while preserving Twin Batons' ricochet throw ({@link TwinBatons#throwOne}) and lobbing belt
 * throwables ({@link Throwables#lob}) so they still go off. A harmless thing thrown flies short (Dege: "i wouldnt be able
 * to throw a feather far").
 */
@Pseudo
@Mixin(targets = "dev.kkp.holddrop.mc.Throwing", remap = false)
abstract class HoldDropThrowMixin {
	/** A harmless thing (a feather, a slimeball, a soft block) carries only so far ({@link WeaponThrowGate#power}). */
	@ModifyVariable(method = "throwFrom", at = @At("HEAD"), argsOnly = true, require = 0)
	private static float jaymospowers$softRange(float power, @Local(argsOnly = true) ServerPlayer player, @Local(argsOnly = true) int slot) {
		Inventory inventory = player.getInventory();
		ItemStack thrown = slot >= 0 && slot < inventory.getContainerSize() ? inventory.getItem(slot) : player.getMainHandItem();
		return WeaponThrowGate.power(thrown, power);
	}

	@Inject(
		method = "throwFrom",
		at = @At(value = "INVOKE", target = "Ldev/kkp/holddrop/mc/Net;pose(Lnet/minecraft/server/level/ServerPlayer;Z)V", shift = At.Shift.AFTER),
		cancellable = true,
		require = 0
	)
	private static void jaymospowers$gateWeaponThrow(ServerPlayer player, int slot, float power, CallbackInfo ci) {
		if (slot < 0 || slot >= 9 || slot != player.getInventory().getSelectedSlot()) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (TwinBatons.paired(player) && TwinBatons.throwOne(player, Mth.clamp(power, 0.0F, 1.0F))) {
			ci.cancel();
			return;
		}
		if (held.getItem() instanceof Throwables.ThrowableItem && !player.getCooldowns().isOnCooldown(held)) {
			// a belt throwable (smoke bomb, ...) is lobbed and does its work, as the drop key's throw did before KKP
			Throwables.lob(player.level(), player, held.consumeAndReturn(1, player), ThrowPower.speed(player, Mth.clamp(power, 0.0F, 1.0F)));
			player.getCooldowns().addCooldown(held, Throwables.THROW_COOLDOWN);
			ci.cancel();
			return;
		}
		if (!WeaponThrowGate.mayThrow(player, held)) {
			ci.cancel();
		}
	}
}
