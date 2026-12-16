package com.jaymoskingdoms.starlight;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import java.util.function.BiFunction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.util.ColorRGBA;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.Holder;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.WaterloggedTransparentBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.block.SandBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TintedParticleLeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.MangroveRootsBlock;
import net.minecraft.world.level.block.MudBlock;
import net.minecraft.world.level.block.MushroomBlock;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PlaceOnWaterBlockItem;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;

/**
 * Eternal Starlight by LeoMinecraftModding (MIT; see {@code licenses/eternal-starlight/LICENSE}), rewritten on 26.3: a
 * dimension of endless starry night, reached through a diamond of chiseled voidstone lit with the Orb of Prophecy. Its
 * places, blocks, creatures and bosses live here in Kingdoms; its weapons, armour, effects and enchantments go to Powers.
 * The files that aren't code (models, textures, loot, tags, recipes, names, and the dimension's own worldgen) come from
 * {@code tools/gen_starlight.py}. So far:
 * <ul>
 * <li>The dimension ({@code dimension/starlight}): grimstone ground over voidstone, nightfall grass, and the Starlight Forest
 * of lunar trees, under a night that never ends.</li>
 * <li>Its biomes so far: the Starlight Forest, the Dense Forest of coloured lunar trees, the Umbral Plains, the Starlit Sea,
 * the grim and warm shores, the Starlight Taiga of northland pines and the Scarlet Forest, laid out on upstream's climate
 * map, each at its own height.</li>
 * <li>Its woods: lunar, northland, scarlet and torreya, each with the full set of wooden blocks; and the Torreya Forest of
 * tall torreya trees over glowing amaramber grass and gloomcandle roots.</li>
 * <li>Its ground plants: grasses, bushes and flowers, many of them glowing, and the moonlight bush that bears lunar berries.</li>
 * <li>Its stone families (grimstone, voidstone, nebulaite, eternal and haze ice) and ores (starcore, deepsilver, malarite,
 * saltpeter, redstone, glacite), and the permafrost: the Permafrost Forest, the Permafrost Peaks and the Icy Sea, on eternal
 * ice, with ice spikes, glacite shafts and ashen snow in their caves ({@link StarlightFeatures}).</li>
 * <li>The Crystallized Desert of twilight sand, with its dead lunar trees, red and blue starlight crystal spires, desert
 * flowers and lunaris cacti, and its crystal caves; and the Glimmer Scrubland's groves of coloured lunar trees and its
 * mossy monoliths.</li>
 * <li>The way in: the Starlight Portal ({@link StarlightPortalBlock}) and the Orb of Prophecy that lights it
 * ({@link OrbOfProphecyItem}).</li>
 * </ul>
 */
public final class Starlight {
	/** Burn and spread odds, as vanilla wood, planks and leaves. */
	static final int LOG_BURN = 5, LOG_SPREAD = 5, PLANK_BURN = 5, PLANK_SPREAD = 20, LEAF_BURN = 30, LEAF_SPREAD = 60;
	/** How often a lunar leaf drops a falling-leaf particle (vanilla oak's odds). */
	static final float LEAF_PARTICLES = 0.01F;

