package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The eight storefronts a town keeps (Andy's Storefront picks, 2026-12-27: "baker, general store, tailor, apothecary,
 * armourer, bookseller, jeweller, pawnbroker"), each with its own hours, sign and wares. Its {@link #id} names both its
 * building and its keeper's profession. {@link Storefronts} raises them and keeps their day, {@link StoreStock} their
 * shelves.
 *
 * <p>How many a town has goes by its size: a kingdom's capital all of them as it grows (the jeweller only in a wealthy
 * one), a fiefdom three and a village two, which ones being its own luck.
 */
enum StoreKind {
	GENERAL("shop_general", TradeSignBlock.Mark.SACK, 7, 17, 12),
	BAKER("shop_baker", TradeSignBlock.Mark.LOAF, 6, 13, 14),
	TAILOR("shop_tailor", TradeSignBlock.Mark.SHEARS, 8, 16, 16),
	APOTHECARY("shop_apothecary", TradeSignBlock.Mark.MORTAR, 7, 17, 18),
	ARMS("shop_arms", TradeSignBlock.Mark.SHIELD, 8, 17, 20),
	PAWN("shop_pawn", TradeSignBlock.Mark.COINS, 10, 17, 26),
	BOOKS("shop_books", TradeSignBlock.Mark.BOOK, 9, 17, 28),
	JEWELS("shop_jewels", TradeSignBlock.Mark.RING, 10, 16, 32);

	/** How many storefronts a fiefdom and a village keep. */
	static final int IN_FIEFDOM = 3, IN_VILLAGE = 2;
	/** The people a fiefdom or a village needs for its first storefront, and how many more for each after it. */
	private static final int FIRST_FIEF = 12, FIRST_VILLAGE = 8, EACH_MORE = 4;

	/** The building's and the profession's id. */
	final String id;
	final TradeSignBlock.Mark mark;
	/** The hours it's open, by the clock (6 is dawn). */
	final int opens, shuts;
	/** A capital this big (people) raises it. */
	final int size;

	StoreKind(String id, TradeSignBlock.Mark mark, int opens, int shuts, int size) {
		this.id = id;
		this.mark = mark;
		this.opens = opens;
		this.shuts = shuts;
		this.size = size;
	}

	static @Nullable StoreKind of(String id) {
		for (StoreKind k : values()) {
			if (k.id.equals(id)) {
				return k;
			}
		}
		return null;
	}

	/** Within its hours at {@code time} of day (0 is six in the morning). */
	boolean hours(long time) {
		return time >= tick(this.opens) && time < tick(this.shuts);
	}

	/** The time of day (ticks) at {@code hour} o'clock. */
	static long tick(int hour) {
		return Math.floorMod(hour - 6, 24) * 1000L;
	}

	/** {@code f} may raise this one: it's among those its size keeps, and it's big enough for it. */
	boolean mayBuild(MinecraftServer server, Faction f) {
		if (this == JEWELS && !Wealth.atLeast(server, f, Wealth.Tier.WEALTHY)) {
			return false;
		}
		int people = Planner.size(f);
		if (f.type() == FactionType.KINGDOM) {
			return people >= this.size;
		}
		int place = of(f).indexOf(this);
		return place >= 0 && people >= (f.type() == FactionType.FIEFDOM ? FIRST_FIEF : FIRST_VILLAGE) + place * EACH_MORE;
	}

	/** The storefronts a fiefdom or a village keeps, always the same ones for the same place (a kingdom: all). */
	static List<StoreKind> of(Faction f) {
		List<StoreKind> all = new ArrayList<>(List.of(values()));
		if (f.type() == FactionType.KINGDOM) {
			return all;
		}
		// (a small place has no use for a jeweller)
		all.remove(JEWELS);
		Collections.shuffle(all, new Random(f.id() * 7919L + 31L));
		return all.subList(0, f.type() == FactionType.FIEFDOM ? IN_FIEFDOM : IN_VILLAGE);
	}

	// ---- wares --------------------------------------------------------------------------------------------------------

	/**
	 * Something on the shelf: {@code count} of {@code item} for {@code price} emeralds' worth, {@code most} of them at a
	 * time. Each takes {@code each} of {@code from} out of the town's stores; with no {@code from}, caravans bring it.
	 */
	record Ware(String item, int count, int price, int most, @Nullable String from, int each) {
	}

