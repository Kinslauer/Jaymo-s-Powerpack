package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.server.NaniteDeeds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A trade with a villager or wandering trader that nanites have taken: A Trader in the Know. */
@Mixin(AbstractVillager.class)
public abstract class NaniteTradeMixin {
	@Inject(method = "notifyTrade", at = @At("HEAD"))
	private void nanotech$naniteTrade(final MerchantOffer offer, final CallbackInfo ci) {
		final AbstractVillager self = (AbstractVillager) (Object) this;
		if (NaniteMobs.is(self) && self.getTradingPlayer() instanceof ServerPlayer player) {
			NaniteDeeds.award(player, "trader_in_the_know");
		}
	}
}
