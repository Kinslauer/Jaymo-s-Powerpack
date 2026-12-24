package com.jaymostinkering.mixin.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import slimeknights.tconstruct.world.logic.AncientToolItemListing;

/** Wandering traders sometimes sell an ancient tool */
@Mixin(WanderingTrader.class)
public abstract class WanderingTraderMixin {
  @Inject(method = "updateTrades", at = @At("TAIL"))
  private void jaymostinkering$sellAncientTool(ServerLevel level, CallbackInfo ci) {
    WanderingTrader trader = (WanderingTrader)(Object)this;
    AncientToolItemListing.addOffer(trader.getRandom(), trader.getOffers());
  }
}
