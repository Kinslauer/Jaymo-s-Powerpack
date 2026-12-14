package com.jaymoskingdoms;

import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

/**
 * Hearthstead: Biome Villages (CobraCanaria8; all rights reserved, its page allows modpacks; linked, never edited,
 * nothing of it copied). Its hundred-odd furniture blocks are decoration only, with no use of their own; Kingdoms gives
 * them one ({@link HearthFurniture}, {@link Interiors}) by their ids. Everything here reads blocks by id, so without the
 * mod nothing matches and nothing is placed.
 */
public final class Hearthstead {
	public static final String MOD = "hearthstead";
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);

	/** Its stoves: a pot on a hob, a bread oven, a fireplace (a home cook's stove, {@link Meals#stove}; a cook's, {@link WorkScenes#isStove}). */
	public static final TagKey<Block> STOVES = TagKey.create(Registries.BLOCK, JaymosKingdoms.id("hearth_stoves"));

	/** Its seats and how high up the block one sits (blocks). */
	static final Map<String, Double> SEATS = Map.ofEntries(
		Map.entry("oak_chair", 0.5), Map.entry("spruce_chair", 0.5), Map.entry("dark_oak_chair", 0.5), Map.entry("birch_chair", 0.5),
		Map.entry("oak_stool", 0.62), Map.entry("spruce_stool", 0.62), Map.entry("dark_oak_stool", 0.62), Map.entry("birch_stool", 0.62),
		Map.entry("oak_bench", 0.56), Map.entry("spruce_bench", 0.56), Map.entry("dark_oak_bench", 0.56), Map.entry("birch_bench", 0.56),
		Map.entry("armchair", 0.45), Map.entry("rocking_chair", 0.5), Map.entry("hay_seat", 0.47), Map.entry("log_bench", 0.5),
		Map.entry("garden_bench", 0.56));

	/** Its tables (a meal is eaten at one; chairs face one). */
	static final java.util.Set<String> TABLES = java.util.Set.of("oak_table", "spruce_table", "dark_oak_table", "birch_table", "round_table",
		"dining_set", "stump_table", "chess_table");

	/** Its chests by another name: what each holds (rows of nine). */
	static final Map<String, Integer> STORAGE = Map.of("wardrobe", 3, "dresser", 2, "storage_trunk", 3, "cupboard", 2, "pantry_shelf", 2);

	private Hearthstead() {
	}

	/** Its furniture's name ({@code oak_chair}) if {@code state} is one of its blocks, else null. */
	static @Nullable String name(BlockState state) {
		if (!LOADED) {
			return null;
		}
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return id.getNamespace().equals(MOD) ? id.getPath() : null;
	}

	/** Whether {@code state} is its block called {@code name}. */
	static boolean is(BlockState state, String name) {
		return name.equals(name(state));
	}

	/** How far up from its bottom layer one of its ruins' ground is: the first air above the grass (or sand, podzol...). */
	static final int RUIN_GROUND = 4;

	/**
	 * How far up its piece {@code template} has its ground, or 0 to leave the game's own (1: the bottom layer).
	 * Its ruins ({@code hearthstead:<style>/ruins/<house>}, all 57, standing alone with no street) stand on three layers of
	 * foundation under their yard's ground layer, so with the game's own 1 they were set with the foundation on the
	 * ground and the yard a slab two or three blocks up (Andy, 2026-12-13: "this platform is raised above the ground,
	 * it should be embedded"). With 4 the foundation is in the earth, the yard is the ground, and the land round it is
	 * smoothed to the yard.
	 */
	public static int groundLevelDelta(Identifier template) {
		return template.getNamespace().equals(MOD) && template.getPath().contains("/ruins/") ? RUIN_GROUND : 0;
	}

	/** Its block called {@code name}, if it's here. */
	static Optional<Block> block(String name) {
		return LOADED ? BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(MOD, name)) : Optional.empty();
	}

	/**
	 * {@code block}'s default state turned to face {@code facing}, if it turns (its furniture faces the way you look at
	 * it: a cupboard's back is to the wall it stands against).
	 */
	@SuppressWarnings("unchecked")
	static BlockState facing(Block block, Direction facing) {
		BlockState state = block.defaultBlockState();
		Property<?> p = block.getStateDefinition().getProperty("facing");
		if (p instanceof EnumProperty<?> e && e.getValueClass() == Direction.class && ((EnumProperty<Direction>) e).getPossibleValues().contains(facing)) {
			return state.setValue((EnumProperty<Direction>) e, facing);
		}
		return state;
	}

	/** Sets its block {@code name} at {@code pos} facing {@code facing}; false without the mod or that block. */
	static boolean place(ServerLevel level, BlockPos pos, String name, Direction facing) {
		Optional<Block> b = block(name);
		if (b.isEmpty()) {
			return false;
		}
		level.setBlock(pos, facing(b.get(), facing), Block.UPDATE_ALL);
		return true;
	}

	/** Which way {@code state} faces, or north if it doesn't turn. */
	static Direction facingOf(BlockState state) {
		Property<?> p = state.getBlock().getStateDefinition().getProperty("facing");
		if (p != null && state.getValue(p) instanceof Direction d) {
			return d;
		}
		return Direction.NORTH;
	}
}
