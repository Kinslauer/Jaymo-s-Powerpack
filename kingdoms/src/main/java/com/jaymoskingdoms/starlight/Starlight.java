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
import net.minecraft.world.level.block.ButtonBlock;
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
 * <li>Its woods: lunar, northland and scarlet, each with the full set of wooden blocks.</li>
 * <li>Its ground plants: grasses, bushes and flowers, many of them glowing, and the moonlight bush that bears lunar berries.</li>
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
	/** The lunar tree a sapling grows (written by the gen script). */
	public static final ResourceKey<Feature> LUNAR_TREE = tree("lunar"), NORTHLAND_TREE = tree("northland"), SCARLET_TREE = tree("scarlet");
	/** Ticks a wooden button stays pressed, and how hard doors and trapdoors are, as vanilla's oak. */
	static final int BUTTON_TICKS = 30;
	static final float DOOR_HARDNESS = 3.0F;

	public static Block GRIMSTONE, COBBLED_GRIMSTONE, VOIDSTONE, COBBLED_VOIDSTONE, CHISELED_VOIDSTONE;
	public static Block NIGHTFALL_DIRT, NIGHTFALL_GRASS_BLOCK;
	public static Block LUNAR_LOG, LUNAR_WOOD, STRIPPED_LUNAR_LOG, STRIPPED_LUNAR_WOOD, LUNAR_PLANKS, LUNAR_LEAVES, LUNAR_SAPLING;
	public static Block CYAN_LUNAR_LEAVES, PURPLE_LUNAR_LEAVES;
	public static Block NORTHLAND_LOG, NORTHLAND_PLANKS, NORTHLAND_LEAVES, NORTHLAND_SAPLING;
	public static Block SCARLET_LOG, SCARLET_PLANKS, SCARLET_LEAVES, SCARLET_SAPLING;
	public static Block TWILIGHT_SAND, TWILIGHT_SANDSTONE, CUT_TWILIGHT_SANDSTONE, CHISELED_TWILIGHT_SANDSTONE;
	public static Block DUSTED_GRAVEL, MOSSY_DUSTED_GRAVEL, GLOWING_MOSSY_DUSTED_GRAVEL, DUSTED_BRICKS;
	public static Block STARLIGHT_PORTAL;
	public static Block MOONLIGHT_BUSH;
	public static Item ORB_OF_PROPHECY, BLUE_STARLIGHT_CRYSTAL_SHARD, DUSTED_SHARD, LUNAR_BERRIES;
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
	/** Outline height of the taller bushes and grasses, in pixels, as upstream. */
	static final int BUSH_HEIGHT = 13;

	private static final List<Item> BUILDING = new ArrayList<>(), NATURE = new ArrayList<>();
	/** What an axe strips each log and wood to. */
	private static final Map<Block, Block> STRIPPED = new HashMap<>();
	private static final List<Block> LOGS = new ArrayList<>(), PLANKS = new ArrayList<>(), LEAVES = new ArrayList<>();

	private Starlight() {
	}

	public static void register() {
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
		// (upstream's lunar berries also plant its berry vines, which come with the caves)
		LUNAR_BERRIES = item("lunar_berries", p -> new Item(p.food(new FoodProperties.Builder().nutrition(BERRY_NUTRITION)
			.saturationModifier(BERRY_SATURATION).build())), NATURE);
		for (String potted : List.of("crescent_grass", "glowing_crescent_grass", "parasol_grass", "glowing_parasol_grass", "gladespike",
			"vividstalk", "pink_rose", "starlight_torchflower", "whisperbloom", "starlight_flower", "conebloom", "withered_starlight_flower",
			"aureate_flower", "lunar_sapling", "northland_sapling", "scarlet_sapling")) {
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
		block(prefix + "_slab", SlabBlock::new, BlockBehaviour.Properties.ofFullCopy(base), BUILDING);
		block(prefix + "_stairs", p -> new StairBlock(base.defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(base), BUILDING);
		block(prefix + "_wall", WallBlock::new, BlockBehaviour.Properties.ofFullCopy(base).forceSolidOn(), BUILDING);
		return base;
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
