package com.jaymospowers.power.nanite.mixin;

import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymospowers.power.nanite.server.CocoonServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dying with nanites in you: what Kitchen would leave on your body goes into a Nanite Cocoon first (see CocoonServer). */
@Mixin(value = PlayerCorpses.class, remap = false)
public abstract class PlayerCorpseCocoonMixin {
	@Inject(method = "spawn", at = @At("HEAD"))
	private static void jaymospowers$cocoon(final ServerPlayer player, final CallbackInfo ci) {
		CocoonServer.body(player);
	}
}
