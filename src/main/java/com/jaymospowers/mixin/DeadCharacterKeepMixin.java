package com.jaymospowers.mixin;

import com.jaymospowers.core.wounds.DeadCharacters;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's final death is kept for an op's restore as it begins, before anything they carry or wear is dropped (DeadCharacters). */
@Mixin(ServerPlayer.class)
abstract class DeadCharacterKeepMixin {
	@Inject(method = "die", at = @At("HEAD"))
	private void jaymospowers$keepDeadCharacter(DamageSource source, CallbackInfo ci) {
		DeadCharacters.dying((ServerPlayer)(Object)this);
		// (a player's death never runs LivingEntity's own, where everyone else's hat comes off: DroppedArmsDeathMixin)
		com.jaymospowers.core.hats.Hats.died((ServerPlayer)(Object)this);
	}
}