	/** Something they buy: {@code count} of {@code item} for {@code price} emeralds' worth. It goes to the town's stores. */
	record Want(String item, int count, int price) {
	}

	private static Ware ware(String item, int count, int price, int most, String from, int each) {
		return new Ware(item, count, price, most, from, each);
	}

	private static Ware brought(String item, int count, int price, int most) {
		return new Ware(item, count, price, most, null, 0);
	}

	/** What it sells every day (the jeweller's pieces and the pawnbroker's oddments change: {@link StoreStock}). */
	List<Ware> wares() {
		return switch (this) {
			case GENERAL -> List.of(ware("torch", 16, 1, 8, "coal", 4), ware("lantern", 1, 2, 6, "iron_nugget", 8), brought("jaymoskingdoms:climbing_rope", 1, 3, 4),
				ware("bucket", 1, 4, 4, "iron_ingot", 3), ware("shears", 1, 3, 3, "iron_ingot", 2), ware("flint_and_steel", 1, 2, 4, "flint", 1),
				ware("iron_pickaxe", 1, 5, 3, "iron_ingot", 3), ware("iron_axe", 1, 5, 3, "iron_ingot", 3), ware("iron_shovel", 1, 3, 3, "iron_ingot", 1),
				ware("ladder", 8, 1, 6, "stick", 14), ware("chest", 1, 1, 6, "oak_planks", 8), ware("string", 6, 1, 6, "string", 6),
				brought("jaymoskitchen:waterskin_leather", 1, 4, 3), brought("jaymoskitchen:soap", 2, 1, 6), brought("lead", 1, 2, 4), brought("bundle", 1, 4, 2),
				brought("candle", 4, 1, 6), brought("jaymospowers:backpack", 1, 14, 1));
			case BAKER -> List.of(ware("bread", 3, 1, 16, "bread", 3), ware("jaymoskitchen:flatbread", 4, 1, 8, "wheat", 4), ware("cookie", 8, 1, 8, "wheat", 2),
				ware("jaymoskitchen:honey_bun", 2, 1, 6, "wheat", 4), ware("pumpkin_pie", 1, 1, 6, "pumpkin", 1), ware("jaymoskitchen:apple_pie", 1, 3, 3, "apple", 4),
				ware("jaymoskitchen:shepherds_pie", 1, 3, 3, "mutton", 2), ware("cake", 1, 4, 2, "wheat", 6), brought("jaymoskitchen:chocolate_pie", 1, 4, 2),
				brought("jaymoskitchen:lemon_tart", 1, 2, 4));
			case TAILOR -> List.of(ware("jaymoskingdoms:linen_shirt", 1, 3, 3, "string", 8), ware("jaymoskingdoms:wool_tunic", 1, 5, 3, "white_wool", 4),
				ware("jaymoskingdoms:breeches", 1, 3, 3, "string", 8), brought("jaymoskingdoms:cloak_brown", 1, 6, 2), brought("jaymoskingdoms:cloak_green", 1, 6, 2),
				ware("leather_boots", 1, 3, 3, "leather", 4), brought("jaymospowers:needle_and_thread", 1, 1, 6), ware("white_wool", 4, 1, 8, "white_wool", 4),
				brought("jaymoskitchen:hemp_cloth", 4, 1, 6), brought("red_dye", 4, 1, 4), brought("blue_dye", 4, 1, 4), brought("yellow_dye", 4, 1, 4),
				brought("green_dye", 4, 1, 4), brought("black_dye", 4, 1, 4), brought("jaymoskingdoms:wanderers_trousers", 1, 4, 2));
			case APOTHECARY -> List.of(ware("jaymospowers:linen_bandage", 2, 1, 10, "string", 4), brought("jaymospowers:splint", 1, 2, 4),
				brought("jaymospowers:burn_salve", 1, 3, 4), brought("jaymospowers:knitbone_poultice", 1, 4, 3), brought("jaymospowers:garlic_poultice", 1, 3, 4),
				brought("jaymospowers:antifungal_tonic", 1, 4, 3), brought("jaymospowers:willow_bark_tea", 1, 2, 4), brought("jaymospowers:chamomile_tea", 1, 2, 4),
				brought("jaymoskingdoms:antidote", 1, 5, 3), brought("jaymoskingdoms:herbal_tonic", 1, 4, 3), ware("honey_bottle", 1, 1, 6, "honey_bottle", 1),
				brought("glistering_melon_slice", 1, 3, 3));
			case ARMS -> List.of(ware("iron_sword", 1, 7, 3, "iron_ingot", 3), ware("iron_spear", 1, 6, 3, "iron_ingot", 2), ware("shield", 1, 5, 3, "iron_ingot", 2),
				ware("bow", 1, 4, 3, "string", 3), ware("crossbow", 1, 7, 2, "iron_ingot", 2), ware("arrow", 16, 2, 8, "flint", 4), ware("iron_helmet", 1, 6, 2, "iron_ingot", 5),
				ware("iron_chestplate", 1, 11, 2, "iron_ingot", 8), ware("iron_leggings", 1, 9, 2, "iron_ingot", 7), ware("iron_boots", 1, 5, 2, "iron_ingot", 4),
				ware("leather_chestplate", 1, 4, 2, "leather", 8), brought("jaymoskingdoms:arming_doublet", 1, 5, 2), brought("jaymoskingdoms:arming_cap", 1, 2, 2),
				brought("jaymospowers:armour_oil", 1, 2, 4), brought("jaymoskingdoms:aketon", 1, 6, 2));
			case BOOKS -> List.of(ware("paper", 8, 1, 8, "sugar_cane", 8), ware("book", 1, 2, 6, "leather", 1), ware("writable_book", 1, 3, 4, "leather", 1),
				brought("ink_sac", 3, 1, 4), brought("map", 1, 4, 3), brought("compass", 1, 4, 3), ware("bookshelf", 1, 6, 3, "leather", 3),
				brought("jaymoskingdoms:almanac", 1, 5, 2), brought("jaymoskingdoms:bestiary", 1, 8, 1), brought("jaymoskingdoms:book_of_manners", 1, 5, 1),
				brought("jaymoskingdoms:horse_handbook", 1, 5, 1), brought("jaymoskingdoms:fencing_manual", 1, 8, 1), brought("jaymospowers:apothecary_codex", 1, 6, 1));
			case JEWELS -> List.of(brought("gold_ingot", 1, 4, 4), brought("amethyst_shard", 4, 2, 4), brought("lapis_lazuli", 6, 2, 4), brought("spyglass", 1, 8, 1));
			case PAWN -> List.of();
		};
	}

