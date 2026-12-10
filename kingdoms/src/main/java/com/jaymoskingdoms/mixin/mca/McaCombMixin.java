package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.HairGrowth;
import com.jaymoskingdoms.HairStyling;
import net.conczin.mca.item.CombItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * MCA's comb ({@link HairGrowth}): sneaking with it in the air takes your hair ties out. Otherwise, on 3D hair
 * ({@link HairGrowth#threeD}), it combs your hair into its next style (the next bangs on tied hair) at once, no screen
 * (Andy: tools just quick-style); on MCA's own hair, what you pick in MCA's comb editor restyles your hair within the
 * length it has. On a villager
 * it only works if they let you (family, a good friend); another player is asked first, on a card.
 */
@Mixin(CombItem.class)
abstract class McaCombMixin {
	@Inject(method = "use", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$comb(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof ServerPlayer p) {
			if (p.isShiftKeyDown() && HairGrowth.untie(p)) {
				cir.setReturnValue(InteractionResult.SUCCESS);
				return;
			}
			if (HairGrowth.threeD(p)) {
				HairGrowth.combSelf(p, hand);
				cir.setReturnValue(InteractionResult.SUCCESS);
				return;
			}
			HairGrowth.combing(p);
		}
	}

	@Inject(method = "interactLivingEntity", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$combOther(ItemStack stack, Player player, LivingEntity target, InteractionHand hand,
		CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof ServerPlayer p) {
			// a villager lets only family and good friends restyle them; another player is asked first (HairStyling)
			if (!HairStyling.letsComb(p, target)) {
				cir.setReturnValue(target instanceof Player || HairGrowth.IHG ? InteractionResult.SUCCESS : InteractionResult.FAIL);
				return;
			}
			HairGrowth.combing(p);
		}
	}
}
