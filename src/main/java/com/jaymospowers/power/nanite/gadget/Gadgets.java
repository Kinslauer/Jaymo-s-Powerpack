package com.jaymospowers.power.nanite.gadget;

import java.util.function.Function;
import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The nanite gadgets added after the first three (Nanite Foam, Mending and Medical Nanites live in NanoItems): Glow
 * Nanites, the Nanite Digger, the trackers, the Nanite Brush and the recall vials.
 */
public final class Gadgets {
	private Gadgets() {
	}

	private static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, path);
	}

	private static <T extends Block> T block(final String name, final Function<BlockBehaviour.Properties, T> make, final BlockBehaviour.Properties properties) {
		final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static <T extends Item> T item(final String name, final Function<Item.Properties, T> make, final Item.Properties properties) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	// ---------------------------------------------------------------- Glow Nanites

	/** A patch of Glow Nanites on a block's face: an LED light made of nanites (see GlowNanitesBlock). */
	public static final GlowNanitesBlock GLOW_NANITES_BLOCK = block("glow_nanites", GlowNanitesBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.SNOW)
		.noCollision()
		.strength(0.2F)
		.sound(SoundType.COPPER_BULB)
		.lightLevel(GlowNanitesBlock::light)
		.pushReaction(PushReaction.POPPED));
	public static final Item GLOW_NANITES = item("glow_nanites", properties -> new GlowNanitesItem(GLOW_NANITES_BLOCK, properties),
		new Item.Properties().useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON));

	// ---------------------------------------------------------------- the Nanite Digger

	/** The Nanite Digger: fill it with Seed Nanites and it digs a tunnel the way it faces (see NaniteDiggerBlock). */
	public static final NaniteDiggerBlock NANITE_DIGGER_BLOCK = block("nanite_digger", NaniteDiggerBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.METAL)
		.strength(3.5F, 6.0F)
		.requiresCorrectToolForDrops()
		.sound(SoundType.COPPER_BULB)
		.pushReaction(PushReaction.IMMOVEABLE));
	public static final Item NANITE_DIGGER = item("nanite_digger", properties -> new NaniteDiggerItem(NANITE_DIGGER_BLOCK, properties),
		new Item.Properties().useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON));
	public static final net.minecraft.world.level.block.entity.BlockEntityType<NaniteDiggerBlockEntity> NANITE_DIGGER_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, id("nanite_digger"),
		new net.minecraft.world.level.block.entity.BlockEntityType<>(NaniteDiggerBlockEntity::new, java.util.Set.of(NANITE_DIGGER_BLOCK)));

	/** A block the digger's wave has reached, turned into nanites for a moment before it dissolves (no item). */
	public static final DiggingNanitesBlock DIGGING_NANITES_BLOCK = block("digging_nanites", DiggingNanitesBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.METAL)
		.strength(-1.0F, 3600000.0F)
		.noLootTable()
		.isValidSpawn((state, level, pos, type) -> false)
		.sound(SoundType.COPPER_BULB)
		.pushReaction(PushReaction.IMMOVEABLE));
	public static final net.minecraft.world.level.block.entity.BlockEntityType<DiggingNanitesBlockEntity> DIGGING_NANITES_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, id("digging_nanites"),
		new net.minecraft.world.level.block.entity.BlockEntityType<>(DiggingNanitesBlockEntity::new, java.util.Set.of(DIGGING_NANITES_BLOCK)));

	// ---------------------------------------------------------------- the trackers

	/** A Tracker Dart: thrown, it tags what it hits for a few minutes (see Trackers). */
	public static final Item TRACKER_DART = item("tracker_dart", TrackerDartItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
	public static final net.minecraft.world.entity.EntityType<ThrownTrackerDart> TRACKER_DART_ENTITY = entity("tracker_dart",
		net.minecraft.world.entity.EntityType.Builder.<ThrownTrackerDart>of(ThrownTrackerDart::new, net.minecraft.world.entity.MobCategory.MISC)
			.sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10));

	/** Tracker Arrows: shot from a bow, they tag what they hit for a few minutes. */
	public static final Item TRACKER_ARROW = item("tracker_arrow", TrackerArrowItem::new, new Item.Properties().rarity(Rarity.UNCOMMON));
	public static final net.minecraft.world.entity.EntityType<TrackerArrow> TRACKER_ARROW_ENTITY = entity("tracker_arrow",
		net.minecraft.world.entity.EntityType.Builder.<TrackerArrow>of(TrackerArrow::new, net.minecraft.world.entity.MobCategory.MISC)
			.sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20));

	/** A Nanite Tag: put on a creature, it tags it for good. */
	public static final Item NANITE_TAG = item("nanite_tag", NaniteTagItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));

	// ---------------------------------------------------------------- the Naniteball

	/** A Naniteball: thrown like a snowball, its nanites eat at what it hits (see NaniteballRules). */
	public static final Item NANITEBALL = item("naniteball", NaniteballItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
	public static final net.minecraft.world.entity.EntityType<Naniteball> NANITEBALL_ENTITY = entity("naniteball",
		net.minecraft.world.entity.EntityType.Builder.<Naniteball>of(Naniteball::new, net.minecraft.world.entity.MobCategory.MISC)
			.sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10));

	/** A blob of a nanite creeper's goo (see NaniteGoo): no item of its own. */
	public static final net.minecraft.world.entity.EntityType<NaniteGoo> NANITE_GOO_ENTITY = entity("nanite_goo",
		net.minecraft.world.entity.EntityType.Builder.<NaniteGoo>of(NaniteGoo::new, net.minecraft.world.entity.MobCategory.MISC)
			.sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10));

	/** Nanite Arrows: shot from a bow, their nanites eat at what they hit (nanite skeletons shoot them too). */
	public static final Item NANITE_ARROW = item("nanite_arrow", NaniteArrowItem::new, new Item.Properties().rarity(Rarity.UNCOMMON));
	public static final net.minecraft.world.entity.EntityType<NaniteArrow> NANITE_ARROW_ENTITY = entity("nanite_arrow",
		net.minecraft.world.entity.EntityType.Builder.<NaniteArrow>of(NaniteArrow::new, net.minecraft.world.entity.MobCategory.MISC)
			.sized(0.5F, 0.5F).eyeHeight(0.13F).clientTrackingRange(4).updateInterval(20));

	// ---------------------------------------------------------------- the Nanite Brush

	/** The Nanite Brush: repaints wool, concrete, glass and the like in the dye in your other hand (see NanitePaint). */
	public static final Item NANITE_BRUSH = item("nanite_brush", NaniteBrushItem::new, new Item.Properties().durability(64).rarity(Rarity.UNCOMMON));

	// ---------------------------------------------------------------- recall

	/** A Recall Tonic: drink it, stand still, and you're at your bed (one use). */
	public static final Item RECALL_TONIC = item("recall_tonic", RecallTonicItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
	/** The Recall Vial, once its hub is in a block: to the hub at once, with ten seconds to go back (see Recall). */
	public static final Item RECALL_VIAL = item("recall_vial", properties -> new RecallVialItem(properties, true),
		new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
	/** The Recall Vial and Hub, as crafted: its hub goes into the first block you right-click. */
	public static final Item RECALL_VIAL_AND_HUB = item("recall_vial_and_hub", properties -> new RecallVialItem(properties, false),
		new Item.Properties().stacksTo(1).rarity(Rarity.RARE));

	private static <T extends net.minecraft.world.entity.Entity> net.minecraft.world.entity.EntityType<T> entity(final String name,
		final net.minecraft.world.entity.EntityType.Builder<T> builder) {
		final ResourceKey<net.minecraft.world.entity.EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	public static void init() {
		Trackers.init();
		NanitePaint.init();
		Recall.init();
		net.minecraft.world.level.block.DispenserBlock.registerProjectileBehavior(TRACKER_DART);
		net.minecraft.world.level.block.DispenserBlock.registerProjectileBehavior(TRACKER_ARROW);
		net.minecraft.world.level.block.DispenserBlock.registerProjectileBehavior(NANITEBALL);
		net.minecraft.world.level.block.DispenserBlock.registerProjectileBehavior(NANITE_ARROW);
		NaniteEating.init();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.accept(NANITE_DIGGER);
			output.accept(TRACKER_DART);
			output.accept(TRACKER_ARROW);
			output.accept(NANITEBALL);
			output.accept(NANITE_ARROW);
			output.accept(NANITE_TAG);
			output.accept(NANITE_BRUSH);
			// (no Glow Nanites item nor Recall, Andy's nanite picks H8 and H12: the glow panels are only built into places, Q10)
		});
	}
}
