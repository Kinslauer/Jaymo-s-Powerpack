package com.jaymospowers.mixin;

import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Shields;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * When the rebuilt shield module is on ({@link FightModules#shieldsOn}), shields block only where the blow strikes their
 * real face in space ({@link Shields.Face}). Vanilla's 180-degree {@code BlocksAttacks} cone must not swallow blows that
 * went under or round the shield.
 */
@Mixin(LivingEntity.class)
abstract class ShieldVanillaBlockMixin {
	@Shadow
	public abstract ItemStack getItemBlockingWith();

	@Inject(method = "applyItemBlocking", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$realFaceOnly(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
		if (FightModules.shieldsOn() && Shields.isShield(this.getItemBlockingWith())) {
			cir.setReturnValue(0.0F);
		}
	}
}
