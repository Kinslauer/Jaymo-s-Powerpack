package com.jaymoskingdoms.mixin.mca;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-02): "There should not be a shift click trade screen anymore". MCA opens a villager's trades on sneak +
 * right click ({@code VillagerEntityMCA#interact}, and again in {@code mobInteract} as the click falls through); trading
 * goes through the talk instead ({@code client.TalkFirst}'s Trade), so a sneaking click no longer opens it.
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaNoSneakTradeMixin {
	@WrapOperation(method = {"interact", "mobInteract"}, at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/entity/VillagerEntityMCA;startTrading(Lnet/minecraft/world/entity/player/Player;)V"))
	private void jaymoskingdoms$noSneakTrade(VillagerEntityMCA villager, Player player, Operation<Void> original) {
		if (!player.isShiftKeyDown()) {
			original.call(villager, player);
		}
	}
}
