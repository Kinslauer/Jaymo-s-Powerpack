package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NaniteBody;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * What a nanite nest is made of (see NaniteNest; Nanotech Body's Bloom blocks, without its biome): the heart, the Lattice of
 * its spire, the Bloom Moss that creeps out from it, and the Cube Blooms that come up on the moss. The heart can't be mined
 * or picked up; the rest can be taken home. With them, what can be made from what its creatures leave (Shard Glass, the Moss Trap,
 * the Sentry Eye) and the lattice tree a seedling grows into: none of those come into the world on their own.
 */
public final class NestBlocks {
	private NestBlocks() {
	}

	/** The nest's heart (see NestHeartBlock). */
	public static final Block HEART = block("nest_heart", NestHeartBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.AMETHYST)
		.lightLevel(state -> 9 - 3 * state.getValue(NestHeartBlock.FROST)).noOcclusion().pushReaction(PushReaction.IMMOVEABLE)
		.isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
		.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos, box) -> false));

	/** A frame of cubes round a pane of glass, glowing softly. */
	public static final Block LATTICE = block("lattice", LatticeBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(0.8F).sound(SoundType.GLASS).lightLevel(state -> state.getValue(LatticeBlock.CHARGED) ? 12 : 6).noOcclusion()
		.isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
		.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos, box) -> false));

	/** Its ground: moss of tiny cubes, a few of them lit. */
	public static final Block BLOOM_MOSS = block("bloom_moss", Block::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(0.6F).sound(SoundType.MOSS));

	/** Its flower: a little cluster of glowing cubes on a stem (in a stew: night vision). */
	public static final Block CUBE_BLOOM = block("cube_bloom", properties -> new FlowerBlock(MobEffects.NIGHT_VISION, 5.0F, properties),
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).noCollision().instabreak().sound(SoundType.GRASS)
			.lightLevel(state -> 4).offsetType(BlockBehaviour.OffsetType.XZ).pushReaction(PushReaction.POPPED));

	public static final Block POTTED_CUBE_BLOOM = block("potted_cube_bloom", properties -> new FlowerPotBlock(CUBE_BLOOM, properties),
		pot().lightLevel(state -> 4));

	// ---- a lattice tree: only ever from a seedling someone planted ----

	/** What a seedling grows into (data/jaymosnanites/worldgen/feature/lattice_tree.json, see LatticeTreeFeature). */
	public static final ResourceKey<Feature> LATTICE_TREE = ResourceKey.create(Registries.FEATURE, id("lattice_tree"));

	/** Its leaves: clusters of little glowing cubes. */
	public static final Block GLIMLEAF = block("glimleaf", GlimleafBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(0.2F).randomTicks().sound(SoundType.AZALEA_LEAVES).lightLevel(state -> 7).noOcclusion()
		.isValidSpawn((state, level, pos, type) -> type == EntityTypes.OCELOT || type == EntityTypes.PARROT)
		.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos, box) -> false).ignitedByLava()
		.pushReaction(PushReaction.POPPED).isRedstoneConductor((state, level, pos) -> false));

	/** Grows into a lattice tree. A nest's heart leaves one or two when it freezes; the rest come out of glimleaf. */
	public static final Block LATTICE_SEEDLING = block("lattice_seedling", properties -> new SaplingBlock(new TreeGrower("jaymosnanites_lattice",
			WeightedList.<ResourceKey<Feature>>of(List.of(new Weighted<>(LATTICE_TREE, 1))), WeightedList.<ResourceKey<Feature>>of(),
			WeightedList.<ResourceKey<Feature>>of(), LATTICE_TREE), properties),
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).noCollision().randomTicks().instabreak().sound(SoundType.GRASS)
			.lightLevel(state -> 3).pushReaction(PushReaction.POPPED));

	public static final Block POTTED_LATTICE_SEEDLING = block("potted_lattice_seedling", properties -> new FlowerPotBlock(LATTICE_SEEDLING, properties),
		pot().lightLevel(state -> 3));

	// ---- made from what its creatures leave ----

	/** Looks just like Bloom Moss, until something steps on it (see MossTrapBlock). */
	public static final Block MOSS_TRAP = block("moss_trap", MossTrapBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(0.6F).sound(SoundType.MOSS));

	/** Watches the way its lens faces; a redstone signal while it sees something (see SentryEyeBlock). */
	public static final Block SENTRY_EYE = block("sentry_eye", SentryEyeBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_GRAY).strength(3.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
		.lightLevel(state -> state.getValue(SentryEyeBlock.POWERED) ? 4 : 0));

	/** Violet glass made with a Shardling Crystal, glowing softly (light 6), and its pane; both drop themselves, like tinted glass. */
	public static final Block SHARD_GLASS = block("shard_glass", TransparentBlock::new, glass());
	public static final Block SHARD_GLASS_PANE = block("shard_glass_pane", IronBarsBlock::new, glass());

	// ---- its gentle creatures' ----

	/** A glimmer in a jar: hangs or stands like a lantern; open it (an empty hand) to let it go. */
	public static final Block GLIMMER_JAR = block("glimmer_jar", GlimmerJarBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).forceSolidOn().strength(0.6F).sound(SoundType.GLASS).lightLevel(state -> 12).noOcclusion()
		.pushReaction(PushReaction.POPPED));

	/** A crate of nanite steel that tamed Tumblers call home (see CubeCacheBlock). */
	public static final Block CUBE_CACHE = block("cube_cache", CubeCacheBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_GRAY).strength(2.5F, 6.0F).sound(SoundType.METAL));
	public static final BlockEntityType<CubeCacheBlockEntity> CUBE_CACHE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("cube_cache"),
		new BlockEntityType<>(CubeCacheBlockEntity::new, Set.of(CUBE_CACHE)));

	public static final Item LATTICE_ITEM = item(LATTICE);
	public static final Item BLOOM_MOSS_ITEM = item(BLOOM_MOSS);
	public static final Item CUBE_BLOOM_ITEM = item(CUBE_BLOOM);
	public static final Item GLIMLEAF_ITEM = item(GLIMLEAF);
	public static final Item LATTICE_SEEDLING_ITEM = item(LATTICE_SEEDLING);
	public static final Item MOSS_TRAP_ITEM = item(MOSS_TRAP, Rarity.UNCOMMON);
	public static final Item SENTRY_EYE_ITEM = item(SENTRY_EYE, Rarity.UNCOMMON);
	public static final Item GLIMMER_JAR_ITEM = item(GLIMMER_JAR, Rarity.UNCOMMON);
	public static final Item CUBE_CACHE_ITEM = plain("cube_cache", properties -> new CubeCacheItem(CUBE_CACHE, properties.useBlockDescriptionPrefix()), Rarity.COMMON);
	public static final Item SHARD_GLASS_ITEM = item(SHARD_GLASS);
	public static final Item SHARD_GLASS_PANE_ITEM = item(SHARD_GLASS_PANE);
	/** What a Shardling leaves now and then: a crystal of its shards (Shard Glass and Shard Arrows). */
	public static final Item SHARDLING_CRYSTAL = plain("shardling_crystal", Item::new, Rarity.COMMON);
	/** What a Lurker leaves now and then: its jaw, teeth and all (a Moss Trap's makings). */
	public static final Item LURKER_JAW = plain("lurker_jaw", Item::new, Rarity.COMMON);
	/** What a Sentry leaves now and then: its lens (a Sentry Eye's makings). */
	public static final Item SENTRY_LENS = plain("sentry_lens", Item::new, Rarity.COMMON);
	/** They burst into five shards on whatever they hit (see ShardArrow). */
	public static final Item SHARD_ARROW = plain("shard_arrow", ShardArrowItem::new, Rarity.UNCOMMON);

	private static Identifier id(final String name) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name);
	}

	/** (Blocks.flowerPotProperties, which the game keeps to itself.) */
	private static BlockBehaviour.Properties pot() {
		return BlockBehaviour.Properties.of().instabreak().noOcclusion().pushReaction(PushReaction.POPPED);
	}

	/** The game's glass, violet and glowing softly. */
	private static BlockBehaviour.Properties glass() {
		return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).instrument(NoteBlockInstrument.HAT).strength(0.3F).sound(SoundType.GLASS)
			.lightLevel(state -> 6).noOcclusion().isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
			.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos, box) -> false);
	}

	private static Item plain(final String name, final Function<Item.Properties, Item> make, final Rarity rarity) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key).rarity(rarity)));
	}

	private static Block block(final String name, final Function<BlockBehaviour.Properties, Block> make, final BlockBehaviour.Properties properties) {
		final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static Item item(final Block block) {
		return item(block, Rarity.COMMON);
	}

	private static Item item(final Block block, final Rarity rarity) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix().rarity(rarity)));
	}

	static void init() {
		// (the fields above register themselves when this class loads)
		Registry.register(BuiltInRegistries.FEATURE_TYPE, id("lattice_tree"), LatticeTreeFeature.CODEC);
		DispenserBlock.registerProjectileBehavior(SHARD_ARROW);
		LatticeStorms.init();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(BLOOM_MOSS_ITEM);
			output.accept(LATTICE_ITEM);
			output.accept(CUBE_BLOOM_ITEM);
			output.accept(GLIMLEAF_ITEM);
			output.accept(LATTICE_SEEDLING_ITEM);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(SHARDLING_CRYSTAL);
			output.accept(LURKER_JAW);
			output.accept(SENTRY_LENS);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COLORED_BLOCKS).register(output -> {
			output.accept(SHARD_GLASS_ITEM);
			output.accept(SHARD_GLASS_PANE_ITEM);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(SHARD_ARROW));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(CUBE_CACHE_ITEM);
			for (GlimmerJarBlock.Color color : GlimmerJarBlock.Color.values()) {
				output.accept(GlimmerJarBlock.jar(color));
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(output -> {
			output.accept(SENTRY_EYE_ITEM);
			output.accept(MOSS_TRAP_ITEM);
		});
	}
}
