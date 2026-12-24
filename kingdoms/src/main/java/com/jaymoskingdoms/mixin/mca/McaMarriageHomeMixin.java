package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.Household;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.item.RelationshipItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A proposal (MCA's engagement ring, then its wedding ring) that MCA would take is turned down when the player has no home
 * to bring a spouse to ({@link Household#refusesProposal}): the villager says so aloud, and as with any refusal of MCA's the
 * ring is not used up. So is one to a Solmeri the player has no leave to court ({@code SolmeriKin}).
 */
@Mixin(RelationshipItem.class)
abstract class McaMarriageHomeMixin {
	@Inject(method = "validate", at = @At("RETURN"), cancellable = true, require = 0)
	private void jaymoskingdoms$home(ServerPlayer player, VillagerEntityMCA villager, CallbackInfoReturnable<InteractionResult> cir) {
		if (cir.getReturnValue() == InteractionResult.PASS && (com.jaymoskingdoms.SolmeriKin.refuses(player, villager)
			|| Household.refusesProposal(player, villager))) {
			cir.setReturnValue(InteractionResult.FAIL);
		}
	}
}
