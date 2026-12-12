package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.biome.v1.BiomeModificationContext;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.random.Weighted;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

/**
 * (0.7.600) Fewer wolves and walruses. Andy: "they also spawn way too much ... the spawns need to be way reduced we were
 * flooded with walrus and wolves". After every mod has added its spawns, each kind here keeps only {@link Thin#share} of
 * its weight in every biome (never below 1) and comes in smaller groups (at most {@link Thin#most}). This only changes new
 * spawns: animals already out in explored land stay.
 * <p>
 * Half the jellyfish and Fish of Thieves fish (Andy 2026-12-11, cutting the server's work while sailing: "Fewer starfish,
 * sea urchins, jellyfish and Fish of Thieves fish, for example ... half the fish"): Re:Animal's jellyfish and all ten
 * Fish of Thieves fish ({@link #HALF}), in groups as before (Fish of Thieves' fish come in schools, {@code seas/Schools}).
 * The water caps are left as they are, so other fish and swimmers fill the room they leave and the sea looks as full. A
 * full cap holds each kind about in proportion to its weight, so halving their weight alone would hardly thin them where
 * they make up most of the list (jellyfish, weight 25, against the ocean's squid and dolphins). Instead, in each
 * biome, they keep the share of their weight that halves their part of that category's spawns against everything else
 * listed there ({@link #halfShare}). Kinds that only come out at a structure or in a thunderstorm ({@link #HALF} false)
 * get the same cut but aren't counted as crowding the list, since most of their picks don't spawn. Starfish and sea
 * urchins are held back their own way ({@code seas/SeaFloorThinning}).
 */
public final class Thinning {
	/** A kind's share of its old weight, and the most that come together. */
	record Thin(double share, int most) {
	}

	static final Map<String, Thin> THIN = Map.of(
		"minecraft:wolf", new Thin(0.25, 3),
		"jaymoskingdoms:feral_wolf", new Thin(0.2, 3),
		"cubeanimals:walrus", new Thin(0.2, 2));

	/**
	 * The kinds whose numbers are halved, and whether their picks mostly spawn (false: Fish of Thieves' wreckers,
	 * battlegills and ancientscales only spawn at their structures, stormfish only in a thunderstorm).
	 */
	static final Map<String, Boolean> HALF = Map.ofEntries(
		Map.entry("reanimal:jellyfish", true),
		Map.entry("fishofthieves:splashtail", true),
		Map.entry("fishofthieves:pondie", true),
		Map.entry("fishofthieves:islehopper", true),
		Map.entry("fishofthieves:plentifin", true),
		Map.entry("fishofthieves:wildsplash", true),
		Map.entry("fishofthieves:devilfish", true),
		Map.entry("fishofthieves:ancientscale", false),
		Map.entry("fishofthieves:battlegill", false),
		Map.entry("fishofthieves:wrecker", false),
		Map.entry("fishofthieves:stormfish", false));

	private Thinning() {
	}

	public static void register() {
		BiomeModifications.create(JaymosKingdoms.id("thinning")).add(ModificationPhase.POST_PROCESSING, BiomeSelectors.all(),
			context -> thin(context.getMobSpawnSettings()));
	}

	private static void thin(BiomeModificationContext.MobSpawnSettingsContext spawns) {
		for (MobCategory category : MobCategory.values()) {
			List<Weighted<MobSpawnSettings.SpawnerData>> redo = new ArrayList<>();
			int halved = 0, others = 0;
			for (Weighted<MobSpawnSettings.SpawnerData> entry : spawns.getMobs(category)) {
				String id = id(entry.value());
				if (THIN.containsKey(id) || HALF.containsKey(id)) {
					redo.add(entry);
				}
				if (HALF.containsKey(id)) {
					halved += HALF.get(id) ? entry.weight() : 0;
				} else {
					others += THIN.containsKey(id) ? thinned(entry.weight(), THIN.get(id).share()) : entry.weight();
				}
			}
			if (redo.isEmpty()) {
				continue;
			}
			double half = halfShare(halved, others);
			spawns.removeSpawns((cat, data) -> cat == category && (THIN.containsKey(id(data)) || HALF.containsKey(id(data))));
			for (Weighted<MobSpawnSettings.SpawnerData> entry : redo) {
				MobSpawnSettings.SpawnerData data = entry.value();
				Thin thin = THIN.get(id(data));
				if (thin == null) {
					spawns.addSpawn(category, data, thinned(entry.weight(), half));
					continue;
				}
				int most = Math.min(data.count().maxInclusive(), thin.most());
				int least = Math.min(data.count().minInclusive(), most);
				spawns.addSpawn(category, new MobSpawnSettings.SpawnerData(data.type(), net.minecraft.util.valueproviders.UniformInt.of(least, most)),
					thinned(entry.weight(), thin.share()));
			}
		}
	}

	/**
	 * The share of their weight the {@link #HALF} kinds keep so that, against {@code others} (the weight of everything else
	 * in the category), their part of its spawns is half what it was: their {@code halved} weight W becomes W*O/(W+2*O),
	 * so W'/(W'+O) = W/(2*(W+O)). With nothing else listed nothing can take their place, and plain half is kept.
	 */
	static double halfShare(int halved, int others) {
		return others <= 0 ? 0.5 : Math.min(0.5, (double) others / (halved + 2.0 * others));
	}

	private static int thinned(int weight, double share) {
		return Math.max(1, (int) Math.round(weight * share));
	}

	private static String id(MobSpawnSettings.SpawnerData data) {
		Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(data.type());
		return key.toString();
	}
}
