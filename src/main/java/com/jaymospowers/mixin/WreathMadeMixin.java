package com.jaymospowers.mixin;

import com.jaymospowers.wreaths.WreathDeeds;
import net.minecraft.advancements.triggers.SummonedEntityTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A golem built counts toward a sigil wreath ({@link WreathDeeds}), told where the game tells its advancements. */
@Mixin(SummonedEntityTrigger.class)
abstract class WreathMadeMixin {
	@Inject(method = "trigger", at = @At("HEAD"))
	private void jaymospowers$wreath(ServerPlayer player, Entity body, CallbackInfo ci) {
		WreathDeeds.made(player, body);
	}
}
