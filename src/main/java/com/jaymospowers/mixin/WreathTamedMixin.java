package com.jaymospowers.mixin;

import com.jaymospowers.wreaths.WreathDeeds;
import net.minecraft.advancements.triggers.TameAnimalTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Taming in the cold counts toward a sigil wreath ({@link WreathDeeds}), told where the game tells its advancements. */
@Mixin(TameAnimalTrigger.class)
abstract class WreathTamedMixin {
	@Inject(method = "trigger", at = @At("HEAD"))
	private void jaymospowers$wreath(ServerPlayer player, Animal animal, CallbackInfo ci) {
		WreathDeeds.tamed(player, animal);
	}
}
