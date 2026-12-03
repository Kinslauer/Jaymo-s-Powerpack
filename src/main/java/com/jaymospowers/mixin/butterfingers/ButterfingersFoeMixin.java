package com.jaymospowers.mixin.butterfingers;

import com.jaymospowers.compat.ButterfingersCompat;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Butterfingers' machines all ask {@code SentryTurretBlockEntity.isFoe} who to shoot (its turrets, missile batteries,
 * Spider Quads and Nightjars, Cradles, mines and the Combat Jacket's aim). Our answer comes first where we have one
 * ({@link ButterfingersCompat#foe}): the Frostborn troopers are foes, the Omens never are. Andy OK'd this hook
 * (2026-11-29, the faction plan's question 6). Without Butterfingers this applies to nothing.
 */
@Pseudo
@Mixin(targets = "technologies.next.bots.SentryTurretBlockEntity", remap = false)
abstract class ButterfingersFoeMixin {
	@Inject(method = "isFoe(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$ourSide(LivingEntity e, CallbackInfoReturnable<Boolean> cir) {
		Boolean ours = ButterfingersCompat.foe(e);
		if (ours != null) {
			cir.setReturnValue(ours);
		}
	}
}
