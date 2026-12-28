package com.jaymoskingdoms;

import java.util.List;
import net.conczin.mca.entity.VillagerFactory;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Andy's shop window (2026-12-27): who gets one, and buying through it. */
public final class ShopWindowTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Villager villager(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final Vec3 to = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		final var v = VillagerFactory.newVillager(helper.getLevel()).withPosition(to).withAge(0).build(EntitySpawnReason.EVENT);
		v.setNoAi(true);
		helper.getLevel().addFreshEntity(v);
		v.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		return v;
	}

	@GameTest
	public void buyingManyStopsAtTheStockAndGivesTheRestBack(final GameTestHelper helper) {
		final Villager v = villager(helper);
		final MerchantOffers offers = new MerchantOffers();
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), new ItemStack(Items.BREAD), 3, 0, 0.0F));
		v.setOffers(offers);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(v.getX(), v.getY(), v.getZ() + 1.5, 180.0F, 0.0F);
		player.getInventory().clearContent();
		player.getInventory().setItem(0, new ItemStack(Items.EMERALD, 10));
		v.setTradingPlayer(player);
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new MerchantMenu(id, inventory, v), Component.literal("shop")));
		check(helper, player.containerMenu instanceof MerchantMenu, "the trade menu is open");
		final MerchantMenu menu = (MerchantMenu)player.containerMenu;
		check(helper, ShopWindow.buy(player, menu, 5, 1) == 0, "no such offer, nothing bought");
		check(helper, ShopWindow.buy(player, menu, 0, 1) == 1, "one bought");
		final int more = ShopWindow.buy(player, menu, 0, 64);
		check(helper, more == 2, "the two left are bought, not %s", more);
		check(helper, ShopWindow.buy(player, menu, 0, 1) == 0, "sold out");
		final int bread = player.getInventory().countItem(Items.BREAD), emeralds = player.getInventory().countItem(Items.EMERALD);
		check(helper, bread == 3 && emeralds == 4, "3 bread and 4 emeralds in the pack, not %s and %s", bread, emeralds);
		player.closeContainer();
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void onlyWhoeverKeepsAShopGetsTheWindow(final GameTestHelper helper) {
		final Villager v = villager(helper);
		final MinecraftServer server = helper.getLevel().getServer();
		final BlockPos at = v.blockPosition();
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, "Shopton", DyeColor.BLUE, at, List.of());
		Factions.put(server, f);
		try {
			Works.update(server, f.id(), w -> w.withBuilt(List.of(new Works.Built("house", at.offset(-3, -1, -3), at.offset(3, 5, 3)))));
			check(helper, ShopWindow.shopOf(helper.getLevel(), v) == null, "a house is no shop");
			Works.update(server, f.id(), w -> w.withBuilt(List.of(new Works.Built("smithy", at.offset(-3, -1, -3), at.offset(3, 5, 3)))));
			final Works.Built shop = ShopWindow.shopOf(helper.getLevel(), v);
			check(helper, shop != null && shop.entry().equals("smithy"), "one who stands in the smithy keeps it");
			v.snapTo(v.getX() + 20.0, v.getY(), v.getZ(), 0.0F, 0.0F);
			check(helper, ShopWindow.shopOf(helper.getLevel(), v) == null, "one out in the fields keeps none");
		} finally {
			Works.update(server, f.id(), w -> w.withBuilt(List.of()));
			Factions.update(server, f.id(), x -> x.withFallen(true));
		}
		helper.succeed();
	}
}
