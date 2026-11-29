package com.jaymoskingdoms.mixin.mca;

import net.conczin.mca.entity.VillagerEntityMCA;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-11-29): "Trade should ONLY be accessed through talk, shift right click can go to a different function".
 * MCA opens a villager's trades on sneak + right click ({@code VillagerEntityMCA#interact}, then the vanilla
 * {@code mobInteract} it falls through to); here a sneaking click does nothing on MCA's side, so it is free for our own
 * sneak clicks (pickpocketing, leading a captive, the other {@code UseEntityCallback}s, which run before this) and the
 * held item's own use. Trade is a spoke on the talk wheel ({@code TalkFirst}), which sends MCA's "trade" command.
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaSneakTradeMixin {
	@Inject(method = "interact", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noSneakTrade(Player player, InteractionHand hand, Vec3 location, CallbackInfoReturnable<InteractionResult> cir) {
		if (player.isShiftKeyDown()) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}
}
