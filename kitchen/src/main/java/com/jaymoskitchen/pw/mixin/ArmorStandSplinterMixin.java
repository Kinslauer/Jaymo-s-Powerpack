package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.core.ArmourStands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla+: an armour stand loses parts as splintering wood ({@link ArmourStands}): the blow that would break it may take
 * off a head, an arm or a leg instead, and a lost part's slot takes nothing more. (One of Kitchen's combat mixins: with
 * Jaymo's Powers installed its own does this.)
 */
@Mixin(ArmorStand.class)
abstract class ArmorStandSplinterMixin {
	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$splinter(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
		if (ArmourStands.struck((ArmorStand) (Object) this, level, source)) {
			cir.setReturnValue(true);
		}
	}

	/** (if the game's own check is named otherwise, stands simply take gear on lost parts, as before) */
	@Inject(method = "isDisabled", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskitchen$lostSlot(EquipmentSlot slot, CallbackInfoReturnable<Boolean> cir) {
		if (ArmourStands.lostSlot((ArmorStand) (Object) this, slot)) {
			cir.setReturnValue(true);
		}
	}
}
