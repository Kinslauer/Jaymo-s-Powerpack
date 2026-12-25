package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobTricks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nanite villagers and wandering traders sell nanite things too (see mob.NaniteMobTricks). */
@Mixin({Villager.class, WanderingTrader.class})
public abstract class NaniteTradesMixin {
	@Inject(method = "updateTrades", at = @At("TAIL"))
	private void nanotech$naniteTrades(final ServerLevel level, final CallbackInfo ci) {
		NaniteMobTricks.naniteTrades((AbstractVillager) (Object) this);
	}
}
