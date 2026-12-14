package com.jaymoskingdoms.starlight;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.util.ColorRGBA;
import net.minecraft.world.level.block.RotatedPillarBlock;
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
 * <li>Its biomes so far: the Starlight Forest, the Dense Forest of coloured lunar trees, the Umbral Plains, the Starlit Sea
 * and the grim and warm shores, laid out on upstream's climate map, each at its own height.</li>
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
	/** The lunar tree a sapling grows (written by the gen script). */
	public static final ResourceKey<Feature> LUNAR_TREE = ResourceKey.create(Registries.FEATURE, JaymosKingdoms.id("starlight/lunar"));

	public static Block GRIMSTONE, COBBLED_GRIMSTONE, VOIDSTONE, COBBLED_VOIDSTONE, CHISELED_VOIDSTONE;
	public static Block NIGHTFALL_DIRT, NIGHTFALL_GRASS_BLOCK;
	public static Block LUNAR_LOG, LUNAR_WOOD, STRIPPED_LUNAR_LOG, STRIPPED_LUNAR_WOOD, LUNAR_PLANKS, LUNAR_LEAVES, LUNAR_SAPLING;
	public static Block CYAN_LUNAR_LEAVES, PURPLE_LUNAR_LEAVES;
	public static Block TWILIGHT_SAND, TWILIGHT_SANDSTONE, CUT_TWILIGHT_SANDSTONE, CHISELED_TWILIGHT_SANDSTONE;
	public static Block DUSTED_GRAVEL, MOSSY_DUSTED_GRAVEL, GLOWING_MOSSY_DUSTED_GRAVEL, DUSTED_BRICKS;
	public static Block STARLIGHT_PORTAL;
	public static Item ORB_OF_PROPHECY, BLUE_STARLIGHT_CRYSTAL_SHARD, DUSTED_SHARD;
	/** The falling dust's colour of twilight sand and dusted gravel (upstream's). */
	static final int TWILIGHT_SAND_DUST = 0x907E9B, DUSTED_GRAVEL_DUST = 0x53415E;
	/** Glowing mossy dusted gravel's light. */
	static final int GLOWING_MOSS_LIGHT = 15;

	private static final List<Item> BUILDING = new ArrayList<>(), NATURE = new ArrayList<>();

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

		LUNAR_LOG = block("lunar_log", RotatedPillarBlock::new, wood(MapColor.COLOR_PURPLE), BUILDING);
		LUNAR_WOOD = block("lunar_wood", RotatedPillarBlock::new, wood(MapColor.COLOR_PURPLE), BUILDING);
		STRIPPED_LUNAR_LOG = block("stripped_lunar_log", RotatedPillarBlock::new, wood(MapColor.COLOR_PURPLE), BUILDING);
		STRIPPED_LUNAR_WOOD = block("stripped_lunar_wood", RotatedPillarBlock::new, wood(MapColor.COLOR_PURPLE), BUILDING);
		LUNAR_PLANKS = block("lunar_planks", Block::new, wood(MapColor.COLOR_PURPLE).strength(2.0F, 3.0F), BUILDING);
		LUNAR_LEAVES = block("lunar_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), leaves(MapColor.COLOR_PURPLE), NATURE);
		CYAN_LUNAR_LEAVES = block("cyan_lunar_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), leaves(MapColor.COLOR_CYAN), NATURE);
		PURPLE_LUNAR_LEAVES = block("purple_lunar_leaves", p -> new TintedParticleLeavesBlock(LEAF_PARTICLES, p), leaves(MapColor.COLOR_PURPLE), NATURE);
		LUNAR_SAPLING = block("lunar_sapling", p -> new StarlightSaplingBlock(LUNAR_TREE, p), BlockBehaviour.Properties.of()
			.mapColor(MapColor.PLANT).noCollision().randomTicks().instabreak().sound(SoundType.GRASS).pushReaction(PushReaction.POPPED), NATURE);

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

		// the portal has no item: it is lit, not placed
		STARLIGHT_PORTAL = Registry.register(BuiltInRegistries.BLOCK, key("starlight_portal"), new StarlightPortalBlock(props("starlight_portal")
			.noCollision().strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.GLASS).lightLevel(state -> StarlightPortalBlock.LIGHT)));

		BLUE_STARLIGHT_CRYSTAL_SHARD = item("blue_starlight_crystal_shard", Item::new, BUILDING);
		ORB_OF_PROPHECY = item("orb_of_prophecy", p -> new OrbOfProphecyItem(p.stacksTo(1).rarity(Rarity.UNCOMMON)), null);

		Map<Block, Block> stripped = Map.of(LUNAR_LOG, STRIPPED_LUNAR_LOG, LUNAR_WOOD, STRIPPED_LUNAR_WOOD);
		// an axe strips a lunar log or wood (vanilla's stripping only knows vanilla logs)
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			Block to = stripped.get(state.getBlock());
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
		for (Block log : List.of(LUNAR_LOG, LUNAR_WOOD, STRIPPED_LUNAR_LOG, STRIPPED_LUNAR_WOOD)) {
			flames.add(log, LOG_BURN, LOG_SPREAD);
		}
		flames.add(LUNAR_PLANKS, PLANK_BURN, PLANK_SPREAD);
		for (Block leaves : List.of(LUNAR_LEAVES, CYAN_LUNAR_LEAVES, PURPLE_LUNAR_LEAVES)) {
			flames.add(leaves, LEAF_BURN, LEAF_SPREAD);
		}

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> BUILDING.forEach(output::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> NATURE.forEach(output::accept));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(ORB_OF_PROPHECY));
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
		B block = Registry.register(BuiltInRegistries.BLOCK, key(name), make.apply(properties.setId(key(name))));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		tab.add(Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix())));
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
