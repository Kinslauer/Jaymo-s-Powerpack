package com.jaymoskingdoms.deeptowns;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Scout;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

/**
 * The deep towns: The Ancient Towns' three underground towns (by Shinnyx, mod id {@value #MOD}, its structures under
 * {@value #NAMESPACE}; all rights reserved, shipped unchanged in the pack with credit, never edited). Andy's picks t1-t7
 * (2026-12-16) make them the first delvers' towns (Lore, waiting on Andy: the Anvil-Father's first delvers, forebears of
 * the Stoneborn) and tie them into our world through this compat class:
 * <ul>
 * <li><b>Where</b> ({@code PlacementReasons}, tag {@code #jaymoskingdoms:deep_towns}): only under land, never under a
 * town, a graveyard or an old city, and about one every 48 chunks instead of 30.</li>
 * <li><b>What's in the chests</b> ({@link DeepTownLoot}): no enchanted golden apples or Mending, the emeralds kept as the
 * old money, and our relics, old arms, pattern scrolls and patron books beside them (Jaymo's Powers swaps the diamond gear).</li>
 * <li><b>Who lives there</b> ({@link DeepTownDwellers}): the deepslate town's dead, and its ruler asleep under its
 * middle ({@code oldage/DeepTombs}); diggers and goblin scouts in the dripstone town; the delvers' descendants keeping
 * stalls in the lush town ({@code oldage/RuinFolk}).</li>
 * <li><b>How they're found</b>: shaft miners talk of breaking into old streets ({@link #hint}), the descendants sell maps to
 * the next deep town ({@link #map}), and the journal writes each one down with its film the first time (JournalLog,
 * PlaceIntros, as any place).</li>
 * </ul>
 */
