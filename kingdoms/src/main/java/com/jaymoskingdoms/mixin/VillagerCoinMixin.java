package com.jaymoskingdoms.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.7.498) Opening their trades, villagers and wandering traders speak of coin or emeralds
 * ({@link com.jaymoskingdoms.MoneyTalk#tradeOpened}). A villager's offers are priced in coin when it updates its special
 * prices ({@link VillagerPriceMixin}); a merchant that is no villager (the wandering trader) has no such step, so its offers
 * are priced here instead: both call {@code setTradingPlayer} before {@code openTradingScreen} sends the offers
 * ({@code Merchant.openTradingScreen}), so they arrive already in coin.
 */
@Mixin(AbstractVillager.class)
abstract class VillagerCoinMixin {
	@Inject(method = "setTradingPlayer", at = @At("HEAD"))
	private void jaymoskingdoms$moneyTalk(net.minecraft.world.entity.player.@org.jspecify.annotations.Nullable Player player, CallbackInfo ci) {
		AbstractVillager self = (AbstractVillager)(Object)this;
		if (player instanceof ServerPlayer sp && self.getTradingPlayer() != player) {
			// (a realm on alert, its ruler missing, trades with none but its own: the trade closes as it opens)
			if (self instanceof Villager v && com.jaymoskingdoms.StolenCrowns.refusesTrade(v, sp)) {
				return;
			}
			// (one showing a catching sickness: turned away, and the trade closes as it opens)
			if (com.jaymoskingdoms.SickShunning.refusesTrade(self, sp)) {
				return;
			}
			// (a storefront's keeper sells over their own counter, while the shop's open)
			if (com.jaymoskingdoms.Storefronts.refusesTrade(self, sp)) {
				return;
			}
			if (!(self instanceof Villager)) {
				com.jaymoskingdoms.Currencies.localize(self, sp);
			}
			com.jaymoskingdoms.MoneyTalk.tradeOpened(self, sp);
		}
	}
}
