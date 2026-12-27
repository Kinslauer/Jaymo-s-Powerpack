package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.component.DataComponentExactPredicate;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jspecify.annotations.Nullable;

/**
 * What's on a storefront's shelves ({@link StoreKind}). Every morning, as the shop opens, the keeper fills it: some goods
 * are made from the town's own stores (always leaving {@link #KEPT_BACK} of each thing for the town), the rest come by
 * caravan, more of them to a richer town and none while it's under attack. What didn't sell yesterday stays out. So a
 * poor, hungry or besieged town's shelves run bare, and what runs out reads as sold out.
 *
 * <p>The jeweller also buys and sells baubles, and the pawnbroker nearly anything you carry, for less than it's worth, out
 * of a purse that fills once a day; both put what they bought back on the shelf.
 */
final class StoreStock {
	/** What marks each kind of offer (its experience): on the shelf, wanted, out of your pack, second-hand. */
	static final int SHELF = 4, WANTED = 5, PACK = 3, USED = 2;
	/** The town keeps this many of a thing back from its shops. */
	static final int KEPT_BACK = 8;
	/** How often a thing the caravans bring is in, on a day. */
	private static final float CAME_IN = 0.75F;
	/** How many times a day they'll buy one thing they want. */
	private static final int WANTED_USES = 12;
	/** What a jeweller and a pawnbroker pay, out of a thing's worth, and what they can pay out in a day (emeralds' worth). */
	private static final float JEWELLER_PAYS = 0.5F, PAWNBROKER_PAYS = 0.35F;
	private static final long JEWELLER_PURSE = 96L, PAWNBROKER_PURSE = 64L;
	/** Second-hand goods kept on the shelf, and what they're sold for out of their worth. */
	private static final int SECOND_HAND = 8;
	private static final float SECOND_HAND_PRICE = 0.9F;
	/** The most things out of your pack shown at once, and the least worth (milli) they'll bother with. */
	private static final int PACK_SHOWN = 24;
	private static final long JUNK = 30L;
	/** What a bauble is worth at least (milli), by its rarity. */
	private static final long[] BAUBLE_WORTH = {1500L, 5000L, 10000L, 20000L};
	/** A new thing or two for the pawnbroker and the jeweller each day. */
	private static final int ODDMENTS = 4, PIECES = 3, BAUBLES = 3;

	/** The day a keeper last filled the shelves. */
	private static final AttachmentType<Long> FILLED = AttachmentRegistry.create(JaymosKingdoms.id("storefront_filled"), b -> b.persistent(Codec.LONG));
	/** [day, milli paid out that day] of a keeper who buys out of packs. */
	private static final AttachmentType<List<Long>> PAID = AttachmentRegistry.create(JaymosKingdoms.id("storefront_paid"), b -> b.persistent(Codec.LONG.listOf()));
	/** What a keeper bought off people and has out for sale. */
	private static final AttachmentType<List<ItemStack>> BOUGHT = AttachmentRegistry.create(JaymosKingdoms.id("storefront_bought"),
		b -> b.persistent(ItemStack.CODEC.listOf()));

	private static final List<String> SLOTS = List.of("amulet", "back", "belt", "body", "charm", "feet", "hands", "head", "ring", "wrist");
	/** The baubles that turn up on a jeweller's counter. */
	private static final List<String> BAUBLE_WARES = List.of("cross_necklace", "panic_necklace", "shock_pendant", "flame_pendant", "thorn_pendant", "lucky_scarf",
		"heartstone_amulet", "swiftfoot_ring", "delvers_ring", "gluttons_ring", "rabbit_foot_charm", "lodestone_charm", "equinox_charm", "smelters_bracer",
		"divers_circlet");
	private static final List<String> PIECE_IDS = List.of("gem_ring", "gem_bracelet", "gem_amulet", "gem_circlet");
	private static final List<String> METALS = List.of("gold", "silver", "copper"), CUTS = List.of("cabochon", "table", "rose", "brilliant"),
		GRADES = List.of("poor", "well", "well", "expert");
	private static final Map<String, Integer> GEMS = Map.of("emerald", 0x17DD62, "diamond", 0x8FF4E6, "amethyst", 0xA77BE0, "lapis", 0x2E5CC9, "quartz", 0xEDE6DD);
	/** What's turned up at the pawnbroker's before you came: things people let go. */
	private static final List<String> ODDS = List.of("clock", "saddle", "name_tag", "bell", "spyglass", "goat_horn", "golden_sword", "golden_helmet", "chainmail_chestplate",
		"iron_sword", "iron_horse_armor", "fishing_rod", "painting", "item_frame", "music_disc_cat", "music_disc_13", "compass", "brush", "lantern", "jukebox",
		"jaymoskingdoms:sketchbook", "jaymoskingdoms:broad_kettle", "jaymospowers:lucky_scarf", "jaymoskingdoms:barrow_brooch");