public final class DeepTowns {
	public static final String MOD = "mr_the_ancienttowns", NAMESPACE = "the_ancients";
	/** Whether The Ancient Towns is loaded. */
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);
	/** The deep towns. */
	public static final TagKey<Structure> TOWNS = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("deep_towns"));

	/** How far a shaft miner's rumour, and a descendant's map, look for a deep town (rings of the towns' spacing, ~30 chunks). */
	static final int HINT_RINGS = 3, MAP_RINGS = 4;
	/** How many lines each rumour has (lang {@code rumour.jaymoskingdoms.deep_town.<n>}). */
	static final int HINT_LINES = 4;

	/** The three towns, by their structure's path. */
	public enum Kind {
		DEEPSLATE("deepslate_town"), DRIPSTONE("dripstone_town"), LUSH("lush_town");

		final String path;

		Kind(String path) {
			this.path = path;
		}
	}

	/** On a level: the one map each lush town's stall sells ("town chunk>target"), by map id. Saved. */
	static final AttachmentType<Map<String, Integer>> MAPS = AttachmentRegistry.create(JaymosKingdoms.id("deep_town_maps"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	/** The next deep town each town's map leads to (its start chunk → place; null: none near). */
	private static final Map<Long, BlockPos> MAPPED = new HashMap<>();

	private DeepTowns() {
	}

	public static void register() {
		JaymosKingdoms.LOGGER.debug("deep town attachments: {}", MAPS);
		if (!LOADED) {
			return;
		}
		DeepTownLoot.register();
		DeepTownDwellers.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MAPPED.clear());
	}

	/** The deep town with a piece at {@code pos}, or an invalid start (also when its chunks aren't loaded). */
	public static StructureStart at(ServerLevel level, BlockPos pos) {
		return LOADED ? Loaded.structureWithPieceAt(level, pos, h -> h.is(TOWNS)) : StructureStart.INVALID_START;
	}

	/** Which town {@code start} is, or null if it isn't one. */
	public static @Nullable Kind kind(ServerLevel level, StructureStart start) {
		if (!start.isValid()) {
			return null;
		}
		Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
		if (id == null || !NAMESPACE.equals(id.getNamespace())) {
			return null;
		}
		for (Kind k : Kind.values()) {
			if (k.path.equals(id.getPath())) {
				return k;
			}
		}
		return null;
	}

	/**
	 * Whether a deep town reaches the chunk {@code at} is in, at any depth (a troll's cave isn't dug over one,
	 * {@code TrollHolds}). Read from loaded chunks only.
	 */
	public static boolean over(ServerLevel level, BlockPos at) {
		if (!LOADED) {
			return false;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		return !Loaded.startsForStructure(level, at.getX() >> 4, at.getZ() >> 4, s -> registry.wrapAsHolder(s).is(TOWNS)).isEmpty();
	}

	/**
	 * (Andy's pick t7) What a miner who works the shafts says of the deep town nearest {@code teller}: they broke into
	 * old streets down there, roughly where. Null when none is near, or {@code teller} isn't a miner. {@code found[0]}
	 * gets the town's place.
	 */
	public static @Nullable Component hint(ServerLevel level, Entity teller, BlockPos[] found) {
		if (!LOADED || !miner(teller)) {
			return null;
		}
		BlockPos at = Scout.nearest(level, TOWNS, teller.blockPosition(), HINT_RINGS);
		if (at == null) {
			return null;
		}
		found[0] = at;
		return Component.translatable("rumour.jaymoskingdoms.deep_town." + level.getRandom().nextInt(HINT_LINES),
			com.jaymoskingdoms.Rumours.words(teller.position(), at));
	}

	/** Whether {@code e} digs for a living: a settlement's miner, one it sent down a shaft, or a shaft's own ({@code mineshafts/ShaftFolk}). */
	public static boolean miner(Entity e) {
		return e instanceof net.minecraft.world.entity.npc.villager.Villager v && v.getVillagerData().profession().value() == com.jaymoskingdoms.Professions.MINER;
	}

	/**
	 * (Andy's pick t7) The map a lush town's keeper ({@code RuinFolk}) sells: to the next deep town from theirs, the same
	 * saved map each time for each town and its target. Empty when none is near enough.
	 */
	public static ItemStack map(ServerLevel level, Entity keeper) {
		StructureStart here = at(level, keeper.blockPosition());
		long key = here.isValid() ? here.getChunkPos().pack() : keeper.blockPosition().asLong();
		BlockPos found = MAPPED.get(key);
		if (found == null && !MAPPED.containsKey(key)) {
			found = next(level, keeper.blockPosition(), here);
			MAPPED.put(key, found);
		}
		if (found == null) {
			return ItemStack.EMPTY;
		}
		String pair = key + ">" + found.asLong();
		Map<String, Integer> maps = level.getAttachedOrElse(MAPS, Map.<String, Integer>of());
		Integer id = maps.get(pair);
		ItemStack map;
		if (id != null && level.getMapData(new MapId(id)) != null) {
			map = new ItemStack(Items.FILLED_MAP);
			map.set(DataComponents.MAP_ID, new MapId(id));
		} else {
			map = MapItem.create(level, found.getX(), found.getZ(), (byte) 2, true, true);
			MapItem.renderBiomePreviewMap(level, map);
			MapId made = map.get(DataComponents.MAP_ID);
			if (made != null) {
				Map<String, Integer> next = new HashMap<>(maps);
				next.put(pair, made.id());
				level.setAttached(MAPS, next);
			}
		}
		MapItemSavedData.addTargetDecoration(map, found, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.ITEM_NAME, Component.translatable("filled_map.jaymoskingdoms.deep_town"));
		return map;
	}

	/**
	 * The nearest deep town to {@code from} (its start chunk, at no particular height), or null: of one kind only when
	 * {@code kind} names one ("deepslate", "dripstone", "lush"), else any.
	 */
	public static @Nullable BlockPos nearest(ServerLevel level, BlockPos from, @Nullable String kind) {
		if (!LOADED) {
			return null;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		var towns = registry.get(TOWNS);
		if (towns.isEmpty()) {
			return null;
		}
		net.minecraft.core.HolderSet<Structure> wanted = towns.get();
		if (kind != null && !kind.isEmpty()) {
			var one = registry.get(Identifier.fromNamespaceAndPath(NAMESPACE, kind + "_town"));
			if (one.isEmpty()) {
				return null;
			}
			wanted = net.minecraft.core.HolderSet.direct(one.get());
		}
		var found = Scout.find(level, wanted, from, MAP_RINGS, chunk -> false);
		return found == null ? null : found.getFirst();
	}

	/**
	 * Open floor inside the deep town whose start chunk is at {@code at} (a tale's place), down in its streets rather than
	 * on the ground over it: in its middle piece if there's room, else any. Null while its chunks aren't loaded or it has none.
	 */
	public static @Nullable BlockPos floorAt(ServerLevel level, BlockPos at) {
		if (!LOADED) {
			return null;
		}
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (StructureStart start : Loaded.startsForStructure(level, at.getX() >> 4, at.getZ() >> 4, s -> registry.wrapAsHolder(s).is(TOWNS))) {
			BlockPos spot = DeepTownDwellers.floorIn(level, start);
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

		/** The nearest deep town to {@code from} that isn't {@code here} (the keeper's own), or null. */
	private static @Nullable BlockPos next(ServerLevel level, BlockPos from, StructureStart here) {
		var towns = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(TOWNS);
		if (towns.isEmpty()) {
			return null;
		}
		net.minecraft.world.level.ChunkPos own = here.isValid() ? here.getChunkPos() : null;
		var found = Scout.find(level, towns.get(), from, MAP_RINGS, chunk -> chunk.equals(own));
		return found == null ? null : found.getFirst();
	}
}
