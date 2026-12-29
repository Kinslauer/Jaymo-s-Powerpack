package com.jaymospowers.mixin;

import com.jaymospowers.wreaths.WreathDeeds;
import net.minecraft.advancements.triggers.BredAnimalsTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bees bred, and beasts bred in the cold, counts toward a sigil wreath ({@link WreathDeeds}), told where the game tells its advancements. */
@Mixin(BredAnimalsTrigger.class)
abstract class WreathBredMixin {
	@Inject(method = "trigger", at = @At("HEAD"))
	private void jaymospowers$wreath(ServerPlayer player, Animal parent, Animal partner, @Nullable AgeableMob child, CallbackInfo ci) {
		WreathDeeds.bred(player, parent);
	}
}