	/** What the travelling hall ({@link CaravanHall}) brings from far away: a few of its trade's each day, and what one costs. */
	private static final Map<StoreKind, Map<String, Integer>> FAR = Map.of(
		StoreKind.GENERAL, Map.of("nautilus_shell", 10, "sponge", 16, "blue_ice", 5, "sea_pickle", 3, "shulker_shell", 40, "chorus_fruit", 4),
		StoreKind.ARMS, Map.of("wolf_armor", 14, "diamond_horse_armor", 32, "spectral_arrow", 2, "turtle_helmet", 18),
		StoreKind.PAWN, Map.of("heart_of_the_sea", 48, "music_disc_otherside", 30, "disc_fragment_5", 9, "echo_shard", 14, "recovery_compass", 60),
		StoreKind.JEWELS, Map.of("amethyst_cluster", 5, "prismarine_crystals", 4, "ender_pearl", 8, "golden_apple", 20));
	private static final int FAR_EACH_DAY = 2;

	private StoreStock() {
	}

	/** (called as the game starts, so the attachments are known before a world loads) */
	static void register() {
		JaymosKingdoms.LOGGER.debug("storefront stock: {} {} {}", FILLED, PAID, BOUGHT);
	}

	// ---- the morning's shelves ----------------------------------------------------------------------------------------

	/** {@code v} fills the shelves for the day, unless they have already. With no town (a trade city's stall) it all comes by caravan. */
	static void fill(ServerLevel level, @Nullable Faction f, StoreKind kind, Villager v) {
		long day = Quests.day(level);
		if (v.getAttachedOrElse(FILLED, -1L) == day && !v.getOffers().isEmpty()) {
			return;
		}
		v.setAttached(FILLED, day);
		v.setOffers(shelves(level, f, kind, v, RandomSource.create(day * 341873128712L ^ (f == null ? v.getUUID().getLeastSignificantBits() : f.id()) * 132897987541L ^ kind.ordinal())));
	}

	private static MerchantOffers shelves(ServerLevel level, @Nullable Faction f, StoreKind kind, Villager v, RandomSource random) {
		MinecraftServer server = level.getServer();
		Map<Item, Integer> left = new HashMap<>();
		for (MerchantOffer o : v.getOffers()) {
			if (o.getXp() == SHELF) {
				left.merge(o.getResult().getItem(), Math.max(0, o.getMaxUses() - o.getUses()), Integer::sum);
			}
		}
		boolean stores = f != null && Storage.loaded(level, f);
		float come = f == null ? 1.0F : Economy.underAttack(server, f) ? 0.0F : switch (Wealth.of(server, f)) {
			case POOR -> 0.35F;
			case PROSPEROUS -> 0.7F;
			case WEALTHY -> 1.0F;
		};
		MerchantOffers out = new MerchantOffers();
		for (StoreKind.Ware w : kind.wares()) {
			Item item = StoreKind.item(w.item()), from = w.from() == null ? null : StoreKind.item(w.from());
			if (item == null || w.from() != null && from == null) {
				continue;
			}
			int had = Math.min(w.most(), left.getOrDefault(item, 0)), room = w.most() - had, got = 0;
			if (from == null || f == null) {
				got = random.nextFloat() < CAME_IN ? Math.min(room, Math.round(w.most() * come)) : 0;
			} else if (stores && room > 0) {
				got = Math.min(room, Math.max(0, Storage.count(level, f, from) - KEPT_BACK) / w.each());
				if (got > 0) {
					got = take(level, f, from, got * w.each()) / w.each();
				}
			}
			out.add(sells(new ItemStack(item, w.count()), w.price(), had + got, SHELF));
		}
		if (kind == StoreKind.JEWELS) {
			jewels(level, out, random, come);
		} else if (kind == StoreKind.PAWN) {
			for (int i = Math.round(ODDMENTS * Math.max(0.5F, come)); i > 0; i--) {
				Item odd = StoreKind.item(ODDS.get(random.nextInt(ODDS.size())));
				if (odd != null && out.stream().noneMatch(o -> o.getResult().is(odd))) {
					ItemStack stack = new ItemStack(odd);
					out.add(sells(stack, price(worth(server, stack) * 1.1F), 1, SHELF));
				}
			}
		}
		if (CaravanHall.is(v)) {
			List<String> far = new ArrayList<>(new java.util.TreeSet<>(FAR.getOrDefault(kind, Map.of()).keySet()));
			for (int i = 0; i < FAR_EACH_DAY && !far.isEmpty(); i++) {
				String id = far.remove(random.nextInt(far.size()));
				Item item = StoreKind.item(id);
				if (item != null) {
					out.add(sells(new ItemStack(item), FAR.get(kind).get(id), 1 + random.nextInt(2), SHELF));
				}
			}
		}
		for (ItemStack used : v.getAttachedOrElse(BOUGHT, List.<ItemStack>of())) {
			out.add(sells(used.copy(), price(worth(server, used) * (long)used.getCount() * SECOND_HAND_PRICE), 1, USED));
		}
		for (StoreKind.Want w : kind.wants()) {
			Item item = StoreKind.item(w.item());
			if (item != null) {
				out.add(new MerchantOffer(new ItemCost(item, w.count()), new ItemStack(Items.EMERALD, w.price()), WANTED_USES, WANTED, 0.05F));
			}
		}
		return out;
	}

