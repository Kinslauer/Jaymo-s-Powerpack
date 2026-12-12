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
 * Fish of Thieves fish (the plentifins and wildsplashes most of all at sea) keep half their weight, in groups as before
 * (Fish of Thieves' fish come in schools, {@code seas/Schools}). The water caps are left as they are, so other fish and
 * swimmers fill the room they leave and the sea looks as full. Starfish and sea urchins are held back their own way ({@code seas/SeaFloorThinning}).
 */
public final class Thinning {
	/** A kind's share of its old weight, and the most that come together. */
	record Thin(double share, int most) {
	}

	/** A {@link Thin#most} that leaves a kind's groups as they were. */
	static final int AS_BEFORE = Integer.MAX_VALUE;

	static final Map<String, Thin> THIN = Map.ofEntries(
		Map.entry("minecraft:wolf", new Thin(0.25, 3)),
		Map.entry("jaymoskingdoms:feral_wolf", new Thin(0.2, 3)),
		Map.entry("cubeanimals:walrus", new Thin(0.2, 2)),
		Map.entry("reanimal:jellyfish", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:splashtail", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:pondie", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:islehopper", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:ancientscale", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:plentifin", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:wildsplash", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:devilfish", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:battlegill", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:wrecker", new Thin(0.5, AS_BEFORE)),
		Map.entry("fishofthieves:stormfish", new Thin(0.5, AS_BEFORE)));

	private Thinning() {
	}

	public static void register() {
		BiomeModifications.create(JaymosKingdoms.id("thinning")).add(ModificationPhase.POST_PROCESSING, BiomeSelectors.all(),
			context -> thin(context.getMobSpawnSettings()));
	}

	private static void thin(BiomeModificationContext.MobSpawnSettingsContext spawns) {
		for (MobCategory category : MobCategory.values()) {
			List<Weighted<MobSpawnSettings.SpawnerData>> redo = new ArrayList<>();
			for (Weighted<MobSpawnSettings.SpawnerData> entry : spawns.getMobs(category)) {
				if (THIN.containsKey(id(entry.value()))) {
					redo.add(entry);
				}
			}
			if (redo.isEmpty()) {
				continue;
			}
			spawns.removeSpawns((cat, data) -> cat == category && THIN.containsKey(id(data)));
			for (Weighted<MobSpawnSettings.SpawnerData> entry : redo) {
				MobSpawnSettings.SpawnerData data = entry.value();
				Thin thin = THIN.get(id(data));
				int most = Math.min(data.count().maxInclusive(), thin.most());
				int least = Math.min(data.count().minInclusive(), most);
				int weight = Math.max(1, (int) Math.round(entry.weight() * thin.share()));
				spawns.addSpawn(category, new MobSpawnSettings.SpawnerData(data.type(), net.minecraft.util.valueproviders.UniformInt.of(least, most)), weight);
			}
		}
	}

	private static String id(MobSpawnSettings.SpawnerData data) {
		Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(data.type());
		return key.toString();
	}
}
