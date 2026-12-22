package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NaniteBody;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * What a nanite nest is made of (see NaniteNest; Nanotech Body's Bloom blocks, without its biome): the heart, the Lattice of
 * its spire, the Bloom Moss that creeps out from it, and the Cube Blooms that come up on the moss. The heart can't be mined
 * or picked up; the rest can be taken home.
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
	public static final Block LATTICE = block("lattice", TransparentBlock::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(0.8F).sound(SoundType.GLASS).lightLevel(state -> 6).noOcclusion()
		.isValidSpawn((state, level, pos, type) -> false).isRedstoneConductor((state, level, pos) -> false)
		.isSuffocating((state, level, pos) -> false).isViewBlocking((state, level, pos, box) -> false));

	/** Its ground: moss of tiny cubes, a few of them lit. */
	public static final Block BLOOM_MOSS = block("bloom_moss", Block::new, BlockBehaviour.Properties.of()
		.mapColor(MapColor.COLOR_PURPLE).strength(0.6F).sound(SoundType.MOSS));

	/** Its flower: a little cluster of glowing cubes on a stem (in a stew: night vision). */
	public static final Block CUBE_BLOOM = block("cube_bloom", properties -> new FlowerBlock(MobEffects.NIGHT_VISION, 5.0F, properties),
		BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).noCollision().instabreak().sound(SoundType.GRASS)
			.lightLevel(state -> 4).offsetType(BlockBehaviour.OffsetType.XZ).pushReaction(PushReaction.POPPED));

	public static final Item LATTICE_ITEM = item(LATTICE);
	public static final Item BLOOM_MOSS_ITEM = item(BLOOM_MOSS);
	public static final Item CUBE_BLOOM_ITEM = item(CUBE_BLOOM);

	private static Block block(final String name, final Function<BlockBehaviour.Properties, Block> make, final BlockBehaviour.Properties properties) {
		final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	private static Item item(final Block block) {
		final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	static void init() {
		// (the fields above register themselves when this class loads)
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(BLOOM_MOSS_ITEM);
			output.accept(LATTICE_ITEM);
			output.accept(CUBE_BLOOM_ITEM);
		});
	}
}
