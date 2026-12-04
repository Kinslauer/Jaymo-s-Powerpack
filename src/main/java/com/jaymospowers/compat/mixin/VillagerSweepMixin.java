package com.jaymospowers.compat.mixin;

import com.jaymospowers.core.LockOn;
import net.bettercombat.logic.TargetHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Out of combat mode a swing is Better Combat's, whose arc strikes everyone in it it counts as hostile. Its own settings
 * keep vanilla's villager out of the sweep (struck only when the crosshair is on them), but MCA's villagers are other
 * entity types, so a cut at a foe caught the villager beside it, and MCA's guards answered for it (Andy, 2026-12-03: "i
 * did NOT hit him"). Every villager, MCA's and the wandering trader too, is swept as vanilla's is: hit when aimed at, or
 * when locked on, never as a bystander. The Combo Clash string's side of it is {@code combat.StrayBlows}.
 */
@Mixin(value = TargetHelper.class, remap = false)
abstract class VillagerSweepMixin {
	@Inject(method = "getRelation", at = @At("RETURN"), cancellable = true)
	private static void jaymospowers$villagersNotSwept(Player player, Entity target, CallbackInfoReturnable<TargetHelper.Relation> cir) {
		if (cir.getReturnValue() == TargetHelper.Relation.HOSTILE && target instanceof AbstractVillager && LockOn.target(player) != target) {
			cir.setReturnValue(TargetHelper.Relation.NEUTRAL);
		}
	}
}
