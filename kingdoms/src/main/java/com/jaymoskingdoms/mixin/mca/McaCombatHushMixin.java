package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.Engaged;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-12-02), when Grigory's trade screen came up in the middle of a fight with him: "in direct combat, there
 * shouldnt be menus opening". A right click on an MCA villager you're fighting ({@link Engaged}) opens no trade screen: the
 * click is spent and nothing comes up. (The talk menu is held shut the same way in {@code McaTalkHoldMixin}.)
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaCombatHushMixin {
	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noTradeMidFight(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof ServerPlayer sp && Engaged.with((VillagerEntityMCA)(Object)this, sp)) {
			cir.setReturnValue(InteractionResult.CONSUME);
		}
	}
}
