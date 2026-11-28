package com.jaymospowers.power.chrono.mixin;

import com.jaymospowers.power.chrono.future.FutureTroopers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A Frostborn trooper who is one of MCA's people (FutureTroopers), killed by the dead, dies in its sealed Rig: it doesn't
 * get up as a zombie villager (it leaves its body, its Rig and its salvage).
 */
@Mixin(Zombie.class)
abstract class TrooperNoTurnMixin {
	@Inject(method = "convertVillagerToZombieVillager", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$trooperStaysDead(ServerLevel level, Villager villager, CallbackInfoReturnable<Boolean> cir) {
		if (FutureTroopers.is(villager)) {
			cir.setReturnValue(false);
		}
	}
}
