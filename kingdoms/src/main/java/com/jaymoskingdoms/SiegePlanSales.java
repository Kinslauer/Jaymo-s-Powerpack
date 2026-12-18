package com.jaymoskingdoms;

import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.ChunkPos;

/**
 * (Andy's siege picks, 2026-12-18) A rich kingdom's armourers sell siege engine plans ({@link SiegeEngines}) beside their
 * own trades: on the land of a kingdom at least {@link Wealth.Tier#PROSPEROUS prosperous}, an armourer has each engine's
 * plans for emeralds. The whole price goes into that kingdom's treasury, not just the usual toll
 * ({@link Treasuries#traded}). The offers are added the first time a player opens the armourer's trades there, once each.
 */
public final class SiegePlanSales {
	/** How many sets of each engine's plans an armourer has before restocking, and the trade's experience. */
	static final int USES = 3, XP = 10;
	static final float PRICE_MULTIPLIER = 0.05F;

	private SiegePlanSales() {
	}

	/** Each engine's plans and their price in emeralds. */
	static Map<Item, Integer> prices() {
		return Map.of(SiegeEngines.TREBUCHET_PLANS, 24, SiegeEngines.BOLT_THROWER_PLANS, 16, SiegeEngines.BOMBARD_PLANS, 32, SiegeEngines.ARROW_CART_PLANS, 12,
			SiegeEngines.COVERED_RAM_PLANS, 20, SiegeEngines.MANTLET_PLANS, 6,
			SiegeEngines.SIEGE_TOWER_PLANS, 40, SiegeEngines.MANGONEL_PLANS, 20);
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer && world instanceof ServerLevel level
				&& entity instanceof Villager v && v.isAlive() && !v.isBaby() && v.getTradingPlayer() == null
				&& v.getVillagerData().profession().is(VillagerProfession.ARMORER) && rich(level, v)) {
				stock(v);
			}
			return InteractionResult.PASS;
		});
	}

	/** Whether {@code v} keeps shop on the land of a kingdom rich enough to sell siege plans. */
	private static boolean rich(ServerLevel level, Villager v) {
		MinecraftServer server = level.getServer();
		Faction owner = Banners.owner(server, ChunkPos.containing(v.blockPosition()));
		return owner != null && !owner.fallen() && Wealth.atLeast(server, owner, Wealth.Tier.PROSPEROUS);
	}

	private static void stock(Villager v) {
		prices().forEach((plans, price) -> {
			for (MerchantOffer offer : v.getOffers()) {
				if (offer.getResult().is(plans)) {
					return;
				}
			}
			v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, price), new ItemStack(plans), USES, XP, PRICE_MULTIPLIER));
		});
	}

	/** Whether {@code stack} is an engine's plans, sold whole into a treasury. */
	static boolean plans(ItemStack stack) {
		return stack.getItem() instanceof SiegeEngines.Plans;
	}
}
