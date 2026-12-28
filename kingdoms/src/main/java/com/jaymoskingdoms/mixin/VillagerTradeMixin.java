package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Languages;
import com.jaymoskingdoms.Treasuries;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (0.5.28) A trade on a realm's land pays the realm its toll ({@link Treasuries#traded}); (0.7.20) and teaches a foreigner a little ({@link Languages#traded}). */
@Mixin(AbstractVillager.class)
abstract class VillagerTradeMixin {
	@Inject(method = "notifyTrade", at = @At("HEAD"))
	private void jaymoskingdoms$toll(MerchantOffer offer, CallbackInfo ci) {
		Treasuries.traded((AbstractVillager)(Object)this, offer);
		if ((Object)this instanceof Villager v) {
			// (0.7.20) a few more words of their tongue
			Languages.traded(v);
			// (0.7.211) contraband warms the city, and dealt in the street it's a crime
			com.jaymoskingdoms.Underworld.traded(v, offer);
			// (0.7.299) a cook's meals come out of the storehouse, and produce sold to them goes in
			com.jaymoskingdoms.Meals.traded(v, offer);
			if (v.getTradingPlayer() instanceof net.minecraft.server.level.ServerPlayer player) {
				// (0.7.109) and they remember a customer
				com.jaymoskingdoms.Recollections.trade(v, player);
				// a ruin keeper has another tale of their city for one who comes back and trades
				com.jaymoskingdoms.oldage.RuinFolk.traded(v, player);
				// (Village mods patch 5) and the town's known goods come nearer
				com.jaymoskingdoms.KnownGoods.traded(v, player);
				// and what they've dealt in with them goes in the trader's ledger
				com.jaymoskingdoms.Dealings.traded(v, player, offer);
				// and what a storefront bought goes to the town's stores, or back on its shelf
				com.jaymoskingdoms.Storefronts.traded(v, player, offer);
			}
		}
	}
}
