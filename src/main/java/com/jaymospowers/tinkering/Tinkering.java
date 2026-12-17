package com.jaymospowers.tinkering;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.smeltery.CastItem;
import com.jaymospowers.tinkering.smeltery.CastingBlock;
import com.jaymospowers.tinkering.smeltery.CastingEntity;
import com.jaymospowers.tinkering.smeltery.DrainBlock;
import com.jaymospowers.tinkering.smeltery.DrainEntity;
import com.jaymospowers.tinkering.smeltery.FaucetBlock;
import com.jaymospowers.tinkering.smeltery.FaucetEntity;
import com.jaymospowers.tinkering.smeltery.Melting;
import com.jaymospowers.tinkering.smeltery.Molten;
import com.jaymospowers.tinkering.smeltery.SmelteryBlock;
import com.jaymospowers.tinkering.smeltery.SmelteryEntity;
import com.jaymospowers.tinkering.smeltery.SmelteryMenu;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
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
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;

/**
 * Jaymo's Tinkering: tools built from parts, after Tinkers' Construct (SlimeKnights, MIT; its textures are reused, see
 * textures/item/tinkering/license_tinkers_construct.txt). Shape parts from patterns and materials at the Part Builder,
 * put them together at the Tool Station; each material brings its own stats and trait. Tools break instead of vanishing
 * and are repaired with their head's material. Assets, recipes and lang come from tools/tinkering_assets.py.
 * <p>
 * Stage 2 of 3: the smeltery melts metal (ores doubled), alloys it, and faucets pour it into casts (package
 * {@code smeltery}); metal parts are cast, not shaped. Modifiers and tool levels come with it. The pack tie-ins come next.
 */
public final class Tinkering {
	/** A tool's materials, in its part order. */
	public static DataComponentType<List<String>> TOOL_MATERIALS;
	/** A part's material. */
	public static DataComponentType<String> PART_MATERIAL;
	/** (0.11.77) The weapon head a Weapon Cast casts ({@link WeaponParts}), by the head's id. */
	public static DataComponentType<String> WEAPON_CAST;
	/** (0.11.77) What a weapon head is made of ({@link WeaponParts.Metal}). */
	public static DataComponentType<String> WEAPON_PART_METAL;
	/** A tool's modifiers (id to level), and the xp it has earned toward its next level. */
	public static DataComponentType<Map<String, Integer>> TOOL_MODIFIERS;
	public static DataComponentType<Integer> TOOL_XP;
	/** What a crude mattock, sword or javelin is lashed with (string, vine or leather; {@link ToolStats#lash}). */
	public static DataComponentType<String> TOOL_LASHING;