	/** What it always buys, by name. */
	List<Want> wants() {
		return switch (this) {
			case GENERAL -> List.of(new Want("string", 18, 1), new Want("coal", 18, 1), new Want("leather", 7, 1), new Want("iron_ingot", 5, 1), new Want("flint", 36, 1));
			case BAKER -> List.of(new Want("wheat", 26, 1), new Want("egg", 20, 1), new Want("pumpkin", 9, 1), new Want("apple", 16, 1), new Want("honeycomb", 9, 1));
			case TAILOR -> List.of(new Want("white_wool", 14, 1), new Want("string", 18, 1), new Want("leather", 7, 1), new Want("rabbit_hide", 20, 1),
				new Want("jaymoskitchen:hemp_cloth", 12, 1));
			case APOTHECARY -> List.of(new Want("jaymospowers:chamomile", 12, 1), new Want("jaymospowers:comfrey", 12, 1), new Want("spider_eye", 12, 1),
				new Want("glass_bottle", 12, 1), new Want("honey_bottle", 6, 1), new Want("brown_mushroom", 28, 1));
			case ARMS -> List.of(new Want("iron_ingot", 5, 1), new Want("leather", 7, 1), new Want("flint", 36, 1), new Want("feather", 28, 1), new Want("diamond", 1, 6));
			case BOOKS -> List.of(new Want("paper", 26, 1), new Want("book", 4, 1), new Want("ink_sac", 14, 1), new Want("leather", 7, 1));
			case JEWELS, PAWN -> List.of();
		};
	}

	/** The item {@code id} names (the game's own when no mod is named), or null if there's no such thing. */
	static @Nullable Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		Item item = key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
		return item == Items.AIR ? null : item;
	}
}
