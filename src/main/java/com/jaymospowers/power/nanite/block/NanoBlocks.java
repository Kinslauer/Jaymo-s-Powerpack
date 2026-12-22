package com.jaymospowers.power.nanite.block;

import com.jaymospowers.power.nanite.NaniteBody;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** The mod's blocks (none of them can be picked up or crafted: the world places them for the forms). */
public final class NanoBlocks {
	private NanoBlocks() {
	}

	public static final ResourceKey<Block> NANITE_KEY = ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_block"));
	public static final Block NANITE = Registry.register(
		BuiltInRegistries.BLOCK, NANITE_KEY,
		new NaniteBlock(BlockBehaviour.Properties.of()
			.setId(NANITE_KEY)
			.strength(-1.0F, 3600000.8F)
			.mapColor(MapColor.NONE)
			.noLootTable()
			.noOcclusion()
			.isValidSpawn((state, level, pos, type) -> false)
			.isRedstoneConductor((state, level, pos) -> false)
			.isSuffocating((state, level, pos) -> false)
			.noTerrainParticles()
			.sound(SoundType.METAL)
			.pushReaction(PushReaction.IMMOVEABLE))
	);

	/** Nanite foam, set hard: what a thrown can of Nanite Foam swells into (see com.jaymospowers.power.nanite.gadget.NaniteFoam). */
	public static final ResourceKey<Block> NANITE_FOAM_KEY = ResourceKey.create(Registries.BLOCK,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_foam"));
	public static final Block NANITE_FOAM = Registry.register(
		BuiltInRegistries.BLOCK, NANITE_FOAM_KEY,
		new com.jaymospowers.power.nanite.gadget.NaniteFoamBlock(BlockBehaviour.Properties.of()
			.setId(NANITE_FOAM_KEY)
			.strength(0.3F)
			.mapColor(MapColor.TERRACOTTA_WHITE)
			.noLootTable()
			.isValidSpawn((state, level, pos, type) -> false)
			.sound(SoundType.SPONGE)
			.pushReaction(PushReaction.POPPED))
	);

	/** A Nanite Cocoon: a dead player's things, closed up by their nanites (see com.jaymospowers.power.nanite.server.CocoonServer). */
	public static final ResourceKey<Block> NANITE_COCOON_KEY = ResourceKey.create(Registries.BLOCK,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_cocoon"));
	public static final Block NANITE_COCOON = Registry.register(
		BuiltInRegistries.BLOCK, NANITE_COCOON_KEY,
		new NaniteCocoonBlock(BlockBehaviour.Properties.of()
			.setId(NANITE_COCOON_KEY)
			.strength(-1.0F, 3600000.8F)
			.mapColor(MapColor.COLOR_PURPLE)
			.noLootTable()
			.noOcclusion()
			.lightLevel(state -> 6)
			.isValidSpawn((state, level, pos, type) -> false)
			.isRedstoneConductor((state, level, pos) -> false)
			.sound(SoundType.METAL)
			.pushReaction(PushReaction.IMMOVEABLE))
	);
	public static final BlockEntityType<NaniteCocoonBlockEntity> NANITE_COCOON_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_cocoon"),
		new BlockEntityType<>(NaniteCocoonBlockEntity::new, Set.of(NANITE_COCOON)));

	public static void init() {
		// the field above registers itself when this class loads
	}
}
