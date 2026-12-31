package com.jaymoskingdoms.creatures;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.monsters.TrollHolds;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Hunter's Road 5, the trolls' side: the three kinds by biome, the rock a troll throws ({@link TrollRock}), the props of a troll
 * hold (a toll sign and a bone pile, {@link TrollPropBlock}), what each kind takes as its toll and gives back
 * ({@code loot_table/gameplay/troll_barter_<kind>.json}), and where trolls are met. The kinds: a rock troll of the hills and
 * mountains, an ice troll of the snows, a forest troll of the woods and swamps (a biome in none of the tags is rock). The holds
 * themselves, which a troll settles where it can take a toll, are {@link TrollHolds}.
 */
public final class Trolls {
	public static EntityType<TrollRock> TROLL_ROCK;
	public static Block TOLL_SIGN, BONE_PILE;
	public static Item TOLL_SIGN_ITEM, BONE_PILE_ITEM;

	/** What a troll will drink (the Kitchen's ale, wines and spirits, and the goblins' mushroom ale), and the strong spirits that are worth more. */
	public static final TagKey<Item> DRINKS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("troll_drinks"));
	public static final TagKey<Item> SPIRITS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("troll_spirits"));
	/** Where they are met, and the biomes of the ice and forest kinds. */
	static final TagKey<Biome> HAS_TROLL = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_troll"));
	static final TagKey<Biome> ICE_LANDS = TagKey.create(Registries.BIOME, JaymosKingdoms.id("troll_ice_lands"));
	static final TagKey<Biome> FOREST_LANDS = TagKey.create(Registries.BIOME, JaymosKingdoms.id("troll_forest_lands"));

	/** How far a player's pointing reaches to show a troll a spot to guard (blocks). */
	static final double POINT_REACH = 24.0;
	/** How wild trolls are met: spawn weight and group size. */
	static final int TROLL_WEIGHT = 3;

	private Trolls() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> rock = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("troll_rock"));
		TROLL_ROCK = Registry.register(BuiltInRegistries.ENTITY_TYPE, rock, EntityType.Builder.<TrollRock>of(TrollRock::new, MobCategory.MISC)
			.sized(0.5F, 0.5F).clientTrackingRange(8).updateInterval(10).build(rock));

		TOLL_SIGN = block("troll_toll_sign", new TrollPropBlock(props("troll_toll_sign").mapColor(MapColor.WOOD).strength(0.8F).sound(SoundType.WOOD)
			.noOcclusion().pushReaction(PushReaction.POPPED), net.minecraft.world.phys.shapes.Shapes.box(0.125, 0.0, 0.125, 0.875, 1.0, 0.875)));
		BONE_PILE = block("troll_bone_pile", new TrollPropBlock(props("troll_bone_pile").mapColor(MapColor.TERRACOTTA_WHITE).strength(0.6F)
			.sound(SoundType.BONE_BLOCK).noOcclusion().pushReaction(PushReaction.POPPED), net.minecraft.world.phys.shapes.Shapes.box(0.0625, 0.0, 0.0625, 0.9375, 0.375, 0.9375)));
		TOLL_SIGN_ITEM = item("troll_toll_sign", TOLL_SIGN);
		BONE_PILE_ITEM = item("troll_bone_pile", BONE_PILE);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(TOLL_SIGN_ITEM);
			output.accept(BONE_PILE_ITEM);
		});

		// (the old swamp-only spawn is now every biome a kind of troll is raised in)
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_TROLL), MobCategory.MONSTER, Creatures.TROLL, TROLL_WEIGHT, 1, 1);
		TrollHolds.register();
	}

	private static BlockBehaviour.Properties props(String name) {
		return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name)));
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name)), block);
	}

	private static Item item(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	/** The kind of troll raised at {@code pos}. */
	public static int kindOf(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		return kindIn(level.getBiome(pos));
	}

	/** The kind of troll raised in {@code biome}. */
	static int kindIn(Holder<Biome> biome) {
		if (biome.is(ICE_LANDS)) {
			return Troll.ICE;
		}
		return biome.is(FOREST_LANDS) ? Troll.FOREST : Troll.ROCK;
	}

	/** What a troll of {@code kind} takes as its toll (the one thing it will trade for). */
	static Item tollOf(int kind) {
		return switch (kind) {
			case Troll.ICE -> Items.AMETHYST_SHARD;
			case Troll.FOREST -> Items.HONEYCOMB;
			default -> Items.RAW_COPPER;
		};
	}

	/** What a troll of {@code kind} gives for its toll. */
	static ResourceKey<LootTable> barterTable(int kind) {
		String id = switch (kind) {
			case Troll.ICE -> "ice";
			case Troll.FOREST -> "forest";
			default -> "rock";
		};
		return ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("gameplay/troll_barter_" + id));
	}

	/** Whether a block is the kind of ground a troll can prise up into a rock: bare stone, earth, sand, gravel, clay or ice, and nothing built. */
	static boolean priable(BlockState state) {
		return !state.isAir() && !state.hasBlockEntity() && (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)
			|| state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(BlockTags.ICE) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.COBBLESTONE)
			|| state.is(Blocks.TUFF) || state.is(Blocks.CALCITE));
	}
}