	public static Item PATTERN;
	public static Block PART_BUILDER, TOOL_STATION;
	public static BlockEntityType<StationEntity> STATION_ENTITY;
	public static final Map<PartType, Item> PARTS = new EnumMap<>(PartType.class);
	public static final Map<ToolType, Item> TOOLS = new EnumMap<>(ToolType.class);
	public static MenuType<PartBuilderMenu> PART_BUILDER_MENU;
	public static MenuType<ToolStationMenu> TOOL_STATION_MENU;
	/** The smeltery: seared bricks and glass, the controller, drains, faucets and casting. */
	public static Block GROUT, SEARED_BRICKS, SEARED_GLASS, SMELTERY, DRAIN, FAUCET, CASTING_TABLE, CASTING_BASIN;
	public static Item SEARED_BRICK;
	public static BlockEntityType<SmelteryEntity> SMELTERY_ENTITY;
	public static BlockEntityType<DrainEntity> DRAIN_ENTITY;
	public static BlockEntityType<FaucetEntity> FAUCET_ENTITY;
	public static BlockEntityType<CastingEntity> CASTING_ENTITY;
	public static ExtendedMenuType<SmelteryMenu, BlockPos> SMELTERY_MENU;
	public static final Map<CastItem.Shape, Item> CASTS = new EnumMap<>(CastItem.Shape.class);
	/** Ingots of the alloys (and the metals vanilla has no ingot for). */
	public static final Map<Molten, Item> ALLOY_INGOTS = new EnumMap<>(Molten.class);
	/** (0.8.111) Silver: its ores (stone and deepslate), raw ore, ingot (in {@link #ALLOY_INGOTS}), nugget and blocks. */
	public static Block SILVER_ORE, DEEPSLATE_SILVER_ORE, RAW_SILVER_BLOCK, SILVER_BLOCK;
	public static Item RAW_SILVER, SILVER_INGOT, SILVER_NUGGET;
	/** (Smithing) Steel: its ingot (in {@link #ALLOY_INGOTS}), nugget and block, and the crucible blend a kiln fires into it. */
	public static Block STEEL_BLOCK;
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
	/** Cobalt ore, in the Nether's netherrack. */
	public static Block COBALT_ORE;
	public static final ResourceKey<PlacedFeature> COBALT_ORE_FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("ore_cobalt"));
	public static final ResourceKey<PlacedFeature> SILVER_ORE_FEATURE = ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("ore_silver"));
	/** (0.18.52) Told of every tool taken from a Tool Station that has iron (or better) in it: the player and the tool. Jaymo's Kingdoms adds one (by reflection) for its first-forged-tool deed. */
	public static final List<java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, ItemStack>> TOOL_BUILT_LISTENERS = new ArrayList<>();
	/** (0.18.52) The materials that make a tool a forged iron one. */
	static final Set<String> IRONWORK = Set.of("iron", "pig_iron", "steel");

	/** Put on a player for gear they made at a tool station, for Jaymo's Kingdoms' class experience (taken off as it's read). */
	public static final String MADE_TAG = "jaymospowers_made";

	/** (0.18.52) Tells {@link #TOOL_BUILT_LISTENERS} that {@code player} took {@code tool}, if it is made of iron or better. */
	public static void toolBuilt(net.minecraft.world.entity.player.Player player, ItemStack tool) {
		if (!(player instanceof net.minecraft.server.level.ServerPlayer smith) || tool.isEmpty() || TOOL_MATERIALS == null) {
			return;
		}
		// gear made at a station: Jaymo's Kingdoms reads the tag (a Tinkerer's class experience) and takes it off
		smith.addTag(MADE_TAG);
		List<String> made = tool.get(TOOL_MATERIALS);
		if (made == null || made.stream().noneMatch(IRONWORK::contains)) {
			return;
		}
		for (java.util.function.BiConsumer<net.minecraft.server.level.ServerPlayer, ItemStack> listener : TOOL_BUILT_LISTENERS) {
			listener.accept(smith, tool);
		}
	}

	/** Whether tooltips spell out what each trait does (the client makes this "Shift is held"). */
	public static BooleanSupplier traitDetails = () -> true;

	private Tinkering() {
	}

	public static void init() {
		TOOL_MATERIALS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("tool_materials"),
			DataComponentType.<List<String>>builder().persistent(Codec.STRING.listOf())
				.networkSynchronized(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())).build());
		PART_MATERIAL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("part_material"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		WEAPON_CAST = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("weapon_cast"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		WEAPON_PART_METAL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("weapon_part_metal"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		TOOL_MODIFIERS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("tool_modifiers"),
			DataComponentType.<Map<String, Integer>>builder().persistent(Codec.unboundedMap(Codec.STRING, Codec.INT))
				.networkSynchronized(ByteBufCodecs.map(java.util.LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT)).build());
		TOOL_XP = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("tool_xp"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		TOOL_LASHING = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("tool_lashing"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

		PATTERN = item("pattern", Item::new, p -> p.component(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("tooltip.jaymospowers.tinkering.pattern").withStyle(ChatFormatting.GRAY)))));
		for (PartType part : PartType.values()) {
			PARTS.put(part, item(part.id, p -> new ToolPartItem(p, part), Function.identity()));
		}
		WeaponParts.register();
		CrudeTools.register();
		com.jaymospowers.tinkering.ranged.BoxCrossbow.init();
		PikeBrace.init();
		for (ToolType type : ToolType.values()) {
			TOOLS.put(type, item(type.itemId(), p -> switch (type.style) {
				case BOW -> new com.jaymospowers.tinkering.ranged.TinkerBowItem(p, type);
				case CROSSBOW -> type == ToolType.BOX_CROSSBOW ? new com.jaymospowers.tinkering.ranged.BoxCrossbowItem(p, type)
					: new com.jaymospowers.tinkering.ranged.TinkerCrossbowItem(p, type);
				case ARROW -> new com.jaymospowers.tinkering.ranged.TinkerArrowItem(p, type);
				case ROD -> new com.jaymospowers.tinkering.ranged.TinkerRodItem(p, type);
				case ARMOR -> new TinkerArmourItem(p, type);
				default -> new TinkerToolItem(p, type);
			}, p -> {
				// (0.15.x) arrows and thrown blades stack, so they have no durability
				p = type.style.durable() ? p.durability(100) : p.stacksTo(type.style == ToolType.Style.ARROW ? 64 : 16);
				if (type == ToolType.HAND_AXE || type == ToolType.BROAD_AXE || type == ToolType.MINOTAUR_AXE) {
					p = p.delayedComponent(DataComponents.BLOCK_TRANSFORMER, context -> context.getOrThrow(BlockTransformers.AXE));
				} else if (type == ToolType.EXCAVATOR || type == ToolType.PICKADZE) {
					p = p.delayedComponent(DataComponents.BLOCK_TRANSFORMER, context -> context.getOrThrow(BlockTransformers.SHOVEL));
				} else if (type == ToolType.MATTOCK || type == ToolType.KAMA || type == ToolType.SCYTHE) {
					p = p.delayedComponent(DataComponents.BLOCK_TRANSFORMER, context -> context.getOrThrow(BlockTransformers.HOE));
				} else if (type.style == ToolType.Style.ARMOR) {
					// worn in its slot (each one's look is set by its materials, ToolStats.apply)
					p = p.component(DataComponents.EQUIPPABLE, net.minecraft.world.item.equipment.Equippable.builder(ToolStats.armourSlot(type))
						.setEquipSound(net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON).build());
				}
				return p;
			}));
		}
		PART_BUILDER = station("part_builder", StationBlock.Kind.PART_BUILDER);
		TOOL_STATION = station("tool_station", StationBlock.Kind.TOOL_STATION);
		// the Tool Forge, Crafting Station and the chests (before the station entity, which takes the forge and crafting station too)
		com.jaymospowers.tinkering.table.Tables.register();
		STATION_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("tinker_station"),
			new BlockEntityType<>(StationEntity::new, Set.of(PART_BUILDER, TOOL_STATION, com.jaymospowers.tinkering.table.Tables.TOOL_FORGE,
				com.jaymospowers.tinkering.table.Tables.CRAFTING_STATION)));
		PART_BUILDER_MENU = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("part_builder"),
			new MenuType<>(PartBuilderMenu::new, FeatureFlags.VANILLA_SET));
		TOOL_STATION_MENU = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("tool_station"),
			new MenuType<>(ToolStationMenu::new, FeatureFlags.VANILLA_SET));

		registerSmeltery();
		registerDaggerMetals();
		com.jaymospowers.tinkering.smeltery.MeltingRecipes.register();
		com.jaymospowers.tinkering.kiln.Kiln.register();
		com.jaymospowers.tinkering.forge.Forge.register();
		com.jaymospowers.tinkering.smithing.Smithing.register();

		ResourceKey<CreativeModeTab> tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, JaymosPowers.id("tinkering"));
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tab, FabricCreativeModeTab.builder()
			.title(Component.translatable("itemGroup.jaymospowers.tinkering"))
			.icon(() -> ToolStats.build(ToolType.PICKAXE, List.of(TinkerMaterial.IRON, TinkerMaterial.WOOD, TinkerMaterial.STRING)))
			.build());
		CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> {
			output.accept(PART_BUILDER);
			output.accept(TOOL_STATION);
			output.accept(com.jaymospowers.tinkering.table.Tables.TOOL_FORGE);
			output.accept(com.jaymospowers.tinkering.table.Tables.CRAFTING_STATION);
			output.accept(com.jaymospowers.tinkering.table.Tables.PATTERN_CHEST);
			output.accept(com.jaymospowers.tinkering.table.Tables.PART_CHEST);
			output.accept(PATTERN);
			for (Block block : List.of(GROUT, SEARED_BRICKS, SEARED_GLASS, SMELTERY, DRAIN, FAUCET, CASTING_TABLE, CASTING_BASIN)) {
				output.accept(block);
			}
			for (Block block : com.jaymospowers.tinkering.smeltery.SmelteryExtras.blocks()) {
				output.accept(block);
			}
			output.accept(SEARED_BRICK);
			output.accept(com.jaymospowers.tinkering.smeltery.SmelteryExtras.SCORCHED_BRICK);
			for (Block block : List.of(SILVER_ORE, DEEPSLATE_SILVER_ORE, RAW_SILVER_BLOCK, SILVER_BLOCK)) {
				output.accept(block);
			}
			output.accept(COBALT_ORE);
			output.accept(RAW_SILVER);
			output.accept(SILVER_NUGGET);
			ALLOY_INGOTS.values().forEach(output::accept);
			output.accept(STEEL_NUGGET);
			output.accept(SILVER_STEEL_NUGGET);
			output.accept(STEEL_BLOCK);
			output.accept(STEEL_BLEND);
			output.accept(STAR_METAL_ORE);
			output.accept(METEORIC_IRON_HEART);
			output.accept(METEORIC_IRON);
			output.accept(BOG_IRON_INGOT);
			for (Item piece : BOG_IRON_ARMOUR) {
				output.accept(piece);
			}
			StarMetals.creative(output);
			CASTS.forEach((shape, cast) -> {
				if (shape != CastItem.Shape.WEAPON) {
					output.accept(cast);
				}
			});
			for (WeaponParts.Kind kind : WeaponParts.loaded()) {
				if (!WeaponParts.king(kind) && !WeaponParts.patternOnly(kind)) {
					output.accept(WeaponParts.cast(kind));
				}
			}
			for (WeaponParts.Kind kind : WeaponParts.loaded()) {
				WeaponParts.heads(kind).forEach(output::accept);
			}
			for (ToolType type : ToolType.values()) {
				if (type.style == ToolType.Style.ARMOR) {
					// each metal's plate piece (iron maille), then its travelers' one (leather)
					for (TinkerMaterial maille : List.of(TinkerMaterial.IRON, TinkerMaterial.LEATHER)) {
						for (TinkerMaterial plating : TinkerMaterial.values()) {
							if (plating.plating() != null) {
								output.accept(ToolStats.build(type, List.of(plating, maille)));
							}
						}
					}
					continue;
				}
				PartType.Kind first = type.parts.getFirst().part().kind;
				for (TinkerMaterial head : TinkerMaterial.values()) {
					if (!head.makes(first) || head.id.contains("_") && !head.id.startsWith("rock_stone")) {
						continue;
					}
					List<TinkerMaterial> materials = new ArrayList<>();
					for (ToolType.Slot slot : type.parts) {
						PartType.Kind kind = slot.part().kind;
						materials.add(kind == first ? head : ToolStats.defaultFor(kind));
					}
					// (0.15.132) one each: the creative tab only takes stacks of 1 (4 arrows crashed the game on opening
					// the creative inventory)
					output.accept(ToolStats.build(type, materials));
				}
			}
			for (PartType part : PartType.values()) {
				for (TinkerMaterial material : TinkerMaterial.values()) {
					if (material.makes(part.kind)) {
						output.accept(ToolPartItem.of(part, material, 1));
					}
				}
			}
		});
		TraitEffects.init();
		Starlit.init();
	}

	private static void registerSmeltery() {
		// a fresh one for each block (properties are changed in place)
		Supplier<BlockBehaviour.Properties> seared = () -> BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GRAY)
			.strength(3.0F, 9.0F).sound(SoundType.METAL).requiresCorrectToolForDrops();
		GROUT = block("grout", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.CLAY).strength(0.6F).sound(SoundType.GRAVEL));
		SEARED_BRICKS = block("seared_bricks", com.jaymospowers.tinkering.smeltery.SearedBricksBlock::new, seared.get());
		SEARED_GLASS = block("seared_glass", TransparentBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GRAY)
			.strength(3.0F, 9.0F).sound(SoundType.GLASS).noOcclusion().requiresCorrectToolForDrops()
			.isValidSpawn(Blocks::never).isRedstoneConductor(Blocks::never).isSuffocating(Blocks::never));
		SMELTERY = block("smeltery_controller", SmelteryBlock::new, seared.get().lightLevel(state -> state.getValue(SmelteryBlock.LIT) ? 13 : 0));
		DRAIN = block("seared_drain", DrainBlock::new, seared.get());
		FAUCET = block("seared_faucet", FaucetBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GRAY).strength(1.5F)
			.sound(SoundType.METAL).noOcclusion());
		CASTING_TABLE = block("casting_table", p -> new CastingBlock(p, false), seared.get().noOcclusion());
		CASTING_BASIN = block("casting_basin", p -> new CastingBlock(p, true), seared.get().noOcclusion());
		registerSilver();
		SEARED_BRICK = item("seared_brick", Item::new, Function.identity());
		TinkerMaterial.own(TinkerMaterial.SEARED_STONE, 1, SEARED_BRICK);
		TinkerMaterial.own(TinkerMaterial.SEARED_STONE, 4, SEARED_BRICKS.asItem());
		for (Molten alloy : List.of(Molten.ROSE_GOLD, Molten.AMETHYST_BRONZE, Molten.PIG_IRON, Molten.SLIMESTEEL, Molten.STEEL,
			// (0.18.55) the six first metals of the far worlds
			Molten.PALE_ALLOY, Molten.RUST_IRON, Molten.ICE_IRON, Molten.CINDER_BRONZE, Molten.VOID_SHARD, Molten.AMBER_BRONZE,
			// (GTNH picks) bronze, alloyed from copper and tin (Tin)
			Molten.BRONZE,
			// (Hunter's Road, patch 8) silver steel (steel and silver; its nugget is below)
			Molten.SILVER_STEEL)) {
			com.jaymospowers.power.zfighter.farworld.FarWorld firstOf = com.jaymospowers.power.zfighter.farworld.FarWorld.ofMolten(alloy);
			// (0.18.55) a far world's first metal tells the Prospecting career when it is first knapped
			Item ingot = item(alloy.id + "_ingot", firstOf == null ? Item::new : p -> new com.jaymospowers.power.zfighter.farworld.FirstMetalIngot(p, firstOf),
				Function.identity());
			ALLOY_INGOTS.put(alloy, ingot);
			TinkerMaterial.own(alloy.material, 1, ingot);
		}
		registerSteel();
		SILVER_STEEL_NUGGET = item("silver_steel_nugget", Item::new, Function.identity());
		Melting.alloyNugget(Molten.SILVER_STEEL, SILVER_STEEL_NUGGET);
		registerStarMetal();
		registerBogIron();
		StarMetals.register();
		Tin.register();
		for (CastItem.Shape shape : CastItem.Shape.values()) {
			CASTS.put(shape, item(shape.id + "_cast", p -> new CastItem(p, shape), Function.identity()));
		}
		com.jaymospowers.tinkering.smeltery.SmelteryExtras.register();
		SMELTERY_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("smeltery"),
			new BlockEntityType<>(SmelteryEntity::new, Set.of(SMELTERY, com.jaymospowers.tinkering.smeltery.SmelteryExtras.FOUNDRY)));
		DRAIN_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("seared_drain"),
			new BlockEntityType<>(DrainEntity::new, Set.of(DRAIN, com.jaymospowers.tinkering.smeltery.SmelteryExtras.SCORCHED_DRAIN)));
		FAUCET_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("seared_faucet"),
			new BlockEntityType<>(FaucetEntity::new, Set.of(FAUCET)));
		CASTING_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("casting"),
			new BlockEntityType<>(CastingEntity::new, Set.of(CASTING_TABLE, CASTING_BASIN)));
		SMELTERY_MENU = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("smeltery"),
			new ExtendedMenuType<>(SmelteryMenu::new, BlockPos.STREAM_CODEC));
	}

	/** (Smithing) Steel's nugget, block and crucible blend (two iron ingots and a coal, fired in a hot kiln). */
	private static void registerSteel() {
		STEEL_INGOT = ALLOY_INGOTS.get(Molten.STEEL);
		STEEL_BLOCK = block("steel_block", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
			.instrument(NoteBlockInstrument.IRON_XYLOPHONE).strength(6.0F, 7.0F).sound(SoundType.METAL).requiresCorrectToolForDrops());
		STEEL_NUGGET = item("steel_nugget", Item::new, Function.identity());
		STEEL_BLEND = item("steel_blend", Item::new, p -> p.component(DataComponents.LORE, new ItemLore(List.of(
			Component.translatable("tooltip.jaymospowers.tinkering.steel_blend").withStyle(ChatFormatting.GRAY)))));
		TinkerMaterial.own(TinkerMaterial.STEEL, 9, STEEL_BLOCK.asItem());
		Melting.alloyForms(Molten.STEEL, STEEL_NUGGET, STEEL_BLOCK.asItem());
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
		TinkerMaterial.own(TinkerMaterial.STAR_METAL, 1, STAR_METAL_INGOT);
		Melting.starMetal(STAR_METAL_ORE.asItem());
		// (medieval picks, nd-meteor) a great star's iron heart: it mines into lumps, each melting to two ingots of star metal
		METEORIC_IRON_HEART = block("meteoric_iron_heart", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(8.0F, 1200.0F).sound(SoundType.ANCIENT_DEBRIS).lightLevel(state -> 6)
			.requiresCorrectToolForDrops());
		METEORIC_IRON = item("meteoric_iron", Item::new, p -> p.rarity(net.minecraft.world.item.Rarity.RARE).fireResistant());
		Melting.meteoricIron(METEORIC_IRON);
	}

	/**
	 * (0.18.102, Havens patch 2) Bog iron: Jaymo's Kingdoms' swamp ore, which mines only once an Ogre King has fallen. Its raw lumps
	 * melt in the smeltery (Kingdoms' data file), and the ingot casts and forges like any metal; its armour is hammered out on
	 * the Smithing Anvil ({@code ArmourForging}). No grid or furnace recipe.
	 */
	private static void registerBogIron() {
		BOG_IRON_INGOT = item("bog_iron_ingot", Item::new, Function.identity());
		ALLOY_INGOTS.put(Molten.BOG_IRON, BOG_IRON_INGOT);
		TinkerMaterial.own(TinkerMaterial.BOG_IRON, 1, BOG_IRON_INGOT);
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
		TinkerMaterial.own(TinkerMaterial.SILVER, 1, SILVER_INGOT);
		TinkerMaterial.own(TinkerMaterial.SILVER, 9, SILVER_BLOCK.asItem());
		Melting.silver(SILVER_INGOT, SILVER_NUGGET, SILVER_BLOCK.asItem(), RAW_SILVER, RAW_SILVER_BLOCK.asItem(),
			SILVER_ORE.asItem(), DEEPSLATE_SILVER_ORE.asItem());
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES, SILVER_ORE_FEATURE);
	}

	/**
	 * Cobalt, manyullyn, queen's slime and hepatizon: the dagger metals (each marks what a dagger of it hits). Their ingots are their material, so the Part
	 * Builder and the Tool Station recognise them. Cobalt is an ore in the Nether's netherrack (iron pickaxe; smelted, or
	 * melted doubled); the other three are smeltery alloys of it ({@link Melting#ALLOYS}), cast into ingots.
	 */
	private static void registerDaggerMetals() {
		Item cobaltIngot = item("cobalt_ingot", Item::new, Function.identity());
		Item manyullynIngot = item("manyullyn_ingot", Item::new, Function.identity());
		Item queenSlimeIngot = item("queen_slime_ingot", Item::new, Function.identity());
		Item hepatizonIngot = item("hepatizon_ingot", Item::new, Function.identity());
		TinkerMaterial.own(TinkerMaterial.COBALT, 1, cobaltIngot);
		TinkerMaterial.own(TinkerMaterial.MANYULLYN, 1, manyullynIngot);
		TinkerMaterial.own(TinkerMaterial.QUEEN_SLIME, 1, queenSlimeIngot);
		TinkerMaterial.own(TinkerMaterial.HEPATIZON, 1, hepatizonIngot);
		ALLOY_INGOTS.put(Molten.COBALT, cobaltIngot);
		ALLOY_INGOTS.put(Molten.MANYULLYN, manyullynIngot);
		ALLOY_INGOTS.put(Molten.QUEEN_SLIME, queenSlimeIngot);
		ALLOY_INGOTS.put(Molten.HEPATIZON, hepatizonIngot);
		COBALT_ORE = block("cobalt_ore", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.NETHER)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(3.0F, 3.0F).sound(SoundType.NETHER_GOLD_ORE).requiresCorrectToolForDrops());
		Melting.cobalt(COBALT_ORE.asItem());
		BiomeModifications.addFeature(BiomeSelectors.foundInTheNether(), GenerationStep.Decoration.UNDERGROUND_ORES, COBALT_ORE_FEATURE);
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

	private static Block station(String id, StationBlock.Kind kind) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(id));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, new StationBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(1.5F).sound(SoundType.WOOD).noOcclusion().setId(key), kind));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}
}
