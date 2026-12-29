package com.jaymospowers.mixin;

import com.jaymospowers.wreaths.WreathDeeds;
import net.minecraft.advancements.triggers.CuredZombieVillagerTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One of the dead cured counts toward a sigil wreath ({@link WreathDeeds}), told where the game tells its advancements. */
@Mixin(CuredZombieVillagerTrigger.class)
abstract class WreathCuredMixin {
	@Inject(method = "trigger", at = @At("HEAD"))
	private void jaymospowers$wreath(ServerPlayer player, Zombie zombie, Villager villager, CallbackInfo ci) {
		WreathDeeds.cured(player);
	}
}