	/** Takes {@code n} of {@code item} out of the town's stores, however many stacks it's in; how many it got. */
	private static int take(ServerLevel level, Faction f, Item item, int n) {
		int got = 0;
		while (got < n) {
			int some = Storage.take(level, f, item, Math.min(64, n - got)).getCount();
			if (some == 0) {
				break;
			}
			got += some;
		}
		return got;
	}

	private static MerchantOffer sells(ItemStack what, int emeralds, int stock, int mark) {
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), Optional.empty(), what, 0, stock, mark, 0.05F, 0);
	}

	/** {@code milli} as a price in whole emeralds. */
	private static int price(float milli) {
		return Math.max(1, Math.min(64, (int)Math.ceil(milli / 1000.0F)));
	}

	/** The jeweller's own pieces for the day, set with gems, and a few baubles. */
	private static void jewels(ServerLevel level, MerchantOffers out, RandomSource random, float come) {
		List<String> gems = GEMS.keySet().stream().sorted().toList();
		for (int i = 0; i < PIECES; i++) {
			int kind = random.nextInt(PIECE_IDS.size()), grade = random.nextInt(GRADES.size());
			ItemStack piece = piece(level, PIECE_IDS.get(kind), METALS.get(random.nextInt(METALS.size())), gems.get(random.nextInt(gems.size())),
				CUTS.get(random.nextInt(CUTS.size())), GRADES.get(grade));
			if (!piece.isEmpty()) {
				// (never less than they'd give for it themselves)
				out.add(sells(piece, Math.max(8 + kind * 3 + grade * 2, price(worth(level.getServer(), piece) * 1.25F)), 1, SHELF));
			}
		}
		for (int i = Math.round(BAUBLES * come); i > 0; i--) {
			Item bauble = StoreKind.item("jaymospowers:" + BAUBLE_WARES.get(random.nextInt(BAUBLE_WARES.size())));
			if (bauble != null && out.stream().noneMatch(o -> o.getResult().is(bauble))) {
				ItemStack stack = new ItemStack(bauble);
				out.add(sells(stack, price(worth(level.getServer(), stack) * 1.25F), 1, SHELF));
			}
		}
	}

	/** A finished piece of Powers' jewellery (as its bench makes it), or empty without Powers. */
	private static ItemStack piece(ServerLevel level, String id, String metal, String gem, String cut, String grade) {
		if (StoreKind.item("jaymospowers:" + id) == null) {
			return ItemStack.EMPTY;
		}
		CompoundTag stone = new CompoundTag();
		stone.putString("gem", gem);
		stone.putString("cut", cut);
		stone.putString("quality", grade);
		ListTag strings = new ListTag(), colours = new ListTag();
		strings.add(StringTag.valueOf(metal));
		strings.add(StringTag.valueOf(cut));
		colours.add(IntTag.valueOf(GEMS.get(gem)));
		CompoundTag model = new CompoundTag();
		model.put("strings", strings);
		model.put("colors", colours);
		CompoundTag parts = new CompoundTag();
		parts.putString("jaymospowers:jewel_metal", metal);
		parts.putString("jaymospowers:forging_grade", grade);
		parts.put("jaymospowers:cut_gem", stone);
		parts.put("minecraft:custom_model_data", model);
		CompoundTag tag = new CompoundTag();
		tag.putString("id", "jaymospowers:" + id);
		tag.putInt("count", 1);
		tag.put("components", parts);
		ItemStack made = ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
		if (!made.isEmpty()) {
			made.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers." + id + ".named", Component.translatable("jewel_metal.jaymospowers." + metal),
				Component.translatable("gem.jaymospowers." + gem)));
		}
		return made;
	}

	// ---- out of your pack ---------------------------------------------------------------------------------------------

	/** (VillagerPriceMixin, as the trade opens, before the prices are set in coin) what a jeweller or pawnbroker gives for what {@code player} carries. */
	static void offers(Villager v, Player player) {
		StoreKind kind = Storefronts.kind(v);
		if (kind != StoreKind.JEWELS && kind != StoreKind.PAWN || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		MerchantOffers offers = v.getOffers();
		offers.removeIf(o -> o.getXp() == PACK);
		float share = kind == StoreKind.JEWELS ? JEWELLER_PAYS : PAWNBROKER_PAYS;
		long purse = purse(level, kind, v);
		List<ItemStack> seen = new ArrayList<>();
		for (int slot = 0; slot < 36 && seen.size() < PACK_SHOWN; slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (stack.isEmpty() || Currency.byItem(stack.getItem()) != null || stack.is(Items.EMERALD) || kind == StoreKind.JEWELS && !jewel(stack)
				|| seen.stream().anyMatch(s -> ItemStack.isSameItemSameComponents(s, stack))) {
				continue;
			}
			long worth = worth(level.getServer(), stack);
			if (worth < JUNK) {
				continue;
			}
			float pays = worth * share;
			int have = 0;
			for (int i = 0; i < 36; i++) {
				ItemStack other = player.getInventory().getItem(i);
				have += ItemStack.isSameItemSameComponents(other, stack) ? other.getCount() : 0;
			}
			// (as few at a time as fetch a whole emerald's worth)
			int each = Math.max(1, (int)Math.ceil(1000.0F / pays));
			if (each > Math.min(have, stack.getMaxStackSize())) {
				continue;
			}
			int emeralds = Math.max(1, Math.min(64, (int)(pays * each / 1000.0F)));
			seen.add(stack);
			offers.add(new MerchantOffer(cost(stack, each), Optional.empty(), new ItemStack(Items.EMERALD, emeralds), 0,
				(int)Math.min(have / each, purse / (emeralds * 1000L)), PACK, 0.0F, 0));
		}
	}

	/** {@code each} of exactly {@code stack} (its enchantments, its gem, its wear), so nothing else passes for it. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	/** How many bars (or gems) go into each piece of gear, by the end of its id. */
	private static final Map<String, Integer> BARS = Map.ofEntries(Map.entry("_helmet", 5), Map.entry("_chestplate", 8), Map.entry("_leggings", 7), Map.entry("_boots", 4),
		Map.entry("_sword", 2), Map.entry("_axe", 3), Map.entry("_pickaxe", 3), Map.entry("_shovel", 1), Map.entry("_hoe", 2), Map.entry("_spear", 1), Map.entry("_horse_armor", 8));
	/** What each metal's gear is made of. */
	private static final Map<String, Item> METAL = Map.of("copper", Items.COPPER_INGOT, "iron", Items.IRON_INGOT, "golden", Items.GOLD_INGOT, "diamond", Items.DIAMOND);

	/** What the metal in vanilla's forged gear is worth: its grid recipes are switched off (Powers' smithing), so {@link Economy#worth} has no price for it. */
	private static long forged(MinecraftServer server, ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		int cut = id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? id.getPath().indexOf('_') : -1;
		Item metal = cut < 0 ? null : METAL.get(id.getPath().substring(0, cut));
		Integer bars = metal == null ? null : BARS.get(id.getPath().substring(cut));
		return bars == null ? 0L : Math.round(Economy.worth(server, metal) * bars * (double)Economy.MADE_SHARE);
	}

	private static ItemCost cost(ItemStack stack, int each) {
		if (stack.getComponentsPatch().isEmpty()) {
			return new ItemCost(stack.getItem(), each);
		}
		DataComponentExactPredicate.Builder exact = DataComponentExactPredicate.builder();
		for (TypedDataComponent<?> part : stack.getComponentsPatch().split().added()) {
			exact.expect((DataComponentType)part.type(), part.value());
		}
		return new ItemCost(stack.getItem().builtInRegistryHolder(), each, exact.build());
	}

	/** Jewellery, a bauble, or a gem to set. */
	static boolean jewel(ItemStack stack) {
		if (stack.is(Items.DIAMOND) || stack.is(Items.AMETHYST_SHARD) || stack.is(Items.LAPIS_LAZULI) || stack.is(Items.GOLD_INGOT) || stack.is(Items.QUARTZ)) {
			return true;
		}
		Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return bauble(stack) || key.getNamespace().equals("jaymospowers") && (key.getPath().equals("cut_gem") || key.getPath().endsWith("_gemstone")
			|| key.getPath().endsWith("_frame"));
	}

	private static boolean bauble(ItemStack stack) {
		// (a lantern hangs on a belt too, but it's no jewel)
		return !BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("minecraft")
			&& SLOTS.stream().anyMatch(s -> stack.is(TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("jaymospowers", "baubles/" + s))));
	}

	/** What one of {@code stack} is worth (milli): a bauble by its rarity at least, and less the more worn it is. */
	static long worth(MinecraftServer server, ItemStack stack) {
		long worth = Math.max(Economy.worth(server, stack.getItem()), forged(server, stack));
		if (bauble(stack)) {
			worth = Math.max(worth, BAUBLE_WORTH[Math.min(BAUBLE_WORTH.length - 1, stack.getRarity().ordinal())]);
		}
		if (stack.isDamageableItem()) {
			worth = Math.round(worth * (1.0 - 0.8 * stack.getDamageValue() / stack.getMaxDamage()));
		}
		return worth;
	}

	/** What {@code v} can still pay out today (milli). */
	private static long purse(ServerLevel level, StoreKind kind, Villager v) {
		List<Long> paid = v.getAttachedOrElse(PAID, List.<Long>of());
		long full = (kind == StoreKind.JEWELS ? JEWELLER_PURSE : PAWNBROKER_PURSE) * 1000L;
		return paid.size() == 2 && paid.getFirst() == Quests.day(level) ? Math.max(0L, full - paid.getLast()) : full;
	}

	// ---- after a trade ------------------------------------------------------------------------------------------------

	/** (VillagerTradeMixin) one trade went through: what they bought goes to the town, or back on the shelf. */
	static void traded(Villager v, ServerPlayer player, MerchantOffer offer) {
		StoreKind kind = Storefronts.kind(v);
		if (kind == null || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		switch (offer.getXp()) {
			case WANTED -> {
				Faction f = Quests.settlement(level, v);
				if (f != null && Storage.loaded(level, f)) {
					Storage.put(level, f, offer.getItemCostA().itemStack().copy());
				}
			}
			case PACK -> {
				ItemStack got = offer.getItemCostA().itemStack().copy();
				float share = kind == StoreKind.JEWELS ? JEWELLER_PAYS : PAWNBROKER_PAYS;
				long paid = Math.round(worth(level.getServer(), got) * (double)got.getCount() * share);
				long full = (kind == StoreKind.JEWELS ? JEWELLER_PURSE : PAWNBROKER_PURSE) * 1000L;
				v.setAttached(PAID, List.of(Quests.day(level), full - Math.max(0L, purse(level, kind, v) - paid)));
				List<ItemStack> shelf = new ArrayList<>(v.getAttachedOrElse(BOUGHT, List.<ItemStack>of()));
				shelf.add(got);
				while (shelf.size() > SECOND_HAND) {
					shelf.removeFirst();
				}
				v.setAttached(BOUGHT, List.copyOf(shelf));
			}
			case USED -> {
				List<ItemStack> shelf = new ArrayList<>(v.getAttachedOrElse(BOUGHT, List.<ItemStack>of()));
				for (int i = 0; i < shelf.size(); i++) {
					if (ItemStack.isSameItemSameComponents(shelf.get(i), offer.getResult())) {
						shelf.remove(i);
						break;
					}
				}
				v.setAttached(BOUGHT, List.copyOf(shelf));
			}
			default -> {
			}
		}
	}

	/** What stands on the counter: the first few things for sale that aren't sold out, one of each. */
	static List<ItemStack> onShow(Villager v, int most) {
		List<ItemStack> out = new ArrayList<>();
		for (MerchantOffer o : v.getOffers()) {
			ItemStack what = o.getResult();
			if (out.size() < most && !o.isOutOfStock() && !what.is(Items.EMERALD) && Currency.byItem(what.getItem()) == null
				&& out.stream().noneMatch(s -> s.is(what.getItem()))) {
				out.add(what.copyWithCount(1));
			}
		}
		return out;
	}
}
