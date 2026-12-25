package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-18): "Tigers and other predators should spawn in their respective areas (tigers in jungle w other big
 * cats, bears forests etc)". The other mods put them all over: Naturalist's big cats came in deserts, badlands, snowy
 * plains, cherry groves and mountains, Bear Minimum's brown bears on the frozen peaks and ice spikes. Each beast in
 * {@link #RANGES} loses every spawn its own mod gave it and spawns only in its home ({@code jaymoskingdoms:has_<home>}),
 * by the weight and pack size here:
 * <ul>
 * <li><b>The jungle's big cats</b> ({@code has_big_cats}): Naturalist's tiger, which is drawn by where it's born, so the
 * jungles hold tigers, the sparse jungle leopards, the bamboo jungle white tigers and the mangroves black panthers.</li>
 * <li><b>Lions</b> on the savannas ({@code has_lion}), in prides; <b>snow leopards</b> on the snowy slopes, groves and
 * peaks ({@code has_snow_leopard}).</li>
 * <li><b>Brown bears</b> (Naturalist's and Bear Minimum's) in the taiga and the high woods and meadows
 * ({@code has_brown_bear}); <b>black bears</b> (Naturalist's, Bear Minimum's, Cube Animals') in the forests
 * ({@code has_black_bear}).</li>
 * <li>Cube Animals' <b>lynx</b> in the tundra, the forests and the taiga ({@code has_lynx}) and <b>caracal</b> on the
 * savannas, deserts and badlands ({@code has_caracal}). Cube Animals never spawned either in the wild (Andy: "spawn them
 * too"), so they get the ground rules here ({@link #PLACED}). The caracal stalks like the big cats; the lynx stays as it
 * is, hunting rabbits and leaving people be until it's hurt.</li>
 * <li>The <b>golden eagle</b> (Cube Animals') on the bare peaks and the savannas and the <b>bald eagle</b> (Alex's Mobs') on
 * the cold peaks and in the lake woods, few of either: most are at their nests ({@code primal.EagleEyrie}).</li>
 * </ul>
 * A mod that isn't installed is passed over. The removals run after the mods add theirs and after {@code Encounters}
 * takes out Cube Animals' duplicate tiger; ours go in last.
 */
public final class PredatorRanges {
	/** One beast's home: its entity id, the biome tag it lives in, its weight, and how many come together. */
	record Range(String mob, String home, int weight, int min, int max) {
	}

	static final List<Range> RANGES = List.of(
		new Range("naturalist:tiger", "has_big_cats", 6, 1, 1),
		new Range("naturalist:lion", "has_lion", 6, 2, 4),
		new Range("cubeanimals:snowleopard", "has_snow_leopard", 4, 1, 1),
		new Range("naturalist:bear", "has_brown_bear", 3, 1, 1),
		new Range("bearminimum:brown_bear", "has_brown_bear", 3, 1, 1),
		new Range("naturalist:black_bear", "has_black_bear", 2, 1, 1),
		new Range("bearminimum:black_bear", "has_black_bear", 2, 1, 1),
		new Range("cubeanimals:blackbear", "has_black_bear", 2, 1, 1),
		new Range("cubeanimals:lynx", "has_lynx", 3, 1, 1),
		new Range("cubeanimals:caracal", "has_caracal", 3, 1, 1),
		new Range("cubeanimals:eagle", "has_golden_eagle", 2, 1, 1),
		new Range("alexsmobs:bald_eagle", "has_bald_eagle", 2, 1, 1));

	/** Beasts their mod never spawned in the wild, so it gave them no ground rules: they spawn on the ground, by the game's rules. */
	static final Set<String> PLACED = Set.of("cubeanimals:lynx", "cubeanimals:caracal");

	private PredatorRanges() {
	}

	public static void register() {
		// once every mod's beasts are registered, whichever order the mods started in
		ServerLifecycleEvents.SERVER_STARTING.register(server -> place());
		BiomeModifications.create(JaymosKingdoms.id("predator_ranges_cleared")).add(ModificationPhase.REPLACEMENTS, BiomeSelectors.all(), context -> {
			for (Range r : RANGES) {
				EntityType<?> type = type(r.mob());
				if (type != null) {
					context.getMobSpawnSettings().removeSpawnsOfEntityType(type);
				}
			}
		});
		for (Range r : RANGES) {
			TagKey<net.minecraft.world.level.biome.Biome> home = TagKey.create(Registries.BIOME, JaymosKingdoms.id(r.home()));
			BiomeModifications.create(JaymosKingdoms.id("predator_range_" + Identifier.parse(r.mob()).getPath() + "_"
				+ Identifier.parse(r.mob()).getNamespace())).add(ModificationPhase.POST_PROCESSING, BiomeSelectors.tag(home), context -> {
					EntityType<?> type = type(r.mob());
					if (type != null) {
						context.getMobSpawnSettings().addSpawn(type, r.weight(), r.min(), r.max());
					}
				});
		}
	}

	/** Ground rules for the beasts in {@link #PLACED}. */
	@SuppressWarnings("unchecked")
	private static void place() {
		for (String id : PLACED) {
			EntityType<?> type = type(id);
			if (type != null) {
				try {
					SpawnPlacements.register((EntityType<Mob>) type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
						Mob::checkMobSpawnRules);
				} catch (IllegalStateException already) {
					// a later Cube Animals that spawns it gave it its own rules
				}
			}
		}
	}

	private static @Nullable EntityType<?> type(String id) {
		return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)).orElse(null);
	}
}
