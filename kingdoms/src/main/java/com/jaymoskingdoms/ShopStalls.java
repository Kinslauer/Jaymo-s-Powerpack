package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * The market hall's stalls ({@link TradeCities}), after Celestial Ascent's rentable shop stalls by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}). The eight stalls are the market's, and anyone may rent a free one for
 * {@link #RENT} emeralds' worth of the city's coin a {@link #RENT_DAYS}-day week. Its holder lays out up to nine stacks
 * (the first is what's for sale), sets how many make a bundle and what a bundle costs, and the takings of every sale go
 * into their account at the cities' bank ({@link CityBank}), wherever they are. Everything is done on the stall's card
 * ({@link CityCard}); nothing is paid in anything but the city's coin.
 * <p>
 * When the rent runs out the stall shuts: nobody can buy, and its holder can still pay on or take their goods back. A week
 * after, the steward clears it for the next tenant: what was left is sold off at half its worth, into the holder's account.
 */
public final class ShopStalls {
	/** The rent (emeralds' worth) and the days it buys; how long a lapsed stall waits before it's cleared. */
	static final long RENT = 20L;
	static final int RENT_DAYS = 7, GRACE_DAYS = 7;
	/** The cheapest a bundle may be (milli: a copper bit). */
	static final long LEAST_PRICE = 100L;
	/** What a cleared stall's goods fetch: this share of their worth. */
	static final double CLEARED_SHARE = 0.5;

	private ShopStalls() {
	}

	/** {@code player} used the stall at {@code pos}. */
	static void use(ServerLevel level, ServerPlayer player, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof ShopStallEntity stall)) {
			return;
		}
		long today = Quests.day(level);
		if (stall.held() && today > stall.paidTo() + GRACE_DAYS) {
			clear(level, stall);
		}
		if (!stall.held()) {
			free(level, player, stall);
		} else if (stall.isHolder(player)) {
			holder(level, player, stall);
		} else {
			buyer(level, player, stall);
		}
	}

	private static Component title(ShopStallEntity stall) {
		return stall.held() ? Component.translatable("trade_city.jaymoskingdoms.stall.title_held", stall.holderName())
			: Component.translatable("block.jaymoskingdoms.shop_stall");
	}

	/** A free stall: rent it. */
	private static void free(ServerLevel level, ServerPlayer player, ShopStallEntity stall) {
		BlockPos pos = stall.getBlockPos();
		long rent = Money.worth(RENT);
		// (one of the city's own traders may keep it meanwhile: CityStalls)
		var trader = CityStalls.trader(level, pos);
		CityCard.Builder card = new CityCard.Builder(pos, title(stall));
		if (trader != null) {
			card.option(Component.translatable("trade_city.jaymoskingdoms.stall.browse", Introductions.called(player, trader)), true, () -> CityStalls.browse(player, trader));
		}
		card.line(Component.translatable("trade_city.jaymoskingdoms.stall.free", Money.text(level, pos, rent), RENT_DAYS))
			.about(Component.translatable("trade_city.jaymoskingdoms.stall.how"))
			.option(Component.translatable("trade_city.jaymoskingdoms.stall.rent", Money.text(level, pos, rent)), Money.canPay(player, rent), () -> {
				if (stall.held() || stall.isRemoved() || !Money.charge(player, rent)) {
					return;
				}
				stall.rent(player, Quests.day(level) + RENT_DAYS - 1);
				level.playSound(null, pos, SoundEvents.VILLAGER_YES, SoundSource.BLOCKS, 0.6F, 1.0F);
				holder(level, player, stall);
			})
			.option(Component.translatable("trade_city.jaymoskingdoms.card.leave"), true, () -> {
			})
			.show(player);
	}

	/** The holder's card: lay out goods, set the terms, pay on, give it up. */
	private static void holder(ServerLevel level, ServerPlayer player, ShopStallEntity stall) {
		BlockPos pos = stall.getBlockPos();
		long today = Quests.day(level);
		long rent = Money.worth(RENT);
		long coin = coin(level, pos).base;
		ItemStack ware = stall.ware();
		CityCard.Builder card = new CityCard.Builder(pos, title(stall)).icon(ware);
		if (ware.isEmpty()) {
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.nothing"));
		} else {
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.selling", stall.bundle(), ware.getHoverName(), Money.text(level, pos, stall.price())));
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.stock", stall.inStock()));
		}
		long left = stall.paidTo() - today + 1;
		card.line(left > 0 ? Component.translatable("trade_city.jaymoskingdoms.stall.paid", left)
			: Component.translatable("trade_city.jaymoskingdoms.stall.lapsed", Math.max(0L, stall.paidTo() + GRACE_DAYS - today + 1)));
		card.option(Component.translatable("trade_city.jaymoskingdoms.stall.lay_out"), true, () -> {
			if (stall.isHolder(player) && !stall.isRemoved()) {
				player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new ChestMenu(MenuType.GENERIC_9x1, id, inventory, stall.stock, 1),
					title(stall)));
			}
		});
		price(card, level, player, stall, coin, "trade_city.jaymoskingdoms.stall.price_up", 1);
		price(card, level, player, stall, coin * 10, "trade_city.jaymoskingdoms.stall.price_up_ten", 1);
		price(card, level, player, stall, coin, "trade_city.jaymoskingdoms.stall.price_down", -1);
		price(card, level, player, stall, coin * 10, "trade_city.jaymoskingdoms.stall.price_down_ten", -1);
		price(card, level, player, stall, Currency.BIT.base, "trade_city.jaymoskingdoms.stall.price_bit_up", 1);
		price(card, level, player, stall, Currency.BIT.base, "trade_city.jaymoskingdoms.stall.price_bit_down", -1);
		card.option(Component.translatable("trade_city.jaymoskingdoms.stall.bundle_up", stall.bundle() + 1), stall.bundle() < 64, () -> {
			stall.setBundle(stall.bundle() + 1);
			holder(level, player, stall);
		});
		card.option(Component.translatable("trade_city.jaymoskingdoms.stall.bundle_down", Math.max(1, stall.bundle() - 1)), stall.bundle() > 1, () -> {
			stall.setBundle(stall.bundle() - 1);
			holder(level, player, stall);
		});
		card.option(Component.translatable("trade_city.jaymoskingdoms.stall.pay_on", Money.text(level, pos, rent), RENT_DAYS), Money.canPay(player, rent), () -> {
			if (!stall.isHolder(player) || !Money.charge(player, rent)) {
				return;
			}
			long from = Math.max(stall.paidTo(), Quests.day(level) - 1);
			stall.rent(player, from + RENT_DAYS);
			holder(level, player, stall);
		});
		card.option(Component.translatable("trade_city.jaymoskingdoms.stall.give_up"), true, () -> {
			if (!stall.isHolder(player)) {
				return;
			}
			for (int i = 0; i < stall.stock.getContainerSize(); i++) {
				ItemStack s = stall.stock.removeItemNoUpdate(i);
				if (!s.isEmpty()) {
					player.getInventory().placeItemBackInInventory(s, Prediction.SERVER_ONLY);
				}
			}
			stall.stock.setChanged();
			stall.giveUp();
		});
		card.option(Component.translatable("trade_city.jaymoskingdoms.card.leave"), true, () -> {
		});
		card.show(player);
	}

	private static void price(CityCard.Builder card, ServerLevel level, ServerPlayer player, ShopStallEntity stall, long step, String key, int sign) {
		BlockPos pos = stall.getBlockPos();
		boolean on = sign > 0 ? stall.price() < ShopStallEntity.MOST_PRICE : stall.price() > LEAST_PRICE;
		card.option(Component.translatable(key, Money.text(level, pos, step)), on, () -> {
			if (stall.isHolder(player)) {
				stall.setPrice(stall.price() + sign * step);
				holder(level, player, stall);
			}
		});
	}

	/** Someone else's stall: buy a bundle, while its rent is paid. */
	private static void buyer(ServerLevel level, ServerPlayer player, ShopStallEntity stall) {
		BlockPos pos = stall.getBlockPos();
		ItemStack ware = stall.ware();
		boolean open = stall.paidTo() >= Quests.day(level);
		if (open && !ware.isEmpty() && stall.inStock() >= stall.bundle() && CityStalls.open(player, stall)) {
			// (in the shop window; the card below for one that's shut, sold out or too dear for two stacks of coin)
			return;
		}
		CityCard.Builder card = new CityCard.Builder(pos, title(stall)).icon(ware);
		if (!open) {
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.shut"));
		} else if (ware.isEmpty() || stall.inStock() < stall.bundle()) {
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.sold_out"));
		} else {
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.selling", stall.bundle(), ware.getHoverName(), Money.text(level, pos, stall.price())));
			card.line(Component.translatable("trade_city.jaymoskingdoms.stall.stock", stall.inStock()));
		}
		boolean can = open && !ware.isEmpty() && stall.inStock() >= stall.bundle() && Money.canPay(player, stall.price());
		card.option(Component.translatable("trade_city.jaymoskingdoms.stall.buy", Money.text(level, pos, stall.price())), can, () -> buy(level, player, stall));
		card.option(Component.translatable("trade_city.jaymoskingdoms.card.leave"), true, () -> {
		});
		card.show(player);
	}

	private static void buy(ServerLevel level, ServerPlayer player, ShopStallEntity stall) {
		ItemStack ware = stall.ware();
		UUID holder = stall.holder();
		if (holder == null || stall.isHolder(player) || stall.isRemoved() || ware.isEmpty() || stall.inStock() < stall.bundle()
			|| stall.paidTo() < Quests.day(level)) {
			return;
		}
		long price = stall.price();
		if (!Money.charge(player, price)) {
			return;
		}
		int n = stall.bundle();
		stall.takeWare(n);
		player.getInventory().placeItemBackInInventory(ware.copyWithCount(n), Prediction.SERVER_ONLY);
		CityBank.credit(level.getServer(), holder, price);
		level.playSound(null, stall.getBlockPos(), SoundEvents.VILLAGER_YES, SoundSource.BLOCKS, 0.6F, 1.2F);
		ServerPlayer seller = level.getServer().getPlayerList().getPlayer(holder);
		if (seller != null) {
			seller.sendOverlayMessage(Component.translatable("trade_city.jaymoskingdoms.stall.sold", n, ware.getHoverName(), Money.textPaid(seller, price)));
		}
		buyer(level, player, stall);
	}

	/** A stall lapsed past its grace: what's on it is sold off into its holder's account, and it's free again. */
	private static void clear(ServerLevel level, ShopStallEntity stall) {
		UUID holder = stall.holder();
		MinecraftServer server = level.getServer();
		long worth = 0L;
		for (int i = 0; i < stall.stock.getContainerSize(); i++) {
			ItemStack s = stall.stock.removeItemNoUpdate(i);
			if (!s.isEmpty()) {
				worth += Economy.worth(server, s.getItem()) * s.getCount();
			}
		}
		stall.stock.setChanged();
		if (holder != null) {
			CityBank.credit(server, holder, (long)(worth * CLEARED_SHARE));
		}
		stall.giveUp();
	}

	/** The coin of the city the stall stands in (silver outside one). */
	private static Currency coin(ServerLevel level, BlockPos pos) {
		Currency c = TradeCities.coinAt(level, pos);
		return c != null ? c : Currency.SILVER;
	}
}
