package com.jaymoskingdoms;

import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The five trades of the Homesteads mod (Voxel Forge Studios; all rights reserved, shipped unchanged by id, nothing of
 * it copied: only its profession and bench ids are named here). Homesteads adds the trades, their benches and their
 * farmsteads, and no doings of any kind; what they do is ours ({@link Steadings}, {@link SteadingTrips}, WorkScenes,
 * TownWork). Andy (2026-12-10): "this should help the MCA out on their own pickup new actions".
 * <p>Each trade: its profession id, its bench, the tool it holds at work (Andy's pick w3), and what it has to sell
 * on a market trip ({@link #goods}, pick g1).
 */
public enum HomesteadTrades {
	/** Fells and cuts wood at the Wood Work Log. */
	LUMBERJACK("lumber_jack", "wood_work_log", "minecraft:iron_axe", Items.IRON_AXE),
	/** Homesteads' "home_steader", shown as Trapper: hides and leather at the Tanning Rack. */
	TRAPPER("home_steader", "tanning_rack", "jaymoskitchen:flint_knife", Items.SHEARS),
	/** Hives and honey at the Honey Bottling Station. */
	BEEKEEPER("bee_keeper", "honey_bottling_station", "minecraft:honey_bottle", Items.HONEY_BOTTLE),
	/** Gravel sifted and rock tapped at the Prospector's Bench: a gold pan, else a pick. */
	PROSPECTOR("prospector", "prospectors_bench", "jaymospowers:pan", Items.IRON_PICKAXE),
	/** Flowers, herbs and dyes at the Forager Bench, with a basket. */
	FORAGER("forager", "forager_bench", "jaymoskitchen:wooden_basket", Items.BUNDLE);

	static final String MOD = "homesteads";
	/** Work bubbles (WorkScenes.bubble) are this and up: past every errand's ({@link ErrandWork#ICON_BASE} and up). */
	static final byte WORK_BUBBLES = 100;

	public final String profession;
	final String bench;
	private final String toolId;
	private final Item toolFallback;
	private final ResourceKey<VillagerProfession> key;

	HomesteadTrades(String profession, String bench, String toolId, Item toolFallback) {
		this.profession = profession;
		this.bench = bench;
		this.toolId = toolId;
		this.toolFallback = toolFallback;
		this.key = ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.fromNamespaceAndPath(MOD, profession));
	}

	ResourceKey<VillagerProfession> key() {
		return this.key;
	}

	/** Lang name of the trade for our lines ({@code lumberjack}, {@code trapper}...). */
	String id() {
		return this.name().toLowerCase(java.util.Locale.ROOT);
	}

	/** The tool in their hand at work (another mod's when it's there). */
	Item tool() {
		Identifier id = Identifier.tryParse(this.toolId);
		return id == null ? this.toolFallback : BuiltInRegistries.ITEM.getOptional(id).orElse(this.toolFallback);
	}

	/** Their bench, or null while Homesteads isn't loaded. */
	@Nullable Block benchBlock() {
		return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(MOD, this.bench)).orElse(null);
	}

	/** What a steading of this trade takes to market (g1): its own make, never its food or tools. */
	Predicate<ItemStack> goods() {
		return switch (this) {
			case LUMBERJACK -> s -> s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS) || s.is(Items.CHARCOAL) || s.is(Items.STICK);
			case TRAPPER -> s -> s.is(Items.LEATHER) || s.is(Items.RABBIT_HIDE) || s.is(Items.RABBIT_FOOT) || s.is(Items.FEATHER)
				|| s.is(Items.RABBIT) || s.is(Items.BONE);
			case BEEKEEPER -> s -> s.is(Items.HONEY_BOTTLE) || s.is(Items.HONEYCOMB) || s.is(Items.CANDLE) || s.is(Items.HONEY_BLOCK);
			case PROSPECTOR -> s -> s.is(Items.FLINT) || s.is(Items.IRON_NUGGET) || s.is(Items.GOLD_NUGGET) || s.is(Items.RAW_IRON)
				|| s.is(Items.RAW_COPPER) || s.is(Items.RAW_GOLD) || s.is(Items.COAL) || s.is(Items.CLAY_BALL);
			case FORAGER -> s -> block(s, net.minecraft.tags.BlockTags.FLOWERS) || s.is(ItemTags.DYES) || s.is(Items.SWEET_BERRIES) || s.is(Items.GLOW_BERRIES)
				|| s.is(Items.BROWN_MUSHROOM) || s.is(Items.RED_MUSHROOM) || Foragers.flowerGift(s);
		};
	}

	/** {@code s} is the item of a block in {@code tag} (the flower and slab tags are block tags only). */
	static boolean block(ItemStack s, net.minecraft.tags.TagKey<Block> tag) {
		return s.getItem() instanceof net.minecraft.world.item.BlockItem b && b.getBlock().defaultBlockState().is(tag);
	}

	/** The town's want of this trade's make that it counts on them first for (g1: wood, leather, honey, dye). */
	Item[] townShort() {
		return switch (this) {
			case LUMBERJACK -> new Item[] {Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.OAK_PLANKS, Items.CHARCOAL};
			case TRAPPER -> new Item[] {Items.LEATHER, Items.RABBIT_HIDE};
			case BEEKEEPER -> new Item[] {Items.HONEY_BOTTLE, Items.HONEYCOMB, Items.CANDLE};
			case PROSPECTOR -> new Item[] {Items.FLINT, Items.RAW_IRON, Items.IRON_NUGGET};
			case FORAGER -> new Item[] {Items.DYE.pick(net.minecraft.world.item.DyeColor.RED), Items.DYE.pick(net.minecraft.world.item.DyeColor.YELLOW), Items.DYE.pick(net.minecraft.world.item.DyeColor.BLUE), Items.DYE.pick(net.minecraft.world.item.DyeColor.WHITE)};
		};
	}

	/** The Homesteads trade of {@code trade}, or null if it's another. */
	public static @Nullable HomesteadTrades of(Holder<VillagerProfession> trade) {
		ResourceKey<VillagerProfession> k = trade.unwrapKey().orElse(null);
		if (k == null || !MOD.equals(k.identifier().getNamespace())) {
			return null;
		}
		for (HomesteadTrades t : values()) {
			if (t.profession.equals(k.identifier().getPath())) {
				return t;
			}
		}
		return null;
	}

	public static @Nullable HomesteadTrades of(Villager v) {
		return of(v.getVillagerData().profession());
	}

	/** (w3) The tool a work bubble shows, or null if {@code icon} isn't one (read on the client too). */
	static @Nullable Item toolOfBubble(byte icon) {
		int i = icon - WORK_BUBBLES;
		HomesteadTrades[] all = values();
		return i < 0 || i >= all.length ? null : all[i].tool();
	}

	/** The trade whose bench {@code block} is, or null. */
	static @Nullable HomesteadTrades ofBench(Block block) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		if (!MOD.equals(id.getNamespace())) {
			return null;
		}
		for (HomesteadTrades t : values()) {
			if (t.bench.equals(id.getPath())) {
				return t;
			}
		}
		return null;
	}
}