	/** The dimension. */
	public static final ResourceKey<Level> STARLIGHT = ResourceKey.create(Registries.DIMENSION, JaymosKingdoms.id("starlight"));
	/** Where the Orb of Prophecy may light a portal from: the overworld, as upstream's default. */
	public static final ResourceKey<Level> RETURN = Level.OVERWORLD;
	/** What a Starlight Portal's diamond frame is made of. */
	public static final TagKey<Block> PORTAL_FRAME = TagKey.create(Registries.BLOCK, JaymosKingdoms.id("starlight/portal_frame_blocks"));
	/** Grimstone and voidstone, the ground some hardy plants take. */
	public static final TagKey<Block> BASE_STONE = TagKey.create(Registries.BLOCK, JaymosKingdoms.id("starlight/base_stone"));
	/** What lights stellagmite (written by the gen script). */
	public static final TagKey<Item> STELLAGMITE_IGNITERS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("starlight/stellagmite_igniters"));
	/** The lunar tree a sapling grows (written by the gen script). */
	public static final ResourceKey<Feature> LUNAR_TREE = tree("lunar"), NORTHLAND_TREE = tree("northland"), SCARLET_TREE = tree("scarlet"),
		TORREYA_TREE = tree("torreya"), BANYIN_TREE = tree("banyin"), BANYIN_HUGE_TREE = tree("banyin_huge"),
		HUGE_GLOWING_MUSHROOM = tree("huge_glowing_mushroom"), HUGE_SHINING_MUSHROOM = tree("huge_shining_mushroom");
	/** Ticks a wooden button stays pressed, and how hard doors and trapdoors are, as vanilla's oak. */
	static final int BUTTON_TICKS = 30;
	static final float DOOR_HARDNESS = 3.0F;

	public static Block GRIMSTONE, COBBLED_GRIMSTONE, VOIDSTONE, COBBLED_VOIDSTONE, CHISELED_VOIDSTONE;
	public static Block NIGHTFALL_DIRT, NIGHTFALL_GRASS_BLOCK;
	public static Block LUNAR_LOG, LUNAR_WOOD, STRIPPED_LUNAR_LOG, STRIPPED_LUNAR_WOOD, LUNAR_PLANKS, LUNAR_LEAVES, LUNAR_SAPLING;
	public static Block CYAN_LUNAR_LEAVES, PURPLE_LUNAR_LEAVES;
	public static Block NORTHLAND_LOG, NORTHLAND_PLANKS, NORTHLAND_LEAVES, NORTHLAND_SAPLING;
	public static Block SCARLET_LOG, SCARLET_PLANKS, SCARLET_LEAVES, SCARLET_SAPLING;
	public static Block TORREYA_LOG, TORREYA_PLANKS, TORREYA_LEAVES, TORREYA_SAPLING;
	public static Block BANYIN_LOG, BANYIN_PLANKS, BANYIN_LEAVES, BANYIN_SAPLING, NIGHTFALL_MUD, PACKED_NIGHTFALL_MUD, FANTASY_GRASS_BLOCK;
	public static Block MOONLIGHT_LILY_PAD, STARLIT_LILY_PAD, MOONLIGHT_DUCKWEED, GLOWING_MUSHROOM, SHINING_MUSHROOM, PUNGENCY_FRUIT_VINES;
	public static Block CAVE_MOSS, CAVE_MOSS_PLANT, BERRIES_VINES, BERRIES_VINES_PLANT, TORREYA_VINES, TORREYA_VINES_PLANT, HANGING_FANTAGRASS,
		HANGING_FANTAGRASS_PLANT;
	public static Block BOULDERSHROOM_BLOCK, BOULDERSHROOM_STEM, BOULDERSHROOM_ROOTS, BOULDERSHROOM_ROOTS_PLANT;
	/** Springstone's hardness, and the bouldershroom stew's food (upstream's stew also makes one sticky, an effect of Powers'). */
	static final float SPRINGSTONE_HARDNESS = 3.0F, BOULDERSHROOM_STEW_SATURATION = 0.6F;
	static final int BOULDERSHROOM_STEW_NUTRITION = 6;
	/** Molten stellagmite's glow, as upstream. */
	static final int MOLTEN_LIGHT = 12;
	/** The cave moss's glow, and how fast the hanging plants grow (upstream's: the moss and fantagrass slowly, the torreya vines faster). */
	static final int CAVE_MOSS_LIGHT = 7;
	static final double SLOW_GROWTH = 0.02, TORREYA_VINE_GROWTH = 0.1;
	/** The swamp's crop: pungency fruit, its seeds and the stew made of it. */
	public static Item PUNGENCY_FRUIT, PUNGENCY_FRUIT_SEEDS, PUNGENCY_STEW;
	public static Block TWILIGHT_SAND, TWILIGHT_SANDSTONE, CUT_TWILIGHT_SANDSTONE, CHISELED_TWILIGHT_SANDSTONE;
	public static Block DUSTED_GRAVEL, MOSSY_DUSTED_GRAVEL, GLOWING_MOSSY_DUSTED_GRAVEL, DUSTED_BRICKS;
	public static Block GLOWING_GRIMSTONE, GLOWING_VOIDSTONE, NEBULAITE, ETERNAL_ICE, THIN_ETERNAL_ICE, HAZE_ICE, ASHEN_SNOW, GLACITE;
	public static Block STARCORE_BLOCK, BLAZING_STARCORE_BLOCK, STARCORE_LIGHT;
	public static Block CRYSTALLIZED_SAND, DIMSLAG, DEAD_LUNAR_LOG, RED_CRYSTALLIZED_LUNAR_LOG, BLUE_CRYSTALLIZED_LUNAR_LOG;
	public static Block RED_STARLIGHT_CRYSTAL_BLOCK, BLUE_STARLIGHT_CRYSTAL_BLOCK, RED_STARLIGHT_CRYSTAL_CLUSTER, BLUE_STARLIGHT_CRYSTAL_CLUSTER;
	public static Block BLOOMING_RED_STARLIGHT_CRYSTAL_CLUSTER, BLOOMING_BLUE_STARLIGHT_CRYSTAL_CLUSTER, RED_CRYSTAL_MOSS_CARPET, BLUE_CRYSTAL_MOSS_CARPET;
	public static Block RED_CRYSTALFLEUR, BLUE_CRYSTALFLEUR, RED_CRYSTALFLEUR_VINE, BLUE_CRYSTALFLEUR_VINE, LUNARIS_CACTUS, CARVED_LUNARIS_CACTUS_FRUIT;
	public static Block STARLIGHT_PORTAL;
	public static Block MOONLIGHT_BUSH;
	public static Item ORB_OF_PROPHECY, BLUE_STARLIGHT_CRYSTAL_SHARD, DUSTED_SHARD, LUNAR_BERRIES;
	/** The ores' yields: materials only (the tools and armour made of them belong to Powers). */
	/** The desert's: the red crystal's shard, and the lunaris cactus's fruit and the gel cooked from it. */
	public static Item RED_STARLIGHT_CRYSTAL_SHARD, LUNARIS_CACTUS_FRUIT, LUNARIS_CACTUS_GEL;
	public static Item STARCORE, RAW_DEEPSILVER, DEEPSILVER_INGOT, DEEPSILVER_NUGGET, MALARITE, SALTPETER_POWDER, GLACITE_SHARD;
	/** The falling dust's colour of twilight sand and dusted gravel (upstream's). */
	static final int TWILIGHT_SAND_DUST = 0x907E9B, DUSTED_GRAVEL_DUST = 0x53415E;
	/** Glowing mossy dusted gravel's light. */
	static final int GLOWING_MOSS_LIGHT = 15;
	/** Light of the glowing plants and of glintgrass, as upstream. */
	static final int GLOW = 15, GLINTGRASS_LIGHT = 10;
	/** Seconds of effect in suspicious stew made with a Starlight flower, and the lunar berry's food, as upstream. */
	static final float STEW_SECONDS = 10.0F;
	static final int BERRY_NUTRITION = 3;
	static final float BERRY_SATURATION = 0.8F;
	/** Light of glowing grimstone and voidstone, of starcore and its ores, and of the ice lanterns, as upstream. */
	static final int GLOWING_STONE_LIGHT = 10, STARCORE_LIGHT_LEVEL = 10, BLAZING_LIGHT = 12, FULL_LIGHT = 15;
	static final int STARCORE_ORE_LIGHT = 8, DEEP_STARCORE_ORE_LIGHT = 4, ICE_STARCORE_ORE_LIGHT = 3, HAZE_STARCORE_ORE_LIGHT = 2;
	/** Nebulaite's hardness and blast resistance, and the deepsilver blocks', as upstream. */
	static final float NEBULAITE_HARDNESS = 4.0F, NEBULAITE_BLAST = 7.0F, DEEPSILVER_HARDNESS = 5.0F, DEEPSILVER_BLAST = 3.5F;
	static final float MALARITE_HARDNESS = 2.0F;
	/** Outline height of the taller bushes and grasses, in pixels, as upstream. */
	static final int BUSH_HEIGHT = 13;
	/** The desert's: dimslag's falling dust, how hard the dead lunar logs are, the crystals' light and how hard they are, the
	 * crystal clusters' size (height and inset, in pixels), the glimmerfly bush's light and the cactus fruit and gel as food,
	 * all as upstream. */
	/** The torreya undergrowth's outline height (amaramber grass) and light (gloomcandle root), as upstream. */
	static final int AMARAMBER_HEIGHT = 12, GLOOMCANDLE_LIGHT = 10;
	static final int DIMSLAG_DUST = 0x514C5D, DESERT_BUSH_HEIGHT = 10, CRYSTAL_GRASS_HEIGHT = 8;
	static final float DEAD_LOG_HARDNESS = 4.0F, CRYSTAL_HARDNESS = 1.5F, CLUSTER_HEIGHT = 5.0F, CLUSTER_INSET = 3.0F, MOSS_HARDNESS = 0.1F;
	static final int CRYSTAL_LIGHT = 10, LANTERN_LIGHT = 15, GLIMMERFLY_LIGHT = 10;
	static final int FRUIT_NUTRITION = 4, GEL_NUTRITION = 3, FRUIT_GLOW_TICKS = 600, FRUIT_POISON_TICKS = 200;
	static final float FRUIT_SATURATION = 0.1F, FRUIT_EFFECT_CHANCE = 0.8F;
	/** How long a desert flower's suspicious stew lasts, in seconds (the crystalfleurs' and the amethysias'), as upstream. */
	static final float CRYSTALFLEUR_STEW = 10.0F, AMETHYSIA_STEW = 4.0F;
	/** The swamp's: the deepsilver and malarite ores' hardness in mud and in packed mud, the glowing plants' light, and the
	 * pungency fruit and stew as food (each may make the eater queasy), all as upstream. */
	static final float MUD_ORE_HARDNESS = 3.0F, PACKED_MUD_ORE_HARDNESS = 4.0F;
	static final int PUNGENCY_NUTRITION = 4, PUNGENCY_STEW_NUTRITION = 6, PUNGENCY_NAUSEA_TICKS = 120;
	static final float PUNGENCY_SATURATION = 0.6F, PUNGENCY_NAUSEA_CHANCE = 0.8F;

	private static final List<Item> BUILDING = new ArrayList<>(), NATURE = new ArrayList<>();
	/** What an axe strips each log and wood to. */
	private static final Map<Block, Block> STRIPPED = new HashMap<>();
	private static final List<Block> LOGS = new ArrayList<>(), PLANKS = new ArrayList<>(), LEAVES = new ArrayList<>();

	private Starlight() {
	}

	public static void register() {
		StarlightFeatures.register();
		GRIMSTONE = block("grimstone", Block::new, stone(MapColor.COLOR_GRAY, 1.5F, 6.0F), NATURE);
		COBBLED_GRIMSTONE = block("cobbled_grimstone", Block::new, stone(MapColor.COLOR_GRAY, 2.0F, 6.0F), BUILDING);
		VOIDSTONE = block("voidstone", Block::new, stone(MapColor.COLOR_BLACK, 3.0F, 6.0F).sound(SoundType.DEEPSLATE), NATURE);
		COBBLED_VOIDSTONE = block("cobbled_voidstone", Block::new, stone(MapColor.COLOR_BLACK, 3.5F, 6.0F).sound(SoundType.DEEPSLATE), BUILDING);
		CHISELED_VOIDSTONE = block("chiseled_voidstone", Block::new, stone(MapColor.COLOR_BLACK, 3.5F, 6.0F).sound(SoundType.DEEPSLATE), BUILDING);

		NIGHTFALL_DIRT = block("nightfall_dirt", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(0.5F)
			.sound(SoundType.GRAVEL), NATURE);
		NIGHTFALL_GRASS_BLOCK = block("nightfall_grass_block", NightfallGrassBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_PURPLE).strength(0.6F).sound(SoundType.GRASS).randomTicks(), NATURE);

		LUNAR_LOG = woodSet("lunar", MapColor.COLOR_PURPLE, MapColor.COLOR_PURPLE);
		LUNAR_WOOD = BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("lunar_wood"));
		STRIPPED_LUNAR_LOG = STRIPPED.get(LUNAR_LOG);
		STRIPPED_LUNAR_WOOD = STRIPPED.get(LUNAR_WOOD);
		LUNAR_PLANKS = planks("lunar", MapColor.COLOR_PURPLE);
		LUNAR_LEAVES = leaves("lunar_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_PURPLE);
		CYAN_LUNAR_LEAVES = leaves("cyan_lunar_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_CYAN);
		PURPLE_LUNAR_LEAVES = leaves("purple_lunar_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_PURPLE);
		LUNAR_SAPLING = sapling("lunar_sapling", LUNAR_TREE, null, MapColor.PLANT);

		// the taiga's northland pines (a big one grows from four saplings in a square, as upstream) and the scarlet forest's trees
		NORTHLAND_LOG = woodSet("northland", MapColor.COLOR_BROWN, MapColor.COLOR_BROWN);
		NORTHLAND_PLANKS = planks("northland", MapColor.COLOR_BROWN);
		NORTHLAND_LEAVES = leaves("northland_leaves", p -> new SnowyLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_LIGHT_BLUE);
		NORTHLAND_SAPLING = sapling("northland_sapling", null, NORTHLAND_TREE, MapColor.COLOR_LIGHT_BLUE);
		SCARLET_LOG = woodSet("scarlet", MapColor.COLOR_RED, MapColor.COLOR_RED);
		SCARLET_PLANKS = planks("scarlet", MapColor.COLOR_RED);
		SCARLET_LEAVES = leaves("scarlet_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_RED);
		SCARLET_SAPLING = sapling("scarlet_sapling", SCARLET_TREE, null, MapColor.COLOR_RED);
		// the Torreya Forest's tall dark trees with red crowns, and its glowing undergrowth
		TORREYA_LOG = woodSet("torreya", MapColor.COLOR_BLACK, MapColor.COLOR_BLACK);
		TORREYA_PLANKS = planks("torreya", MapColor.COLOR_BLACK);
		TORREYA_LEAVES = leaves("torreya_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_RED);
		TORREYA_SAPLING = sapling("torreya_sapling", TORREYA_TREE, null, MapColor.COLOR_RED);
		stoneSet("torreya_tiles", "torreya_tile", copy(Blocks.STONE_BRICKS, MapColor.COLOR_BLACK));
		block("amaramber_grass", p -> new SturdyPlantBlock(AMARAMBER_HEIGHT, p), BlockBehaviour.Properties.ofFullCopy(Blocks.FERN)
			.mapColor(MapColor.COLOR_ORANGE).lightLevel(state -> FULL_LIGHT), NATURE);
		block("amaramber_grass_bush", p -> new SturdyPlantBlock(AMARAMBER_HEIGHT, p), BlockBehaviour.Properties.ofFullCopy(Blocks.FERN)
			.mapColor(MapColor.COLOR_ORANGE).lightLevel(state -> FULL_LIGHT), NATURE);
		block("gloomcandle_root", p -> new StarlightPlantBlock(BUSH_HEIGHT, false, p), BlockBehaviour.Properties.ofFullCopy(Blocks.NETHER_SPROUTS)
			.mapColor(MapColor.COLOR_LIGHT_GREEN).lightLevel(state -> GLOOMCANDLE_LIGHT), NATURE);

		// the shores' sand and its sandstone, the seas' gravel and its bricks
		TWILIGHT_SAND = block("twilight_sand", p -> new SandBlock(new ColorRGBA(TWILIGHT_SAND_DUST), p), copy(Blocks.SAND, MapColor.COLOR_PURPLE), NATURE);
		TWILIGHT_SANDSTONE = stoneSet("twilight_sandstone", "twilight_sandstone", copy(Blocks.SANDSTONE, MapColor.COLOR_PURPLE));
		CUT_TWILIGHT_SANDSTONE = stoneSet("cut_twilight_sandstone", "cut_twilight_sandstone", copy(Blocks.CUT_SANDSTONE, MapColor.COLOR_PURPLE));
		CHISELED_TWILIGHT_SANDSTONE = block("chiseled_twilight_sandstone", Block::new, copy(Blocks.CHISELED_SANDSTONE, MapColor.COLOR_PURPLE), BUILDING);
		DUSTED_GRAVEL = block("dusted_gravel", p -> new SandBlock(new ColorRGBA(DUSTED_GRAVEL_DUST), p), copy(Blocks.GRAVEL, MapColor.COLOR_PURPLE), NATURE);
		MOSSY_DUSTED_GRAVEL = block("mossy_dusted_gravel", Block::new, copy(Blocks.GRAVEL, MapColor.GRASS), NATURE);
		GLOWING_MOSSY_DUSTED_GRAVEL = block("glowing_mossy_dusted_gravel", Block::new, copy(Blocks.GRAVEL, MapColor.GRASS)
			.lightLevel(state -> GLOWING_MOSS_LIGHT), NATURE);
		DUSTED_BRICKS = stoneSet("dusted_bricks", "dusted_brick", copy(Blocks.SMOOTH_SANDSTONE, MapColor.COLOR_PURPLE));
		DUSTED_SHARD = item("dusted_shard", Item::new, BUILDING);

		stones();
		ores();
		desert();
		swamp();
		caves();
		springs();
		stellagmite();

		// the ground plants: sprouts, grasses and bushes (the glowing ones light up), tall grasses, flowers and buds
		plant("night_sprouts", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_BLUE, 0);
		plant("small_night_sprouts", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_BLUE, 0);
		plant("glowing_night_sprouts", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_BLUE, GLOW);
		plant("small_glowing_night_sprouts", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_BLUE, GLOW);
		plant("lunar_grass", StarlightPlantBlock.LOW, Blocks.FERN, MapColor.COLOR_BLUE, 0);
		plant("glowing_lunar_grass", StarlightPlantBlock.LOW, Blocks.FERN, MapColor.COLOR_BLUE, GLOW);
		for (String glow : List.of("", "glowing_")) {
			int light = glow.isEmpty() ? 0 : GLOW;
			plant(glow + "crescent_grass", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_BLUE, light);
			plant(glow + "parasol_grass", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_BLUE, light);
			plant(glow + "lunar_bush", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_BLUE, light);
			tall("tall_" + glow + "crescent_grass", MapColor.COLOR_BLUE, light);
		}
		plant("gladespike", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_YELLOW, 0);
		tall("tall_gladespike", MapColor.COLOR_YELLOW, 0);
		plant("vividstalk", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_RED, 0);
		tall("glintgrass", MapColor.COLOR_LIGHT_BLUE, GLINTGRASS_LIGHT);
		tall("pink_rose_bush", MapColor.COLOR_PINK, 0);
		plant("whisperbloom", StarlightPlantBlock.LOW, Blocks.FERN, MapColor.COLOR_PINK, 0);
		MOONLIGHT_BUSH = block("moonlight_bush", MoonlightBushBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.FERN).mapColor(MapColor.COLOR_BLUE)
			.randomTicks().lightLevel(state -> state.getValue(MoonlightBushBlock.BERRIES) ? MoonlightBushBlock.LIGHT : 0), NATURE);
		flower("pink_rose", MobEffects.HASTE, MapColor.COLOR_PINK, 0);
		flower("starlight_torchflower", MobEffects.GLOWING, MapColor.COLOR_PINK, GLOW);
		flower("starlight_flower", MobEffects.RESISTANCE, MapColor.COLOR_BLUE, GLOW);
		flower("conebloom", MobEffects.SLOW_FALLING, MapColor.COLOR_BROWN, 0);
		flower("withered_starlight_flower", MobEffects.WITHER, MapColor.COLOR_ORANGE, 0);
		flower("aureate_flower", MobEffects.ABSORPTION, MapColor.COLOR_YELLOW, 0);
		plant("orange_scarlet_bud", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_ORANGE, 0);
		plant("purple_scarlet_bud", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_PURPLE, 0);
		plant("red_scarlet_bud", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_RED, 0);
		plant("scarlet_grass", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_RED, 0);
		block("mauve_fern", p -> new StarlightPlantBlock(BUSH_HEIGHT, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.FERN)
			.mapColor(MapColor.COLOR_PURPLE), NATURE);
		// lunar berries plant the berry vines they grow on
		LUNAR_BERRIES = item("lunar_berries", p -> new BlockItem(BERRIES_VINES, p.useItemDescriptionPrefix().food(new FoodProperties.Builder()
			.nutrition(BERRY_NUTRITION).saturationModifier(BERRY_SATURATION).build())), NATURE);
		for (String potted : List.of("crescent_grass", "glowing_crescent_grass", "parasol_grass", "glowing_parasol_grass", "gladespike",
			"vividstalk", "pink_rose", "starlight_torchflower", "whisperbloom", "starlight_flower", "conebloom", "withered_starlight_flower",
			"aureate_flower", "lunar_sapling", "northland_sapling", "scarlet_sapling", "dead_lunar_bush", "desert_amethysia",
			"withered_desert_amethysia", "sunset_thornbloom", "red_crystalfleur", "blue_crystalfleur", "torreya_sapling", "amaramber_grass",
			"banyin_sapling", "nightfan", "swamp_rose", "fantafern", "green_fantafern", "glowing_mushroom", "shining_mushroom", "bouldershroom")) {
			Block plant = BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id(potted));
			Registry.register(BuiltInRegistries.BLOCK, key("potted_" + potted), new FlowerPotBlock(plant,
				BlockBehaviour.Properties.ofFullCopy(Blocks.POTTED_POPPY).setId(key("potted_" + potted))));
		}

		// the portal has no item: it is lit, not placed
		STARLIGHT_PORTAL = Registry.register(BuiltInRegistries.BLOCK, key("starlight_portal"), new StarlightPortalBlock(props("starlight_portal")
			.noCollision().strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.GLASS).lightLevel(state -> StarlightPortalBlock.LIGHT)));

		BLUE_STARLIGHT_CRYSTAL_SHARD = item("blue_starlight_crystal_shard", Item::new, BUILDING);
		ORB_OF_PROPHECY = item("orb_of_prophecy", p -> new OrbOfProphecyItem(p.stacksTo(1).rarity(Rarity.UNCOMMON)), null);

		// an axe strips a Starlight log or wood (vanilla's stripping only knows vanilla logs)
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			Block to = STRIPPED.get(state.getBlock());
			ItemStack held = player.getItemInHand(hand);
			if (to == null || player.isShiftKeyDown() || !held.is(ItemTags.AXES)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				server.setBlockAndUpdate(pos, to.defaultBlockState().setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS)));
				server.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
				held.hurtAndBreak(1, sp, hand);
			}
			return InteractionResult.SUCCESS;
		});
		FlammableBlockRegistry flames = FlammableBlockRegistry.getDefaultInstance();
		LOGS.forEach(log -> flames.add(log, LOG_BURN, LOG_SPREAD));
		PLANKS.forEach(planks -> flames.add(planks, PLANK_BURN, PLANK_SPREAD));
		LEAVES.forEach(leaves -> flames.add(leaves, LEAF_BURN, LEAF_SPREAD));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> BUILDING.forEach(output::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> NATURE.forEach(output::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ORB_OF_PROPHECY));

		com.jaymoskingdoms.starlight.boss.StarlightBosses.register();
	}

	/**
	 * The stone families: grimstone and voidstone with their slabs, stairs and walls, bricks, polished stone, tiles (cracked
	 * kinds too), chiseled and glowing stone; nebulaite and its bricks; and the permafrost's eternal and haze ice with their
	 * bricks and lanterns, reinforced ice and ashen snow.
	 */
	private static void stones() {
		shapes(GRIMSTONE, "grimstone");
		shapes(COBBLED_GRIMSTONE, "cobbled_grimstone");
		stoneSet("grimstone_bricks", "grimstone_brick", copy(Blocks.STONE_BRICKS, MapColor.COLOR_GRAY));
		block("cracked_grimstone_bricks", Block::new, copy(Blocks.CRACKED_STONE_BRICKS, MapColor.COLOR_GRAY), BUILDING);
		stoneSet("polished_grimstone", "polished_grimstone", copy(Blocks.STONE_BRICKS, MapColor.COLOR_GRAY));
		stoneSet("grimstone_tiles", "grimstone_tile", copy(Blocks.STONE_BRICKS, MapColor.COLOR_GRAY));
		block("cracked_grimstone_tiles", Block::new, copy(Blocks.CRACKED_STONE_BRICKS, MapColor.COLOR_GRAY), BUILDING);
		stoneSet("polished_grimstone_tiles", "polished_grimstone_tile", copy(Blocks.STONE_BRICKS, MapColor.COLOR_GRAY));
		block("chiseled_grimstone", Block::new, copy(Blocks.STONE_BRICKS, MapColor.COLOR_GRAY), BUILDING);
		GLOWING_GRIMSTONE = block("glowing_grimstone", Block::new, copy(Blocks.STONE_BRICKS, MapColor.COLOR_GRAY)
			.lightLevel(state -> GLOWING_STONE_LIGHT), NATURE);

		shapes(VOIDSTONE, "voidstone");
		shapes(COBBLED_VOIDSTONE, "cobbled_voidstone");
		stoneSet("voidstone_bricks", "voidstone_brick", copy(Blocks.DEEPSLATE_BRICKS, MapColor.COLOR_BLACK));
		block("cracked_voidstone_bricks", Block::new, copy(Blocks.CRACKED_DEEPSLATE_BRICKS, MapColor.COLOR_BLACK), BUILDING);
		stoneSet("polished_voidstone", "polished_voidstone", copy(Blocks.DEEPSLATE_BRICKS, MapColor.COLOR_BLACK));
		stoneSet("voidstone_tiles", "voidstone_tile", copy(Blocks.DEEPSLATE_BRICKS, MapColor.COLOR_BLACK));
		block("cracked_voidstone_tiles", Block::new, copy(Blocks.CRACKED_DEEPSLATE_BRICKS, MapColor.COLOR_BLACK), BUILDING);
		GLOWING_VOIDSTONE = block("glowing_voidstone", Block::new, copy(Blocks.DEEPSLATE_BRICKS, MapColor.COLOR_BLACK)
			.lightLevel(state -> GLOWING_STONE_LIGHT), NATURE);

		NEBULAITE = block("nebulaite", Block::new, copy(Blocks.DEEPSLATE, MapColor.COLOR_BLACK).strength(NEBULAITE_HARDNESS, NEBULAITE_BLAST), BUILDING);
		stoneSet("nebulaite_bricks", "nebulaite_brick", copy(Blocks.DEEPSLATE_BRICKS, MapColor.COLOR_BLACK).strength(NEBULAITE_HARDNESS, NEBULAITE_BLAST));
		block("chiseled_nebulaite_bricks", Block::new, copy(Blocks.CHISELED_DEEPSLATE, MapColor.COLOR_BLACK)
			.strength(NEBULAITE_HARDNESS, NEBULAITE_BLAST), BUILDING);

		ETERNAL_ICE = block("eternal_ice", Block::new, copy(Blocks.STONE, MapColor.ICE).sound(SoundType.GLASS), NATURE);
		THIN_ETERNAL_ICE = block("thin_eternal_ice", TransparentBlock::new, copy(Blocks.PACKED_ICE, MapColor.ICE).noOcclusion(), NATURE);
		stoneSet("eternal_ice_bricks", "eternal_ice_brick", copy(Blocks.STONE_BRICKS, MapColor.ICE).sound(SoundType.GLASS));
		block("eternal_ice_lantern", p -> new IceLanternBlock(IceLanternBlock.ETERNAL, IceLanternBlock.ETERNAL, p),
			copy(Blocks.LANTERN, MapColor.ICE).sound(SoundType.GLASS), BUILDING);
		HAZE_ICE = block("haze_ice", Block::new, copy(Blocks.DEEPSLATE, MapColor.ICE).sound(SoundType.GLASS), NATURE);
		stoneSet("haze_ice_bricks", "haze_ice_brick", copy(Blocks.DEEPSLATE_BRICKS, MapColor.ICE).sound(SoundType.GLASS));
		block("haze_ice_lantern", p -> new IceLanternBlock(IceLanternBlock.HAZE, IceLanternBlock.HAZE_HANGING, p),
			copy(Blocks.LANTERN, MapColor.ICE).sound(SoundType.GLASS), BUILDING);
		block("reinforced_ice", TransparentBlock::new, copy(Blocks.GLASS, MapColor.ICE), BUILDING);
		block("reinforced_ice_pane", IronBarsBlock::new, copy(Blocks.GLASS_PANE, MapColor.ICE), BUILDING);
		ASHEN_SNOW = block("ashen_snow", AshenSnowBlock::new, copy(Blocks.SNOW, MapColor.COLOR_GRAY).noCollision(), NATURE);
	}

	/**
	 * The ores, in each stone they grow in (grimstone, voidstone, eternal and haze ice; the swamp's mud ores come with the
	 * swamp), and the blocks of what they yield: starcore (its block drinks lava like a sponge drinks water), deepsilver,
	 * malarite, saltpeter, redstone, and glacite. (Upstream's starlit diamond is left out: the pack keeps diamond gear off.)
	 */
	private static void ores() {
		STARCORE = item("starcore", Item::new, NATURE);
		ore("grimstone_starcore_ore", Blocks.COAL_ORE, MapColor.STONE, 0, 2, STARCORE_ORE_LIGHT);
		ore("voidstone_starcore_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.DEEPSLATE, 0, 2, DEEP_STARCORE_ORE_LIGHT);
		ore("eternal_ice_starcore_ore", Blocks.COAL_ORE, MapColor.ICE, 0, 2, ICE_STARCORE_ORE_LIGHT);
		ore("haze_ice_starcore_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.ICE, 0, 2, HAZE_STARCORE_ORE_LIGHT);
		STARCORE_BLOCK = block("starcore_block", StarcoreBlock::new, copy(Blocks.DIAMOND_BLOCK, MapColor.COLOR_ORANGE)
			.lightLevel(state -> STARCORE_LIGHT_LEVEL), BUILDING);
		BLAZING_STARCORE_BLOCK = block("blazing_starcore_block", StarcoreBlock.Blazing::new, copy(Blocks.DIAMOND_BLOCK, MapColor.COLOR_ORANGE)
			.lightLevel(state -> BLAZING_LIGHT), BUILDING);
		STARCORE_LIGHT = block("starcore_light", Block::new, copy(Blocks.OCHRE_FROGLIGHT, MapColor.COLOR_ORANGE).sound(SoundType.STONE)
			.lightLevel(state -> FULL_LIGHT), BUILDING);

		RAW_DEEPSILVER = item("raw_deepsilver", Item::new, NATURE);
		DEEPSILVER_INGOT = item("deepsilver_ingot", Item::new, NATURE);
		DEEPSILVER_NUGGET = item("deepsilver_nugget", Item::new, NATURE);
		ore("grimstone_deepsilver_ore", Blocks.COAL_ORE, MapColor.STONE, 0, 0, 0);
		ore("voidstone_deepsilver_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.DEEPSLATE, 0, 0, 0);
		ore("eternal_ice_deepsilver_ore", Blocks.COAL_ORE, MapColor.ICE, 0, 0, 0);
		ore("haze_ice_deepsilver_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.ICE, 0, 0, 0);
		block("raw_deepsilver_block", Block::new, copy(Blocks.RAW_IRON_BLOCK, MapColor.RAW_IRON).strength(DEEPSILVER_HARDNESS, DEEPSILVER_BLAST), BUILDING);
		block("deepsilver_block", Block::new, copy(Blocks.IRON_BLOCK, MapColor.METAL).strength(DEEPSILVER_HARDNESS, DEEPSILVER_BLAST), BUILDING);
		block("deepsilver_grate", WaterloggedTransparentBlock::new, copy(Blocks.IRON_BLOCK, MapColor.METAL)
			.strength(DEEPSILVER_HARDNESS, DEEPSILVER_BLAST).noOcclusion().isSuffocating(Blocks::never), BUILDING);
		block("deepsilver_bars", IronBarsBlock::new, copy(Blocks.IRON_BARS, MapColor.METAL).strength(DEEPSILVER_HARDNESS, DEEPSILVER_BLAST), BUILDING);

		MALARITE = item("malarite", Item::new, NATURE);
		ore("grimstone_malarite_ore", Blocks.COAL_ORE, MapColor.STONE, 0, 2, 0);
		ore("voidstone_malarite_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.DEEPSLATE, 0, 2, 0);
		block("malarite_block", Block::new, copy(Blocks.GOLD_BLOCK, MapColor.COLOR_PURPLE).strength(MALARITE_HARDNESS, DEEPSILVER_BLAST), BUILDING);

		SALTPETER_POWDER = item("saltpeter_powder", Item::new, NATURE);
		ore("grimstone_saltpeter_ore", Blocks.COAL_ORE, MapColor.STONE, 0, 2, 0);
		ore("voidstone_saltpeter_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.DEEPSLATE, 0, 2, 0);
		ore("eternal_ice_saltpeter_ore", Blocks.COAL_ORE, MapColor.ICE, 0, 2, 0);
		ore("haze_ice_saltpeter_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.ICE, 0, 2, 0);
		block("saltpeter_block", Block::new, copy(Blocks.COAL_BLOCK, MapColor.COLOR_YELLOW), BUILDING);

		block("grimstone_redstone_ore", RedStoneOreBlock::new, copy(Blocks.REDSTONE_ORE, MapColor.STONE), NATURE);
		block("voidstone_redstone_ore", RedStoneOreBlock::new, copy(Blocks.DEEPSLATE_REDSTONE_ORE, MapColor.DEEPSLATE), NATURE);
		ore("eternal_ice_redstone_ore", Blocks.COAL_ORE, MapColor.ICE, 0, 0, 0);
		ore("haze_ice_redstone_ore", Blocks.DEEPSLATE_COAL_ORE, MapColor.ICE, 0, 0, 0);

		GLACITE_SHARD = item("glacite_shard", Item::new, NATURE);
		GLACITE = block("glacite", p -> new DropExperienceBlock(UniformInt.of(3, 7), p), copy(Blocks.DIAMOND_ORE, MapColor.SNOW).sound(SoundType.GLASS), NATURE);
		block("glacite_block", Block::new, copy(Blocks.DIAMOND_BLOCK, MapColor.SNOW).sound(SoundType.GLASS), BUILDING);
	}

	/** An ore like {@code like} (its hardness and tool), with upstream's experience and light; ice ores sound of glass. */
	/**
	 * The Crystallized Desert's and the crystal caves' blocks: crystallized sand and dimslag, the dead lunar tree's logs, the red
	 * and blue starlight crystals (blocks, clusters, lanterns), crystal moss and its carpets, the crystalfleurs and their
	 * vines, the desert's plants, and the lunaris cactus with its fruit and gel.
	 */
	private static void desert() {
		CRYSTALLIZED_SAND = block("crystallized_sand", Block::new, copy(Blocks.SAND, MapColor.COLOR_PURPLE), NATURE);
		DIMSLAG = block("dimslag", p -> new SandBlock(new ColorRGBA(DIMSLAG_DUST), p), copy(Blocks.GRAVEL, MapColor.COLOR_GRAY), NATURE);
		DEAD_LUNAR_LOG = block("dead_lunar_log", RotatedPillarBlock::new, copy(Blocks.OAK_LOG, MapColor.COLOR_BLACK).strength(DEAD_LOG_HARDNESS), NATURE);
		RED_CRYSTALLIZED_LUNAR_LOG = block("red_crystallized_lunar_log", RotatedPillarBlock::new,
			copy(Blocks.OAK_LOG, MapColor.COLOR_BLACK).strength(DEAD_LOG_HARDNESS), NATURE);
		BLUE_CRYSTALLIZED_LUNAR_LOG = block("blue_crystallized_lunar_log", RotatedPillarBlock::new,
			copy(Blocks.OAK_LOG, MapColor.COLOR_BLACK).strength(DEAD_LOG_HARDNESS), NATURE);
		LOGS.addAll(List.of(DEAD_LUNAR_LOG, RED_CRYSTALLIZED_LUNAR_LOG, BLUE_CRYSTALLIZED_LUNAR_LOG));

		RED_STARLIGHT_CRYSTAL_BLOCK = block("red_starlight_crystal_block", Block::new, crystal(MapColor.COLOR_RED, CRYSTAL_LIGHT), BUILDING);
		BLUE_STARLIGHT_CRYSTAL_BLOCK = block("blue_starlight_crystal_block", Block::new, crystal(MapColor.COLOR_BLUE, CRYSTAL_LIGHT), BUILDING);
		RED_STARLIGHT_CRYSTAL_CLUSTER = block("red_starlight_crystal_cluster", p -> new AmethystClusterBlock(CLUSTER_HEIGHT, CLUSTER_INSET, p),
			crystal(MapColor.COLOR_RED, CRYSTAL_LIGHT).noOcclusion(), NATURE);
		BLUE_STARLIGHT_CRYSTAL_CLUSTER = block("blue_starlight_crystal_cluster", p -> new AmethystClusterBlock(CLUSTER_HEIGHT, CLUSTER_INSET, p),
			crystal(MapColor.COLOR_BLUE, CRYSTAL_LIGHT).noOcclusion(), NATURE);
		BLOOMING_RED_STARLIGHT_CRYSTAL_CLUSTER = block("blooming_red_starlight_crystal_cluster",
			p -> new AmethystClusterBlock(CLUSTER_HEIGHT, CLUSTER_INSET, p), crystal(MapColor.COLOR_RED, CRYSTAL_LIGHT).noOcclusion(), NATURE);
		BLOOMING_BLUE_STARLIGHT_CRYSTAL_CLUSTER = block("blooming_blue_starlight_crystal_cluster",
			p -> new AmethystClusterBlock(CLUSTER_HEIGHT, CLUSTER_INSET, p), crystal(MapColor.COLOR_BLUE, CRYSTAL_LIGHT).noOcclusion(), NATURE);
		block("red_starlight_crystal_lantern", Block::new, crystal(MapColor.COLOR_RED, LANTERN_LIGHT), BUILDING);
		block("blue_starlight_crystal_lantern", Block::new, crystal(MapColor.COLOR_BLUE, LANTERN_LIGHT), BUILDING);
		RED_STARLIGHT_CRYSTAL_SHARD = item("red_starlight_crystal_shard", Item::new, BUILDING);

		// (upstream's crystal moss spreads a patch of itself under bone meal and drips falling moss; here it is plain moss)
		block("red_crystal_moss_block", Block::new, moss(MapColor.COLOR_RED, SoundType.MOSS, 0), NATURE);
		block("blue_crystal_moss_block", Block::new, moss(MapColor.COLOR_BLUE, SoundType.MOSS, 0), NATURE);
		RED_CRYSTAL_MOSS_CARPET = block("red_crystal_moss_carpet", CarpetBlock::new, moss(MapColor.COLOR_RED, SoundType.MOSS_CARPET, CRYSTAL_LIGHT), NATURE);
		BLUE_CRYSTAL_MOSS_CARPET = block("blue_crystal_moss_carpet", CarpetBlock::new, moss(MapColor.COLOR_BLUE, SoundType.MOSS_CARPET, CRYSTAL_LIGHT),
			NATURE);

		// (the crystalfleurs' and amethysias' stew gives Crystal Infection upstream, an effect that is Powers'; here poison)
		RED_CRYSTALFLEUR = block("red_crystalfleur", p -> new DesertFlowerBlock(MobEffects.POISON, CRYSTALFLEUR_STEW, p),
			BlockBehaviour.Properties.ofFullCopy(Blocks.POPPY).mapColor(MapColor.COLOR_RED), NATURE);
		BLUE_CRYSTALFLEUR = block("blue_crystalfleur", p -> new DesertFlowerBlock(MobEffects.POISON, CRYSTALFLEUR_STEW, p),
			BlockBehaviour.Properties.ofFullCopy(Blocks.POPPY).mapColor(MapColor.COLOR_BLUE), NATURE);
		RED_CRYSTALFLEUR_VINE = block("red_crystalfleur_vine", GlowLichenBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.GLOW_LICHEN)
			.mapColor(MapColor.COLOR_RED).lightLevel(state -> 0), NATURE);
		BLUE_CRYSTALFLEUR_VINE = block("blue_crystalfleur_vine", GlowLichenBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.GLOW_LICHEN)
			.mapColor(MapColor.COLOR_BLUE).lightLevel(state -> 0), NATURE);
		block("desert_amethysia", p -> new DesertFlowerBlock(MobEffects.POISON, AMETHYSIA_STEW, p),
			BlockBehaviour.Properties.ofFullCopy(Blocks.POPPY).mapColor(MapColor.COLOR_PURPLE), NATURE);
		block("withered_desert_amethysia", p -> new DesertFlowerBlock(MobEffects.POISON, AMETHYSIA_STEW, p),
			BlockBehaviour.Properties.ofFullCopy(Blocks.POPPY).mapColor(MapColor.COLOR_PURPLE), NATURE);
		block("dead_lunar_bush", p -> new StarlightPlantBlock(BUSH_HEIGHT, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.DEAD_BUSH), NATURE);
		block("sunset_thornbloom", p -> new StarlightPlantBlock(DESERT_BUSH_HEIGHT, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.DEAD_BUSH)
			.mapColor(MapColor.COLOR_ORANGE), NATURE);
		block("amethysia_grass", p -> new StarlightPlantBlock(DESERT_BUSH_HEIGHT, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.FERN)
			.mapColor(MapColor.COLOR_PURPLE), NATURE);
		block("crystallized_lunar_grass", p -> new StarlightPlantBlock(CRYSTAL_GRASS_HEIGHT, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.SHORT_GRASS)
			.mapColor(MapColor.COLOR_RED), NATURE);
		block("red_crystal_roots", p -> new StarlightPlantBlock(StarlightPlantBlock.LOW, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.SHORT_GRASS)
			.mapColor(MapColor.COLOR_RED), NATURE);
		block("blue_crystal_roots", p -> new StarlightPlantBlock(StarlightPlantBlock.LOW, true, p), BlockBehaviour.Properties.ofFullCopy(Blocks.SHORT_GRASS)
			.mapColor(MapColor.COLOR_BLUE), NATURE);
		block("twilvewyrm_herb", StoneTallPlantBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LARGE_FERN).mapColor(MapColor.COLOR_BLUE),
			NATURE, DoubleHighBlockItem::new);
		block("stellafly_bush", StoneTallPlantBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LARGE_FERN).mapColor(MapColor.COLOR_BLUE),
			NATURE, DoubleHighBlockItem::new);
		block("glimmerfly_bush", StoneTallPlantBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LARGE_FERN).mapColor(MapColor.COLOR_RED)
			.lightLevel(state -> GLIMMERFLY_LIGHT), NATURE, DoubleHighBlockItem::new);

		// the lunaris cactus; shears carve its fruit in place (a carved fruit and its lantern stand as carved pumpkins do)
		LUNARIS_CACTUS = block("lunaris_cactus", LunarisCactusBlock::new, copy(Blocks.CACTUS, MapColor.COLOR_PURPLE), NATURE);
		block("lunaris_cactus_gel_block", SlimeBlock::new, copy(Blocks.SLIME_BLOCK, MapColor.COLOR_PURPLE), BUILDING);
		CARVED_LUNARIS_CACTUS_FRUIT = block("carved_lunaris_cactus_fruit", CarvedPumpkinBlock::new, copy(Blocks.CARVED_PUMPKIN, MapColor.COLOR_PURPLE),
			NATURE);
		block("lunaris_cactus_fruit_lantern", CarvedPumpkinBlock::new, copy(Blocks.JACK_O_LANTERN, MapColor.COLOR_PURPLE), BUILDING);
		LUNARIS_CACTUS_FRUIT = item("lunaris_cactus_fruit", p -> new Item(p.food(new FoodProperties.Builder().nutrition(FRUIT_NUTRITION)
			.saturationModifier(FRUIT_SATURATION).build(), Consumables.defaultFood()
			.onConsume(new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(MobEffects.GLOWING, FRUIT_GLOW_TICKS, 0)), FRUIT_EFFECT_CHANCE))
			.onConsume(new ApplyStatusEffectsConsumeEffect(List.of(new MobEffectInstance(MobEffects.POISON, FRUIT_POISON_TICKS, 0)), FRUIT_EFFECT_CHANCE))
			.build())), NATURE);
		LUNARIS_CACTUS_GEL = item("lunaris_cactus_gel", p -> new Item(p.food(new FoodProperties.Builder().nutrition(GEL_NUTRITION)
			.saturationModifier(FRUIT_SATURATION).alwaysEdible().build())), NATURE);
	}

	/**
	 * The Dark Swamp: banyin wood with its roots, nightfall mud (glowing, packed and in bricks) with its deepsilver and malarite
	 * ores, fantasy grass, the swamp's plants and glowing mushrooms, its floating lily pads and duckweed, and pungency fruit.
	 */
	private static void swamp() {
		BANYIN_LOG = woodSet("banyin", MapColor.COLOR_BROWN, MapColor.COLOR_BROWN);
		BANYIN_PLANKS = planks("banyin", MapColor.COLOR_BROWN);
		BANYIN_LEAVES = leaves("banyin_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), MapColor.COLOR_PURPLE);
		BANYIN_SAPLING = sapling("banyin_sapling", BANYIN_TREE, BANYIN_HUGE_TREE, MapColor.COLOR_PURPLE);
		block("banyin_roots", p -> new MangroveRootsBlock(p) {
		}, BlockBehaviour.Properties.ofFullCopy(Blocks.MANGROVE_ROOTS), NATURE);
		block("muddy_banyin_roots", RotatedPillarBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.MUDDY_MANGROVE_ROOTS), NATURE);

		NIGHTFALL_MUD = block("nightfall_mud", MudBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.MUD), NATURE);
		block("glowing_nightfall_mud", MudBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.MUD).lightLevel(state -> FULL_LIGHT), NATURE);
		PACKED_NIGHTFALL_MUD = block("packed_nightfall_mud", Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.PACKED_MUD), BUILDING);
		stoneSet("nightfall_mud_bricks", "nightfall_mud_brick", BlockBehaviour.Properties.ofFullCopy(Blocks.MUD_BRICKS));
		block("nightfall_mud_deepsilver_ore", Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.MUD).strength(MUD_ORE_HARDNESS)
			.requiresCorrectToolForDrops(), NATURE);
		block("packed_nightfall_mud_deepsilver_ore", Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.PACKED_MUD)
			.strength(PACKED_MUD_ORE_HARDNESS).requiresCorrectToolForDrops(), NATURE);
		block("nightfall_mud_malarite_ore", p -> new DropExperienceBlock(UniformInt.of(0, 2), p), BlockBehaviour.Properties.ofFullCopy(Blocks.MUD)
			.strength(MUD_ORE_HARDNESS).requiresCorrectToolForDrops(), NATURE);
		block("packed_nightfall_mud_malarite_ore", p -> new DropExperienceBlock(UniformInt.of(0, 2), p), BlockBehaviour.Properties
			.ofFullCopy(Blocks.PACKED_MUD).strength(PACKED_MUD_ORE_HARDNESS).requiresCorrectToolForDrops(), NATURE);

		FANTASY_GRASS_BLOCK = block("fantasy_grass_block", p -> new NightfallGrassBlock(NIGHTFALL_MUD, p), BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_PURPLE).strength(0.6F).sound(SoundType.GRASS).randomTicks(), NATURE);
		block("fantasy_grass_carpet", CarpetBlock::new, copy(Blocks.MOSS_CARPET, MapColor.COLOR_PURPLE), NATURE);

		plant("fantabud", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_PURPLE, 0);
		plant("green_fantabud", StarlightPlantBlock.LOW, Blocks.NETHER_SPROUTS, MapColor.COLOR_GREEN, 0);
		plant("fantafern", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_PURPLE, FULL_LIGHT);
		plant("green_fantafern", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_GREEN, 0);
		plant("fantagrass", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_PURPLE, FULL_LIGHT);
		plant("green_fantagrass", BUSH_HEIGHT, Blocks.FERN, MapColor.COLOR_GREEN, 0);
		flower("swamp_rose", MobEffects.POISON, MapColor.COLOR_GREEN, 0);
		flower("nightfan", MobEffects.SLOW_FALLING, MapColor.COLOR_PURPLE, 0);
		tall("nightfan_bush", MapColor.COLOR_PURPLE, 0);
		GLOWING_MUSHROOM = block("glowing_mushroom", p -> new MushroomBlock(HUGE_GLOWING_MUSHROOM, p) {
		}, copy(Blocks.RED_MUSHROOM, MapColor.COLOR_BLUE).lightLevel(state -> FULL_LIGHT), NATURE);
		block("glowing_mushroom_block", HugeMushroomBlock::new, copy(Blocks.RED_MUSHROOM_BLOCK, MapColor.COLOR_BLUE).lightLevel(state -> FULL_LIGHT),
			NATURE);
		block("glowing_mushroom_stem", HugeMushroomBlock::new, copy(Blocks.MUSHROOM_STEM, MapColor.COLOR_BLUE), NATURE);
		// the Lucent Mycelium Isle's red shining mushrooms, which grow huge with bone meal too
		SHINING_MUSHROOM = block("shining_mushroom", p -> new MushroomBlock(HUGE_SHINING_MUSHROOM, p) {
		}, copy(Blocks.RED_MUSHROOM, MapColor.TERRACOTTA_RED).lightLevel(state -> FULL_LIGHT), NATURE);
		block("shining_mushroom_block", HugeMushroomBlock::new, copy(Blocks.RED_MUSHROOM_BLOCK, MapColor.TERRACOTTA_RED)
			.lightLevel(state -> FULL_LIGHT), NATURE);
		block("shining_mushroom_stem", HugeMushroomBlock::new, copy(Blocks.MUSHROOM_STEM, MapColor.TERRACOTTA_RED), NATURE);

		MOONLIGHT_LILY_PAD = block("moonlight_lily_pad", StarlightLilyPadBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LILY_PAD), NATURE,
			PlaceOnWaterBlockItem::new);
		STARLIT_LILY_PAD = block("starlit_lily_pad", StarlightLilyPadBlock.Starlit::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LILY_PAD)
			.lightLevel(state -> state.getValue(StarlightLilyPadBlock.Starlit.LIT) ? FULL_LIGHT : 0), NATURE, PlaceOnWaterBlockItem::new);
		MOONLIGHT_DUCKWEED = block("moonlight_duckweed", StarlightLilyPadBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LILY_PAD)
			.noCollision(), NATURE, PlaceOnWaterBlockItem::new);

		// (upstream's silver pungency fruit, its tools and its smithing template are Powers')
		PUNGENCY_FRUIT_VINES = Registry.register(BuiltInRegistries.BLOCK, key("pungency_fruit_vines"), new PungencyVinesBlock(
			BlockBehaviour.Properties.ofFullCopy(Blocks.BEETROOTS).mapColor(MapColor.COLOR_PURPLE).setId(key("pungency_fruit_vines"))));
		PUNGENCY_FRUIT_SEEDS = item("pungency_fruit_seeds", p -> new BlockItem(PUNGENCY_FRUIT_VINES, p.useItemDescriptionPrefix()), NATURE);
		PUNGENCY_FRUIT = item("pungency_fruit", p -> new Item(p.food(new FoodProperties.Builder().nutrition(PUNGENCY_NUTRITION)
			.saturationModifier(PUNGENCY_SATURATION).build(), queasy())), NATURE);
		PUNGENCY_STEW = item("pungency_stew", p -> new Item(p.stacksTo(1).food(new FoodProperties.Builder().nutrition(PUNGENCY_STEW_NUTRITION)
			.saturationModifier(PUNGENCY_SATURATION).build(), queasy()).usingConvertsTo(Items.BOWL)), NATURE);
	}

	/**
	 * What hangs in the caves and from the trees: cave moss (and its veins, block and carpet), the lunar berry vines, the
	 * Dark Swamp's hanging fantagrass and the Torreya Forest's glowing vines; and the lunar reeds by the water.
	 */
	private static void caves() {
		CAVE_MOSS = block("cave_moss", p -> new HangingPlantBlock.Head(HangingPlantBlock.WIDE, SLOW_GROWTH, false, () -> CAVE_MOSS_PLANT, p),
			copy(Blocks.CAVE_VINES, MapColor.PLANT).lightLevel(state -> CAVE_MOSS_LIGHT), NATURE);
		CAVE_MOSS_PLANT = bare("cave_moss_plant", p -> new HangingPlantBlock.Body(HangingPlantBlock.WIDE, false, () -> CAVE_MOSS, p),
			copy(Blocks.CAVE_VINES_PLANT, MapColor.PLANT).lightLevel(state -> CAVE_MOSS_LIGHT));
		bare("cave_moss_vein", MultifaceBlock::new, copy(Blocks.GLOW_LICHEN, MapColor.PLANT).lightLevel(state -> CAVE_MOSS_LIGHT));
		block("cave_moss_block", CaveMossBlock::new, copy(Blocks.MOSS_BLOCK, MapColor.PLANT).strength(0.1F), NATURE);
		block("cave_moss_carpet", CaveMossBlock.Carpet::new, copy(Blocks.MOSS_CARPET, MapColor.PLANT).strength(0.1F), NATURE);

		// (the berries glow, as glow berries do)
		BERRIES_VINES = bare("berries_vines", p -> new LunarBerryVinesBlock(() -> BERRIES_VINES_PLANT, p),
			copy(Blocks.CAVE_VINES, MapColor.COLOR_LIGHT_BLUE));
		BERRIES_VINES_PLANT = bare("berries_vines_plant", p -> new LunarBerryVinesBlock.Plant(() -> BERRIES_VINES, p),
			copy(Blocks.CAVE_VINES_PLANT, MapColor.COLOR_LIGHT_BLUE));

		HANGING_FANTAGRASS = block("hanging_fantagrass", p -> new HangingPlantBlock.Head(HangingPlantBlock.WIDE, SLOW_GROWTH, true,
			() -> HANGING_FANTAGRASS_PLANT, p), copy(Blocks.CAVE_VINES, MapColor.PLANT).lightLevel(state -> 0), NATURE);
		HANGING_FANTAGRASS_PLANT = bare("hanging_fantagrass_plant", p -> new HangingPlantBlock.Body(HangingPlantBlock.WIDE, true,
			() -> HANGING_FANTAGRASS, p), copy(Blocks.CAVE_VINES_PLANT, MapColor.PLANT).lightLevel(state -> 0));
		// (only the tip of the torreya vines glows, as upstream)
		TORREYA_VINES = block("torreya_vines", p -> new HangingPlantBlock.Head(HangingPlantBlock.THIN, TORREYA_VINE_GROWTH, true,
			() -> TORREYA_VINES_PLANT, p), copy(Blocks.CAVE_VINES, MapColor.COLOR_YELLOW).lightLevel(state -> FULL_LIGHT), NATURE);
		TORREYA_VINES_PLANT = bare("torreya_vines_plant", p -> new HangingPlantBlock.TopBody(HangingPlantBlock.THIN, true, () -> TORREYA_VINES, p),
			copy(Blocks.CAVE_VINES_PLANT, MapColor.COLOR_BLACK).lightLevel(state -> 0));

		// the bouldershrooms of the caves' walls, which bone meal may grow huge, with their roots
		block("bouldershroom", BouldershroomBlock::new, copy(Blocks.RED_MUSHROOM, MapColor.COLOR_PINK), NATURE);
		BOULDERSHROOM_BLOCK = block("bouldershroom_block", HugeMushroomBlock::new, copy(Blocks.RED_MUSHROOM_BLOCK, MapColor.COLOR_PINK), NATURE);
		BOULDERSHROOM_STEM = block("bouldershroom_stem", HugeMushroomBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.MUSHROOM_STEM), NATURE);
		BOULDERSHROOM_ROOTS = block("bouldershroom_roots", p -> new HangingPlantBlock.Head(HangingPlantBlock.WIDE, SLOW_GROWTH, false,
			() -> BOULDERSHROOM_ROOTS_PLANT, p), roots().randomTicks(), NATURE);
		BOULDERSHROOM_ROOTS_PLANT = bare("bouldershroom_roots_plant", p -> new HangingPlantBlock.Body(HangingPlantBlock.WIDE, false,
			() -> BOULDERSHROOM_ROOTS, p), roots());
		item("bouldershroom_stew", p -> new Item(p.stacksTo(1).food(new FoodProperties.Builder().nutrition(BOULDERSHROOM_STEW_NUTRITION)
			.saturationModifier(BOULDERSHROOM_STEW_SATURATION).build()).usingConvertsTo(Items.BOWL)), NATURE);

		// the lunar reeds grow on sand too
		block("lunar_reed", p -> new DoublePlantBlock(p) {
			@Override
			protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
				return super.mayPlaceOn(state, level, pos) || state.is(BlockTags.SAND);
			}
		}, copy(Blocks.LARGE_FERN, MapColor.COLOR_BLUE).lightLevel(state -> FULL_LIGHT), NATURE, DoubleHighBlockItem::new);
	}

	/** The bouldershroom's roots (which drop nothing, as upstream). */
	private static BlockBehaviour.Properties roots() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).noCollision().instabreak().sound(SoundType.GRASS)
			.pushReaction(PushReaction.POPPED).noLootTable();
	}

	/**
	 * The hot springs' stone: springstone with its bricks, polished and chiseled stone, and thermal springstone (with its
	 * bricks), which smelts to an ingot (its gear is Powers').
	 */
	private static void springs() {
		BlockBehaviour.Properties stone = copy(Blocks.STONE, MapColor.COLOR_BROWN).strength(SPRINGSTONE_HARDNESS, SPRINGSTONE_HARDNESS);
		BlockBehaviour.Properties bricks = copy(Blocks.STONE_BRICKS, MapColor.COLOR_BROWN).strength(SPRINGSTONE_HARDNESS, SPRINGSTONE_HARDNESS);
		stoneSet("springstone", "springstone", stone);
		stoneSet("springstone_bricks", "springstone_brick", bricks);
		stoneSet("polished_springstone", "polished_springstone", copy(Blocks.STONE_BRICKS, MapColor.COLOR_BROWN)
			.strength(SPRINGSTONE_HARDNESS, SPRINGSTONE_HARDNESS));
		block("chiseled_springstone", Block::new, copy(Blocks.STONE_BRICKS, MapColor.COLOR_BROWN)
			.strength(SPRINGSTONE_HARDNESS, SPRINGSTONE_HARDNESS), BUILDING);
		stoneSet("thermal_springstone", "thermal_springstone", copy(Blocks.DIAMOND_ORE, MapColor.COLOR_BROWN));
		stoneSet("thermal_springstone_bricks", "thermal_springstone_brick", copy(Blocks.STONE_BRICKS, MapColor.COLOR_BROWN)
			.strength(SPRINGSTONE_HARDNESS, SPRINGSTONE_HARDNESS));
		item("thermal_springstone_ingot", Item::new, BUILDING);
	}

	/**
	 * Stellagmite, the caves' pale spires, with its slab, stairs and wall, each paired with its molten kind; and polished
	 * stellagmite with its own.
	 */
	private static void stellagmite() {
		for (String molten : List.of("", "molten_")) {
			BlockBehaviour.Properties look = copy(Blocks.STONE, MapColor.TERRACOTTA_WHITE).lightLevel(state -> molten.isEmpty() ? 0 : MOLTEN_LIGHT);
			Block base = block(molten + "stellagmite", StellagmiteBlock::new, look, NATURE);
			block(molten + "stellagmite_slab", StellagmiteBlock.Slab::new, BlockBehaviour.Properties.ofFullCopy(base), BUILDING);
			block(molten + "stellagmite_stairs", p -> new StellagmiteBlock.Stairs(base.defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(base),
				BUILDING);
			block(molten + "stellagmite_wall", StellagmiteBlock.Wall::new, BlockBehaviour.Properties.ofFullCopy(base).forceSolidOn(), BUILDING);
		}
		for (String shape : List.of("", "_slab", "_stairs", "_wall")) {
			StellagmiteBlock.pair(BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("stellagmite" + shape)),
				BuiltInRegistries.BLOCK.getValue(JaymosKingdoms.id("molten_stellagmite" + shape)));
		}
		stoneSet("polished_stellagmite", "polished_stellagmite", copy(Blocks.STONE, MapColor.TERRACOTTA_WHITE));
	}

	/** A block with no item of its own. */
	private static <B extends Block> B bare(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
		return Registry.register(BuiltInRegistries.BLOCK, key(name), make.apply(properties.setId(key(name))));
	}

	/** Eating pungency fruit may make one queasy (nausea for 6 seconds), as upstream. */
	private static net.minecraft.world.item.component.Consumable queasy() {
		return Consumables.defaultFood().onConsume(new ApplyStatusEffectsConsumeEffect(
			List.of(new MobEffectInstance(MobEffects.NAUSEA, PUNGENCY_NAUSEA_TICKS, 0)), PUNGENCY_NAUSEA_CHANCE)).build();
	}

	private static BlockBehaviour.Properties crystal(MapColor color, int light) {
		return BlockBehaviour.Properties.of().mapColor(color).strength(CRYSTAL_HARDNESS).requiresCorrectToolForDrops().lightLevel(state -> light)
			.sound(SoundType.AMETHYST);
	}

	private static BlockBehaviour.Properties moss(MapColor color, SoundType sound, int light) {
		return BlockBehaviour.Properties.of().mapColor(color).strength(MOSS_HARDNESS).sound(sound).pushReaction(PushReaction.POPPED)
			.lightLevel(state -> light);
	}

	private static Block ore(String name, Block like, MapColor color, int xpMin, int xpMax, int light) {
		BlockBehaviour.Properties p = copy(like, color).lightLevel(state -> light);
		if (color == MapColor.ICE) {
			p.sound(SoundType.GLASS);
		}
		return block(name, props -> new DropExperienceBlock(UniformInt.of(xpMin, xpMax), props), p, NATURE);
	}

	private static Block plant(String name, int height, Block like, MapColor color, int light) {
		return block(name, p -> new StarlightPlantBlock(height, false, p), BlockBehaviour.Properties.ofFullCopy(like).mapColor(color)
			.lightLevel(state -> light), NATURE);
	}

	private static Block tall(String name, MapColor color, int light) {
		return block(name, DoublePlantBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LARGE_FERN).mapColor(color).lightLevel(state -> light),
			NATURE, DoubleHighBlockItem::new);
	}

	private static Block flower(String name, Holder<MobEffect> stew, MapColor color, int light) {
		return block(name, p -> new FlowerBlock(stew, STEW_SECONDS, p), BlockBehaviour.Properties.ofFullCopy(Blocks.POPPY).mapColor(color)
			.lightLevel(state -> light), NATURE);
	}

	private static ResourceKey<Feature> tree(String name) {
		return ResourceKey.create(Registries.FEATURE, JaymosKingdoms.id("starlight/" + name));
	}

	/** A wood's log, wood and their stripped kinds; returns the log. */
	private static Block woodSet(String name, MapColor bark, MapColor stripped) {
		Block log = block(name + "_log", RotatedPillarBlock::new, wood(bark), BUILDING);
		Block wood = block(name + "_wood", RotatedPillarBlock::new, wood(bark), BUILDING);
		Block strippedLog = block("stripped_" + name + "_log", RotatedPillarBlock::new, wood(stripped), BUILDING);
		Block strippedWood = block("stripped_" + name + "_wood", RotatedPillarBlock::new, wood(stripped), BUILDING);
		STRIPPED.put(log, strippedLog);
		STRIPPED.put(wood, strippedWood);
		LOGS.addAll(List.of(log, wood, strippedLog, strippedWood));
		return log;
	}

	/** A wood's planks and everything made of them: stairs, slab, fence, gate, door, trapdoor, button and pressure plate. */
	private static Block planks(String name, MapColor color) {
		Block planks = block(name + "_planks", Block::new, planks(color), BUILDING);
		PLANKS.add(planks);
		PLANKS.add(block(name + "_stairs", p -> new StairBlock(planks.defaultBlockState(), p), planks(color), BUILDING));
		PLANKS.add(block(name + "_slab", SlabBlock::new, planks(color), BUILDING));
		PLANKS.add(block(name + "_fence", FenceBlock::new, planks(color), BUILDING));
		PLANKS.add(block(name + "_fence_gate", p -> new FenceGateBlock(WoodType.OAK, p), planks(color).forceSolidOn(), BUILDING));
		block(name + "_door", p -> new DoorBlock(BlockSetType.OAK, p), BlockBehaviour.Properties.of().mapColor(color).strength(DOOR_HARDNESS)
			.sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.POPPED), BUILDING, DoubleHighBlockItem::new);
		block(name + "_trapdoor", p -> new TrapDoorBlock(BlockSetType.OAK, p), BlockBehaviour.Properties.of().mapColor(color)
			.strength(DOOR_HARDNESS).sound(SoundType.WOOD).noOcclusion().isValidSpawn(Blocks::never), BUILDING);
		block(name + "_button", p -> new ButtonBlock(BlockSetType.OAK, BUTTON_TICKS, p), BlockBehaviour.Properties.of().noCollision()
			.strength(0.5F).sound(SoundType.WOOD).pushReaction(PushReaction.POPPED), BUILDING);
		block(name + "_pressure_plate", p -> new PressurePlateBlock(BlockSetType.OAK, p), BlockBehaviour.Properties.of().mapColor(color)
			.forceSolidOn().noCollision().strength(0.5F).sound(SoundType.WOOD).pushReaction(PushReaction.POPPED), BUILDING);
		return planks;
	}

	private static BlockBehaviour.Properties planks(MapColor color) {
		return wood(color).strength(2.0F, 3.0F);
	}

	private static Block leaves(String name, Function<BlockBehaviour.Properties, Block> make, MapColor color) {
		Block leaves = block(name, make, leaves(color), NATURE);
		LEAVES.add(leaves);
		return leaves;
	}

	private static Block sapling(String name, ResourceKey<Feature> tree, ResourceKey<Feature> bigTree, MapColor color) {
		return block(name, p -> new StarlightSaplingBlock(tree, bigTree, p), BlockBehaviour.Properties.of().mapColor(color).noCollision()
			.randomTicks().instabreak().sound(SoundType.GRASS).pushReaction(PushReaction.POPPED), NATURE);
	}

	private static ResourceKey<Block> key(String name) {
		return ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
	}

	private static BlockBehaviour.Properties props(String name) {
		return BlockBehaviour.Properties.of().setId(key(name));
	}

	/** A fresh set of properties each time (they are changed in place). */
	private static BlockBehaviour.Properties stone(MapColor color, float hardness, float blast) {
		return BlockBehaviour.Properties.of().mapColor(color).strength(hardness, blast).requiresCorrectToolForDrops().sound(SoundType.STONE);
	}

	private static BlockBehaviour.Properties leaves(MapColor color) {
		return BlockBehaviour.Properties.of().mapColor(color).strength(0.2F).randomTicks().sound(SoundType.GRASS).noOcclusion()
			.isValidSpawn(Blocks::never).isSuffocating(Blocks::never).isRedstoneConductor(Blocks::never);
	}

	private static BlockBehaviour.Properties copy(Block of, MapColor color) {
		return BlockBehaviour.Properties.ofFullCopy(of).mapColor(color);
	}

	/** A stone block with its slab, stairs and wall ({@code <prefix>_slab}, ...), all with the same properties. */
	private static Block stoneSet(String name, String prefix, BlockBehaviour.Properties properties) {
		Block base = block(name, Block::new, properties, BUILDING);
		shapes(base, prefix);
		return base;
	}

	/** A block's slab, stairs and wall ({@code <prefix>_slab}, ...), with its properties. */
	private static void shapes(Block base, String prefix) {
		block(prefix + "_slab", SlabBlock::new, BlockBehaviour.Properties.ofFullCopy(base), BUILDING);
		block(prefix + "_stairs", p -> new StairBlock(base.defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(base), BUILDING);
		block(prefix + "_wall", WallBlock::new, BlockBehaviour.Properties.ofFullCopy(base).forceSolidOn(), BUILDING);
	}

	private static BlockBehaviour.Properties wood(MapColor color) {
		return BlockBehaviour.Properties.of().mapColor(color).strength(2.0F).sound(SoundType.WOOD);
	}

	private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties,
		List<Item> tab) {
		return block(name, make, properties, tab, BlockItem::new);
	}

	private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties,
		List<Item> tab, BiFunction<Block, Item.Properties, Item> item) {
		B block = Registry.register(BuiltInRegistries.BLOCK, key(name), make.apply(properties.setId(key(name))));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		tab.add(Registry.register(BuiltInRegistries.ITEM, itemKey, item.apply(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix())));
		return block;
	}

	private static Item item(String name, Function<Item.Properties, Item> make, List<Item> tab) {
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		Item item = Registry.register(BuiltInRegistries.ITEM, itemKey, make.apply(new Item.Properties().setId(itemKey)));
		if (tab != null) {
			tab.add(item);
		}
		return item;
	}
}
