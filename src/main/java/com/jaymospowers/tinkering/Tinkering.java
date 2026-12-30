package com.jaymospowers.tinkering;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.smeltery.Melting;
import com.jaymospowers.tinkering.smeltery.Molten;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.part.PartCastItem;
import slimeknights.tconstruct.library.tools.part.ToolPartItem;
import slimeknights.tconstruct.shared.TinkerMaterials;
import slimeknights.tconstruct.tools.stats.HandleMaterialStats;

/**
 * What our pack adds to Tinkers' Construct (Jaymo's Tinkering, the port in {@code tinkering/}): the metals only we have,
 * our weapon heads, the forge and its anvil ({@code smithing}), crude tools, kilns, coke and the rest. The tools, tables
 * and smeltery themselves are the port's; {@link ToolStats}, {@link TinkerMaterial}, {@link PartType} and
 * {@code smeltery/Molten} are how our code names its things. Our materials' data comes from tools/tinkering_data.py.
 */
public final class Tinkering {
	/** (0.11.77) The weapon head a Weapon Cast casts ({@link WeaponParts}), by the head's id. */
	public static DataComponentType<String> WEAPON_CAST;
	/** (0.11.77) What a weapon head is made of ({@link WeaponParts.Metal}). */
	public static DataComponentType<String> WEAPON_PART_METAL;
	/** Swords' guards, for weapon heads ({@link WeaponParts}). */
	public static ToolPartItem CROSSGUARD;
	/** The cast a weapon head leaves in gold, for whichever head it holds ({@link #WEAPON_CAST}). */
	public static Item WEAPON_CASTING;
	/** The ingot of every metal our code names but iron, gold and copper: Tinkers' own, and ours. */
	public static final Map<Molten, Item> ALLOY_INGOTS = new EnumMap<>(Molten.class);
	/** (0.8.111) Silver: its ores (stone and deepslate), raw ore, ingot (in {@link #ALLOY_INGOTS}), nugget and blocks. */
	public static Block SILVER_ORE, DEEPSLATE_SILVER_ORE, RAW_SILVER_BLOCK, SILVER_BLOCK;
	public static Item RAW_SILVER, SILVER_INGOT, SILVER_NUGGET;
	/** (Smithing) Steel: Tinkers' ingot (in {@link #ALLOY_INGOTS}) and nugget, and the crucible blend a kiln fires into it. */
	public static Item STEEL_INGOT, STEEL_NUGGET, STEEL_BLEND;
	/** (Hunter's Road, patch 8) Silver steel's nugget (its ingot is in {@link #ALLOY_INGOTS}). */
	public static Item SILVER_STEEL_NUGGET;
	/** (0.18.56) Star metal: the ore a fallen star leaves (Jaymo's Kingdoms' falling stars place it), and the ingot it melts to and casts. */
	public static Block STAR_METAL_ORE;
	public static Item STAR_METAL_INGOT;
	/** The iron heart a great falling star leaves in its crater ({@code xenoform.FallingStars}), and the lumps it mines into. */
	public static Block METEORIC_IRON_HEART;
	public static Item METEORIC_IRON;
	/** (0.18.102) Bog iron: its ingot (cast from Kingdoms' raw bog iron, melted) and the armour forged from it (helmet, chestplate, leggings, boots). */
	public static Item BOG_IRON_INGOT;
	public static final Item[] BOG_IRON_ARMOUR = new Item[4];
	/** Where silver ore is placed (veins of up to 9 between the bottom of the world and y 48, most around y -8). */
	public static final ResourceKey<PlacedFeature> SILVER_ORE_FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("ore_silver"));
	/** (0.18.52) Told of every tool taken from a Tinker Station that has iron (or better) in it: the player and the tool. Jaymo's Kingdoms adds one (by reflection) for its first-forged-tool deed. */
	public static final List<java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, ItemStack>> TOOL_BUILT_LISTENERS = new ArrayList<>();
	/** (0.18.52) The materials that make a tool a forged iron one. */
	static final Set<TinkerMaterial> IRONWORK = Set.of(TinkerMaterial.IRON, TinkerMaterial.PIG_IRON, TinkerMaterial.STEEL);

	/** Put on a player for gear they made at a tool station, for Jaymo's Kingdoms' class experience (taken off as it's read). */
	public static final String MADE_TAG = "jaymospowers_made";

	/** (0.18.52) Tells {@link #TOOL_BUILT_LISTENERS} that {@code player} took {@code tool}, if it is made of iron or better. */
	public static void toolBuilt(net.minecraft.world.entity.player.Player player, ItemStack tool) {
		if (!(player instanceof net.minecraft.server.level.ServerPlayer smith) || !ToolStats.tool(tool)) {
			return;
		}
		// gear made at a station: Jaymo's Kingdoms reads the tag (a Tinkerer's class experience) and takes it off
		smith.addTag(MADE_TAG);
		if (ToolStats.materials(tool).stream().noneMatch(IRONWORK::contains)) {
			return;
		}
		for (java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, ItemStack> listener : TOOL_BUILT_LISTENERS) {
			listener.accept(smith, tool);
		}
	}

	private Tinkering() {
	}

	public static void init() {
		WEAPON_CAST = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("weapon_cast"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		WEAPON_PART_METAL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("weapon_part_metal"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		Molten.registerOwn();
		CROSSGUARD = (ToolPartItem) item("crossguard", p -> new ToolPartItem(p, HandleMaterialStats.ID), Function.identity());
		item("crossguard_cast", p -> new PartCastItem(p, () -> CROSSGUARD), Function.identity());
		item("crossguard_sand_cast", p -> new PartCastItem(p, () -> CROSSGUARD), Function.identity());
		item("crossguard_red_sand_cast", p -> new PartCastItem(p, () -> CROSSGUARD), Function.identity());
		WEAPON_CASTING = item("weapon_cast", Item::new, Function.identity());
		WeaponParts.register();
		CrudeTools.register();
		com.jaymospowers.tinkering.ranged.BoxCrossbow.init();
		PikeBrace.init();
		registerMetals();
		com.jaymospowers.tinkering.smeltery.Melting.register();
		com.jaymospowers.tinkering.recipe.PackRecipes.register();
		com.jaymostinkering.api.TinkerEvents.STATION_TAKEN.register(Tinkering::toolBuilt);
		com.jaymospowers.tinkering.kiln.Kiln.register();
		com.jaymospowers.tinkering.forge.Forge.register();
		com.jaymospowers.tinkering.smithing.Smithing.register();

		ResourceKey<CreativeModeTab> tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, JaymosPowers.id("tinkering"));
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tab, FabricCreativeModeTab.builder()
			.title(Component.translatable("itemGroup.jaymospowers.tinkering"))
			.icon(() -> new ItemStack(com.jaymospowers.tinkering.smithing.Smithing.SMITHING_ANVIL))
			.build());
		CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> {
			for (Block block : List.of(SILVER_ORE, DEEPSLATE_SILVER_ORE, RAW_SILVER_BLOCK, SILVER_BLOCK)) {
				output.accept(block);
			}
			output.accept(RAW_SILVER);
			output.accept(SILVER_NUGGET);
			ALLOY_INGOTS.values().stream().filter(ingot -> BuiltInRegistries.ITEM.getKey(ingot).getNamespace().equals(JaymosPowers.MOD_ID))
				.forEach(output::accept);
			output.accept(SILVER_STEEL_NUGGET);
			output.accept(STEEL_BLEND);
			output.accept(STAR_METAL_ORE);
			output.accept(METEORIC_IRON_HEART);
			output.accept(METEORIC_IRON);
			output.accept(BOG_IRON_INGOT);
			for (Item piece : BOG_IRON_ARMOUR) {
				output.accept(piece);
			}
			StarMetals.creative(output);
			for (WeaponParts.Kind kind : WeaponParts.loaded()) {
				if (!WeaponParts.king(kind) && !WeaponParts.patternOnly(kind)) {
					output.accept(WeaponParts.cast(kind));
				}
			}
			for (WeaponParts.Kind kind : WeaponParts.loaded()) {
				WeaponParts.heads(kind).forEach(output::accept);
			}
			for (TinkerMaterial material : TinkerMaterial.values()) {
				if (material.makes(PartType.CROSSGUARD)) {
					output.accept(PartType.CROSSGUARD.of(material, 1));
				}
			}
		});
		Starlit.init();
		TraitHits.init();
		ShoreTraits.init();
		SelfMending.init();
	}

	/** An ingot of {@code metal}, of those this makes or knows. */
	public static Item ingot(Molten metal) {
		return ALLOY_INGOTS.get(metal);
	}

	private static void registerMetals() {
		registerSilver();
		// Tinkers' own
		ALLOY_INGOTS.put(Molten.ROSE_GOLD, TinkerMaterials.roseGold.getIngot());
		ALLOY_INGOTS.put(Molten.AMETHYST_BRONZE, TinkerMaterials.amethystBronze.getIngot());
		ALLOY_INGOTS.put(Molten.PIG_IRON, TinkerMaterials.pigIron.getIngot());
		ALLOY_INGOTS.put(Molten.SLIMESTEEL, TinkerMaterials.slimesteel.getIngot());
		ALLOY_INGOTS.put(Molten.STEEL, TinkerMaterials.steel.getIngot());
		ALLOY_INGOTS.put(Molten.COBALT, TinkerMaterials.cobalt.getIngot());
		ALLOY_INGOTS.put(Molten.MANYULLYN, TinkerMaterials.manyullyn.getIngot());
		ALLOY_INGOTS.put(Molten.QUEEN_SLIME, TinkerMaterials.queensSlime.getIngot());
		ALLOY_INGOTS.put(Molten.HEPATIZON, TinkerMaterials.hepatizon.getIngot());
		// ours
		for (Molten alloy : List.of(
			// (0.18.55) the six first metals of the far worlds
			Molten.PALE_ALLOY, Molten.RUST_IRON, Molten.ICE_IRON, Molten.CINDER_BRONZE, Molten.VOID_SHARD, Molten.AMBER_BRONZE,
			// the Far Shore's six
			Molten.DUSKIRON, Molten.TIDESTEEL, Molten.TWINSILVER, Molten.STORMGLASS, Molten.MARROWSTEEL, Molten.GEARBRASS,
			// what the Parthenon's works are held together with
			Molten.MENDSTEEL,
			// (GTNH picks) bronze, alloyed from copper and tin (Tin)
			Molten.BRONZE,
			// (Hunter's Road, patch 8) silver steel (steel and silver; its nugget is below)
			Molten.SILVER_STEEL)) {
			com.jaymospowers.power.zfighter.farworld.FarWorld firstOf = com.jaymospowers.power.zfighter.farworld.FarWorld.ofMolten(alloy);
			// (0.18.55) a far world's first metal tells the Prospecting career when it is first knapped
			Item ingot = item(alloy.id + "_ingot", firstOf == null ? Item::new : p -> new com.jaymospowers.power.zfighter.farworld.FirstMetalIngot(p, firstOf),
				Function.identity());
			ALLOY_INGOTS.put(alloy, ingot);
		}
		registerSteel();
		SILVER_STEEL_NUGGET = item("silver_steel_nugget", Item::new, Function.identity());
		registerStarMetal();
		registerBogIron();
		StarMetals.register();
		Tin.register();
		// what of ours melts (the rest of Melting is worked out from recipes; silver, tin, bronze and lead are Tinkers' by their tags)
		ALLOY_INGOTS.forEach((molten, ingot) -> Melting.forms(molten, Molten.INGOT, ingot));
		Melting.forms(Molten.SILVER_STEEL, Molten.NUGGET, SILVER_STEEL_NUGGET);
		// a star's ore gives one ingot, whatever it's melted in, and a lump of a great star's iron heart two
		Melting.forms(Molten.STAR_METAL, Molten.INGOT, STAR_METAL_ORE.asItem());
		Melting.forms(Molten.STAR_METAL, Molten.INGOT * 2, METEORIC_IRON);
	}

	/** (Smithing) Steel's crucible blend (two iron ingots and a coal, fired in a hot kiln into Tinkers' steel). */
	private static void registerSteel() {
		STEEL_INGOT = ALLOY_INGOTS.get(Molten.STEEL);
		STEEL_NUGGET = TinkerMaterials.steel.getNugget();
		STEEL_BLEND = item("steel_blend", Item::new, p -> p.component(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("tooltip.jaymospowers.tinkering.steel_blend").withStyle(ChatFormatting.GRAY)))));
	}

	/**
	 * (0.18.56, SevTech picks: star-metal) Star metal. Its ore lies only in the craters of fallen stars; it melts in the smeltery, one
	 * ore for one ingot's worth, and the ingot casts and forges like any metal. It has no grid recipe and no furnace recipe.
	 */
	private static void registerStarMetal() {
		STAR_METAL_ORE = block("star_metal_ore", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(4.0F, 6.0F).sound(SoundType.AMETHYST).lightLevel(state -> 4).requiresCorrectToolForDrops());
		STAR_METAL_INGOT = item("star_metal_ingot", Item::new, p -> p.rarity(net.minecraft.world.item.Rarity.UNCOMMON));
		ALLOY_INGOTS.put(Molten.STAR_METAL, STAR_METAL_INGOT);
		// (medieval picks, nd-meteor) a great star's iron heart: it mines into lumps, each melting to two ingots of star metal
		METEORIC_IRON_HEART = block("meteoric_iron_heart", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(8.0F, 1200.0F).sound(SoundType.ANCIENT_DEBRIS).lightLevel(state -> 6)
			.requiresCorrectToolForDrops());
		METEORIC_IRON = item("meteoric_iron", Item::new, p -> p.rarity(net.minecraft.world.item.Rarity.RARE).fireResistant());
	}

	/**
	 * (0.18.102, Havens patch 2) Bog iron: Jaymo's Kingdoms' swamp ore, which mines only once an Ogre King has fallen. Its raw lumps
	 * melt in the smeltery (Kingdoms' data file), and the ingot casts and forges like any metal; its armour is hammered out on
	 * the Smithing Anvil ({@code ArmourForging}). No grid or furnace recipe.
	 */
	private static void registerBogIron() {
		BOG_IRON_INGOT = item("bog_iron_ingot", Item::new, Function.identity());
		ALLOY_INGOTS.put(Molten.BOG_IRON, BOG_IRON_INGOT);
		java.util.Map<net.minecraft.world.item.equipment.ArmorType, Integer> defense = new EnumMap<>(net.minecraft.world.item.equipment.ArmorType.class);
		net.minecraft.world.item.equipment.ArmorType[] types = {net.minecraft.world.item.equipment.ArmorType.HELMET,
			net.minecraft.world.item.equipment.ArmorType.CHESTPLATE, net.minecraft.world.item.equipment.ArmorType.LEGGINGS,
			net.minecraft.world.item.equipment.ArmorType.BOOTS};
		int[] points = BOG_IRON_DEFENSE;
		for (int i = 0; i < 4; i++) {
			defense.put(types[i], points[i]);
		}
		defense.put(net.minecraft.world.item.equipment.ArmorType.BODY, points[1]);
		net.minecraft.tags.TagKey<Item> repairs = net.minecraft.tags.TagKey.create(Registries.ITEM, JaymosPowers.id("repairs_bog_iron_armor"));
		ResourceKey<net.minecraft.world.item.equipment.EquipmentAsset> asset = ResourceKey.create(net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID,
			JaymosPowers.id("bog_iron"));
		net.minecraft.world.item.equipment.ArmorMaterial material = new net.minecraft.world.item.equipment.ArmorMaterial(BOG_IRON_DURABILITY, defense, 7,
			net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON, BOG_IRON_TOUGHNESS, BOG_IRON_KNOCKBACK, repairs, asset);
		String[] names = {"helmet", "chestplate", "leggings", "boots"};
		for (int i = 0; i < 4; i++) {
			net.minecraft.world.item.equipment.ArmorType type = types[i];
			BOG_IRON_ARMOUR[i] = item("bog_iron_" + names[i], Item::new, p -> p.humanoidArmor(material, type));
		}
	}

	/** (0.18.102) Bog iron armour: durability multiplier (iron 15), points (helmet, chestplate, leggings, boots), toughness, knockback resistance. */
	static final int BOG_IRON_DURABILITY = 18;
	static final int[] BOG_IRON_DEFENSE = {2, 6, 5, 2};
	static final float BOG_IRON_TOUGHNESS = 0.5F, BOG_IRON_KNOCKBACK = 0.05F;

	/** (0.8.111) Silver ore in the Overworld, smelted like iron or melted (doubled) in the smeltery; a metal for parts. */
	private static void registerSilver() {
		SILVER_ORE = block("silver_ore", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(3.0F, 3.0F).requiresCorrectToolForDrops());
		DEEPSLATE_SILVER_ORE = block("deepslate_silver_ore", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(4.5F, 3.0F).sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops());
		RAW_SILVER_BLOCK = block("raw_silver_block", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOL)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(5.0F, 6.0F).requiresCorrectToolForDrops());
		SILVER_BLOCK = block("silver_block", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
			.instrument(NoteBlockInstrument.IRON_XYLOPHONE).strength(5.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
		RAW_SILVER = item("raw_silver", Item::new, Function.identity());
		SILVER_INGOT = item("silver_ingot", Item::new, Function.identity());
		SILVER_NUGGET = item("silver_nugget", Item::new, Function.identity());
		ALLOY_INGOTS.put(Molten.SILVER, SILVER_INGOT);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES, SILVER_ORE_FEATURE);
	}

	/** One of our own Tinkers' tools: its parts, stats and slots are the data of its definition, which has its id. */
	public static <T extends Item> T tool(String id, BiFunction<Item.Properties, ToolDefinition, T> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key,
			factory.apply(new Item.Properties().setId(key).stacksTo(1), ToolDefinition.create(JaymosPowers.id(id))));
	}

	static Block block(String id, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(id));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	static Item item(String id, Function<Item.Properties, Item> factory, Function<Item.Properties, Item.Properties> props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.apply(new Item.Properties().setId(key))));
	}
}
