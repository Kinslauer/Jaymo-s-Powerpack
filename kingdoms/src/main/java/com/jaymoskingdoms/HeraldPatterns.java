package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.entity.BannerPattern;

/**
 * Herald patterns (after Andy's Legacy of Iberia pick m2, "New banner patterns for sale"): twelve old-heraldry devices
 * of our own for the loom, three to a pattern item (the loom offers every pattern in the item's tag,
 * {@code banner_pattern/pattern_item/<group>}): the Court pattern (crown, key, chequer), the Field pattern (lion, boar,
 * oak), the Town pattern (tower, bridge, cog) and the Pilgrim pattern (sun, mullet, scallop). Drawn, with their data and
 * lang, by {@code tools/gen_herald_patterns.py}.
 * <ul>
 * <li>A master-hand cartographer may sell them (data: {@code villager_trade/cartographer/4}, the level 4 trade tag), and
 * every trade city's market steward always does ({@link #stewardWares}, stocked by {@code Titansmiths.restock}). Both
 * are priced in emeralds and asked in the coin of the town or city they stand in ({@code Currencies#localize}).</li>
 * <li>Realms bear them: {@link #DEVICES} are the charges a realm's arms may carry within a bordure or between an
 * indented chief and base ({@code Outfits.Heraldry}), on its banners, shields and keep.</li>
 * </ul>
 */
public final class HeraldPatterns {
	// ---- tuning ----
	/** A pattern item's price at the market steward (emeralds, before the city's coin), its stock a day, and the XP. */
	static final int PRICE = 8, USES = 4, XP = 15;

	/** The pattern items, by group, and the patterns each one gives the loom (as the generator writes their tags). */
	static final Map<String, List<String>> GROUPS = Map.of(
		"court", List.of("crown", "key", "chequer"),
		"field", List.of("lion", "boar", "oak"),
		"town", List.of("tower", "bridge", "ship"),
		"pilgrim", List.of("sun", "star", "shell"));
	/** The order the items are made and sold in. */
	private static final List<String> ORDER = List.of("court", "field", "town", "pilgrim");

	/**
	 * The devices a realm's arms may bear ({@code Outfits.Heraldry#device} is a place in this list, so only ever add to
	 * its end). The chequer is left out: it covers the whole field.
	 */
	static final List<ResourceKey<BannerPattern>> DEVICES = List.of(key("tower"), key("lion"), key("sun"), key("key"), key("ship"),
		key("crown"), key("shell"), key("boar"), key("star"), key("oak"), key("bridge"));

	/** The pattern items, in {@link #ORDER}. */
	public static final List<Item> ITEMS = new ArrayList<>();

	private HeraldPatterns() {
	}

	static void register() {
		for (String group : ORDER) {
			ITEMS.add(item(group));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> ITEMS.forEach(output::accept));
	}

	private static ResourceKey<BannerPattern> key(String name) {
		return ResourceKey.create(Registries.BANNER_PATTERN, JaymosKingdoms.id(name));
	}

	/** The pattern item {@code <group>_banner_pattern}, giving the loom its tag's patterns. */
	private static Item item(String group) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(group + "_banner_pattern"));
		TagKey<BannerPattern> tag = TagKey.create(Registries.BANNER_PATTERN, JaymosKingdoms.id("pattern_item/" + group));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.UNCOMMON)
			.delayedComponent(DataComponents.PROVIDES_BANNER_PATTERNS, registries -> registries.lookupOrThrow(Registries.BANNER_PATTERN).getOrThrow(tag))));
	}

	/** What a trade city's market steward sells: every herald pattern item. */
	static MerchantOffers stewardWares() {
		MerchantOffers o = new MerchantOffers();
		for (Item item : ITEMS) {
			o.add(new MerchantOffer(new ItemCost(Items.EMERALD, PRICE), new ItemStack(item), USES, XP, 0.05F));
		}
		return o;
	}
}
