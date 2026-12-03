package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A trade city's order boards ({@link TradeCities}), after Celestial Ascent's quest boards by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): each board pins up three deliveries a day ({@link #today}), the same for
 * everyone, wanted by the city's merchants for the caravans; bring the goods to the board and the order is paid there, in
 * the city's coin, at what a town's errand pays for the same goods ({@link TownNotices#ERRAND_SHARE} of their worth and the
 * labour, {@link Economy#worth}). Each order can be filled once a day by each player.
 * <p>
 * They aren't put in the quest log: our quests are given by a settlement's people and turned in to them, and a free city
 * is no settlement of ours; the board is where they're taken and handed in, as in the source.
 */
public final class CityOrders {
	/** Orders a board pins up each day. */
	static final int PER_DAY = 3;

	/** One kind of order: the goods and how many, at least and at most. */
	private record Kind(Supplier<Item> item, int min, int max) {
	}

	/** The goods the merchants send for (the source's list). */
	private static final List<Kind> POOL = List.of(
		new Kind(() -> Items.WHEAT, 24, 48), new Kind(() -> Items.BREAD, 12, 24), new Kind(() -> Items.COOKED_BEEF, 12, 24),
		new Kind(() -> Items.OAK_LOG, 32, 64), new Kind(() -> Items.COBBLESTONE, 48, 64), new Kind(() -> Items.GLASS, 24, 48),
		new Kind(() -> Items.COAL, 24, 48), new Kind(() -> Items.IRON_INGOT, 8, 24), new Kind(() -> Items.GOLD_INGOT, 6, 16),
		new Kind(() -> Items.REDSTONE, 24, 48), new Kind(() -> Items.LAPIS_LAZULI, 16, 32), new Kind(() -> Items.DIAMOND, 2, 5),
		new Kind(() -> Items.BONE, 16, 32), new Kind(() -> Items.STRING, 16, 32), new Kind(() -> Items.GUNPOWDER, 12, 24),
		new Kind(() -> Items.LEATHER, 12, 24), new Kind(() -> Items.BOOK, 4, 10), new Kind(() -> Items.ENDER_PEARL, 4, 8),
		new Kind(() -> Items.BLAZE_ROD, 4, 8), new Kind(() -> Items.SLIME_BALL, 6, 12), new Kind(() -> Items.AMETHYST_SHARD, 8, 16),
		new Kind(() -> Items.PHANTOM_MEMBRANE, 3, 6));

	/** One of today's orders on a board: what, how many, what it pays (milli). */
	record Order(Item item, int count, long pay) {
	}

	/** The orders a player has filled today: the day, and each as {@code x,y,z#n}. */
	record Filled(long day, List<String> keys) {
		static final Filled NONE = new Filled(-1L, List.of());
		static final Codec<Filled> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("day").forGetter(Filled::day), Codec.STRING.listOf().fieldOf("keys").forGetter(Filled::keys)).apply(i, Filled::new));
	}

	static final AttachmentType<Filled> FILLED = AttachmentRegistry.create(JaymosKingdoms.id("trade_city_orders"),
		b -> b.persistent(Filled.CODEC).copyOnDeath());

	private CityOrders() {
	}

	static void register() {
		// (FILLED is made as the class loads, which must be before a player's saved orders are read)
		JaymosKingdoms.LOGGER.debug("city orders: {}", FILLED);
	}

	/** The orders the board at {@code pos} pins up on {@code day}: three of the pool, drawn from the board and the day. */
	static List<Order> today(ServerLevel level, BlockPos pos, long day) {
		RandomSource r = RandomSource.create(pos.asLong() * 31L + day * 0x9E3779B97F4A7C15L);
		List<Kind> pool = new ArrayList<>(POOL);
		List<Order> out = new ArrayList<>(PER_DAY);
		for (int i = 0; i < PER_DAY && !pool.isEmpty(); i++) {
			Kind k = pool.remove(r.nextInt(pool.size()));
			int count = k.min() + r.nextInt(k.max() - k.min() + 1);
			long worth = Economy.worth(level.getServer(), k.item().get()) * count;
			long pay = Math.round(worth * TownNotices.ERRAND_SHARE) + TownNotices.ERRAND_LABOUR + r.nextInt(TownNotices.ERRAND_JITTER);
			out.add(new Order(k.item().get(), count, pay));
		}
		return out;
	}

	private static String key(BlockPos pos, int n) {
		return pos.getX() + "," + pos.getY() + "," + pos.getZ() + "#" + n;
	}

	private static boolean filled(ServerPlayer player, long day, String key) {
		Filled f = player.getAttachedOrElse(FILLED, Filled.NONE);
		return f.day() == day && f.keys().contains(key);
	}

	private static void markFilled(ServerPlayer player, long day, String key) {
		Filled f = player.getAttachedOrElse(FILLED, Filled.NONE);
		List<String> keys = f.day() == day ? new ArrayList<>(f.keys()) : new ArrayList<>();
		keys.add(key);
		player.setAttached(FILLED, new Filled(day, List.copyOf(keys)));
	}

	/** How many plain {@code item} (undamaged, unnamed) {@code player} carries. */
	private static int carried(ServerPlayer player, Item item) {
		Inventory inv = player.getInventory();
		int n = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item) && !s.isDamaged()) {
				n += s.getCount();
			}
		}
		return n;
	}

	private static void take(ServerPlayer player, Item item, int count) {
		Inventory inv = player.getInventory();
		int left = count;
		for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item) && !s.isDamaged()) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		inv.setChanged();
	}

	/** The board's card: today's three orders, each handed in with a press when you carry the goods. */
	static void open(ServerLevel level, ServerPlayer player, BlockPos pos) {
		long day = Quests.day(level);
		List<Order> orders = today(level, pos, day);
		CityCard.Builder card = new CityCard.Builder(pos, Component.translatable("block.jaymoskingdoms.quest_board"))
			.icon(new ItemStack(Items.PAPER))
			.about(Component.translatable("trade_city.jaymoskingdoms.orders.intro"));
		for (int i = 0; i < orders.size(); i++) {
			Order o = orders.get(i);
			String key = key(pos, i);
			boolean done = filled(player, day, key);
			card.line(Component.translatable(done ? "trade_city.jaymoskingdoms.orders.done" : "trade_city.jaymoskingdoms.orders.line", o.count(),
				new ItemStack(o.item()).getHoverName(), Money.text(level, pos, o.pay())));
			boolean can = !done && carried(player, o.item()) >= o.count();
			card.option(Component.translatable("trade_city.jaymoskingdoms.orders.deliver", o.count(), new ItemStack(o.item()).getHoverName()), can, () -> {
				long now = Quests.day(level);
				if (now != day || filled(player, now, key) || carried(player, o.item()) < o.count()) {
					return;
				}
				take(player, o.item(), o.count());
				Money.pay(player, o.pay());
				markFilled(player, now, key);
				level.playSound(null, pos, SoundEvents.VILLAGER_YES, SoundSource.BLOCKS, 0.6F, 1.1F);
				player.sendOverlayMessage(Component.translatable("trade_city.jaymoskingdoms.orders.paid", Money.textPaid(player, o.pay())));
				open(level, player, pos);
			});
		}
		card.option(Component.translatable("trade_city.jaymoskingdoms.card.leave"), true, () -> {
		});
		card.show(player);
	}
}
