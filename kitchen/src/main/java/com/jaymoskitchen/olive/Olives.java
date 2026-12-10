package com.jaymoskitchen.olive;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;

/**
 * Bronze and Sellswords, k7 (Mythos and Mortals' C1-C3, MIT; its ideas, our own code and art): the olive and what is made
 * of it, the Pillared folk's tree. Lore: the olive grows where the Pillared folk lived; their heirs press it, seal it in
 * painted jars and fire it to oil, and the same jars carry their wine.
 * <ul>
 * <li>The <b>olive tree</b>: a short, gnarled tree with grey-green leaves ({@link OliveLeavesBlock}) that set fruit in summer
 * and ripen it through autumn, picked by hand. Its wood makes a set: logs, planks, stairs, slabs, fences and gates. Wild
 * ones stand here and there on the savanna and the plains; the Pillared ruins and the warm towns have groves.</li>
 * <li>The <b>amphora</b> ({@link AmphoraBlock}): a painted clay jar. Olives go in one at a time, it is sealed with clay, and
 * fired over a flame it turns them to oil; it also holds oil and wine, and keeps what it holds when picked up.</li>
 * <li><b>Olive oil</b> ({@link OliveOilItem}): marinates food, and fuels a lantern (Kingdoms).</li>
 * </ul>
 */
public final class Olives {
	// ===== the knobs ================================================================================================
	/** An olive: bitter off the tree, so little to eat. */
	static final int OLIVE_NUTRITION = 1;
	static final float OLIVE_SATURATION = 0.1F;
	/** Wood's flammability and spread, as vanilla's planks, logs and leaves. */
	static final int PLANKS_BURN = 5, PLANKS_SPREAD = 20, LOG_BURN = 5, LOG_SPREAD = 5, LEAVES_BURN = 30, LEAVES_SPREAD = 60;
	// ================================================================================================================

	/** The olive tree, grown by a sapling and in the wild ({@code worldgen/feature/olive_tree.json}). */
	public static final ResourceKey<Feature> OLIVE_TREE = ResourceKey.create(Registries.FEATURE, JaymosKitchen.id("olive_tree"));

	public static Block OLIVE_LOG, OLIVE_PLANKS, OLIVE_STAIRS, OLIVE_SLAB, OLIVE_FENCE, OLIVE_FENCE_GATE, OLIVE_SAPLING;
	public static OliveLeavesBlock OLIVE_LEAVES;
	public static AmphoraBlock AMPHORA;
	public static BlockEntityType<AmphoraEntity> AMPHORA_ENTITY;
	public static Item OLIVE, OLIVE_OIL, AMPHORA_ITEM;
	/** On a food: marinated in oil (it can't be marinated again). */
	public static DataComponentType<Boolean> MARINATED;
	/** On an amphora's item: what it holds (the jar's own count is the servings) and whether it is sealed. */
	public static DataComponentType<AmphoraEntity.Contents> AMPHORA_CONTENTS;

	private Olives() {
	}

	public static void register() {
		MARINATED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("marinated"),
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
		AMPHORA_CONTENTS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("amphora_contents"),
			DataComponentType.<AmphoraEntity.Contents>builder().persistent(AmphoraEntity.Contents.CODEC)
				.networkSynchronized(AmphoraEntity.Contents.STREAM_CODEC).build());

		OLIVE = item("olive", Item::new, new Item.Properties()
			.food(new FoodProperties.Builder().nutrition(OLIVE_NUTRITION).saturationModifier(OLIVE_SATURATION).build()));
		OLIVE_OIL = item("olive_oil", OliveOilItem::new, new Item.Properties().stacksTo(16));

		BlockBehaviour.Properties wood = BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(2.0F, 3.0F)
			.sound(BlockSoundSets.WOOD).ignitedByLava();
		OLIVE_LOG = block("olive_log", RotatedPillarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GRAY)
			.strength(2.0F).sound(BlockSoundSets.WOOD).ignitedByLava());
		OLIVE_PLANKS = block("olive_planks", Block::new, wood);
		OLIVE_STAIRS = block("olive_stairs", p -> new StairBlock(OLIVE_PLANKS.defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(OLIVE_PLANKS));
		OLIVE_SLAB = block("olive_slab", SlabBlock::new, BlockBehaviour.Properties.ofFullCopy(OLIVE_PLANKS));
		OLIVE_FENCE = block("olive_fence", FenceBlock::new, BlockBehaviour.Properties.ofFullCopy(OLIVE_PLANKS));
		OLIVE_FENCE_GATE = block("olive_fence_gate", p -> new FenceGateBlock(WoodType.OAK, p), BlockBehaviour.Properties.ofFullCopy(OLIVE_PLANKS)
			.forceSolidOn());
		OLIVE_LEAVES = block("olive_leaves", OliveLeavesBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.ACACIA_LEAVES)
			.mapColor(MapColor.TERRACOTTA_GREEN));
		OLIVE_SAPLING = block("olive_sapling", p -> new SaplingBlock(
			new TreeGrower(WeightedList.of(OLIVE_TREE), WeightedList.of(), WeightedList.of(), OLIVE_TREE), p),
			BlockBehaviour.Properties.ofFullCopy(Blocks.ACACIA_SAPLING));
		AMPHORA = block("amphora", AmphoraBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE).strength(0.6F)
			.sound(BlockSoundSets.DECORATED_POT).noOcclusion());
		AMPHORA_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKitchen.id("amphora"),
			new BlockEntityType<>(AmphoraEntity::new, Set.of(AMPHORA)));

		List<Item> woodItems = List.of(blockItem("olive_log", OLIVE_LOG), blockItem("olive_planks", OLIVE_PLANKS),
			blockItem("olive_stairs", OLIVE_STAIRS), blockItem("olive_slab", OLIVE_SLAB), blockItem("olive_fence", OLIVE_FENCE),
			blockItem("olive_fence_gate", OLIVE_FENCE_GATE));
		List<Item> plants = List.of(blockItem("olive_leaves", OLIVE_LEAVES), blockItem("olive_sapling", OLIVE_SAPLING));
		AMPHORA_ITEM = item("amphora", p -> new BlockItem(AMPHORA, p), new Item.Properties().stacksTo(1).useBlockDescriptionPrefix());

		FlammableBlockRegistry fire = FlammableBlockRegistry.getDefaultInstance();
		fire.add(OLIVE_LOG, LOG_BURN, LOG_SPREAD);
		for (Block b : List.of(OLIVE_PLANKS, OLIVE_STAIRS, OLIVE_SLAB, OLIVE_FENCE, OLIVE_FENCE_GATE)) {
			fire.add(b, PLANKS_BURN, PLANKS_SPREAD);
		}
		fire.add(OLIVE_LEAVES, LEAVES_BURN, LEAVES_SPREAD);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> woodItems.forEach(i -> output.accept(new ItemStack(i))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> plants.forEach(i -> output.accept(new ItemStack(i))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(new ItemStack(OLIVE));
			output.accept(new ItemStack(OLIVE_OIL));
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(new ItemStack(AMPHORA_ITEM)));

		Marble.register();

		// the odd wild olive on the warm grasslands, where the Pillared folk lived
		BiomeModifications.addFeature(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU,
				Biomes.MEADOW), GenerationStep.Decoration.VEGETAL_DECORATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("wild_olive_tree")));
	}

	static <T extends Item> T item(String id, Function<Item.Properties, T> make, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
	}

	static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	static Item blockItem(String name, Block block) {
		return item(name, p -> new BlockItem(block, p), new Item.Properties().useBlockDescriptionPrefix());
	}
}
