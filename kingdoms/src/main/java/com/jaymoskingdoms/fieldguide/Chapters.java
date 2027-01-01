package com.jaymoskingdoms.fieldguide;

import com.evandev.fieldguide.api.AutoPopulateRegistry;
import com.evandev.fieldguide.util.BiomeSpawns;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Rangers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MushroomBlock;
import org.jspecify.annotations.Nullable;

/**
 * Our own chapters of the guide (Andy, 2026-12-08: "add our own chapters"), in place of Field Guide's Animals and Monsters
 * (hidden by {@code data/jaymoskingdoms/fieldguide/categories/zz_hide_*.json}) and beside its Plants and Bosses:
 * <ul>
 * <li>a chapter of beasts for each of the Rangers' ten countries ({@link Rangers#LANDS}: {@code land_forest} and the rest),
 * each beast in the country whose biomes it is born in most (the server's own spawn lists, other mods' biomes too);</li>
 * <li>{@code monsters}: the overworld's monsters; {@code nether}, {@code aether} and {@code far} (the End and every other
 * world): whatever is born mostly there, beast or monster;</li>
 * <li>{@code seldom}: beasts no biome spawns (bred, summoned, met only in a camp or a lair);</li>
 * <li>{@code fungi}: Field Guide's plants that are mushrooms and fungi (for the Druids of the Spores), the rest staying in
 * its Plants ({@code plants}, which our file there fills in its place).</li>
 * </ul>
 * People (the entity tag {@code jaymoskingdoms:kind/people}) have no page: names are learned by introduction
 * ({@code Introductions}), and the guide would hide them in Jade otherwise. Bosses and our legends stay in Field Guide's
 * Bosses (the tag {@code fieldguide:bosses}, which takes {@code jaymoskingdoms:boss_intro}), kill to unlock.
 * <p>Field Guide asks for a chapter's members ({@link #entries}) when the server starts and on {@code /reload}; they are
 * sorted once per server from its biome registry.
 */
public final class Chapters {
	public static final String MONSTERS = "monsters", NETHER = "nether", AETHER = "aether", FAR = "far", SELDOM = "seldom", PLANTS = "plants",
		FUNGI = "fungi", LAND = "land_";
	private static final TagKey<EntityType<?>> PEOPLE = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("kind/people"));
	/** Words in a plant's id that make it a fungus (beside the mushroom and fungus blocks themselves). */
	private static final List<String> FUNGUS_WORDS = List.of("mushroom", "fungus", "fungi", "shroom", "toadstool", "morel", "puffball",
		"chanterelle", "truffle", "bolete", "frostcap");

	private static @Nullable MinecraftServer server;
	/** Each creature's chapter, and each chapter's creatures (sorted by id), once worked out. */
	private static @Nullable Map<EntityType<?>, String> sorted;
	private static Map<String, List<EntityType<?>>> byChapter = Map.of();

	private Chapters() {
	}

	static void starting(MinecraftServer s) {
		server = s;
		sorted = null;
	}

	static void stopped() {
		server = null;
		sorted = null;
		byChapter = Map.of();
	}

	/** Every chapter of creatures, in the guide's order. */
	public static List<String> creatureChapters() {
		List<String> out = new ArrayList<>();
		for (String land : Rangers.LANDS) {
			out.add(LAND + land);
		}
		out.addAll(List.of(MONSTERS, NETHER, AETHER, FAR, SELDOM));
		return out;
	}

	static List<EntityType<?>> members(String chapter) {
		sort();
		return byChapter.getOrDefault(chapter, List.of());
	}

	static @Nullable String of(EntityType<?> type) {
		sort();
		return sorted == null ? null : sorted.get(type);
	}

	/** What Field Guide's auto-populate asks for: chapter {@code chapter}'s members. */
	static List<Object> entries(String chapter) {
		String name = chapter.toLowerCase(Locale.ROOT).trim();
		if (name.equals(PLANTS) || name.equals(FUNGI)) {
			boolean fungi = name.equals(FUNGI);
			List<Object> out = new ArrayList<>();
			for (Object o : AutoPopulateRegistry.getEntries("plants", Identifier.fromNamespaceAndPath("fieldguide", "plants"))) {
				if (o instanceof Block block && fungus(block) == fungi) {
					out.add(block);
				}
			}
			return out;
		}
		return new ArrayList<>(members(name));
	}

	/** Whether {@code block} is a mushroom or a fungus. */
	public static boolean fungus(Block block) {
		if (block instanceof MushroomBlock) {
			return true;
		}
		String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
		for (String word : FUNGUS_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private static synchronized void sort() {
		MinecraftServer s = server;
		if (sorted != null || s == null) {
			return;
		}
		Map<EntityType<?>, Map<String, Integer>> where = new HashMap<>();
		Registry<Biome> biomes = s.registryAccess().lookupOrThrow(Registries.BIOME);
		biomes.listElements().forEach(biome -> {
			String place = place(biome);
			for (MobCategory category : MobCategory.values()) {
				try {
					for (EntityType<?> type : BiomeSpawns.types(biome.value(), category)) {
						where.computeIfAbsent(type, t -> new HashMap<>()).merge(place, 1, Integer::sum);
					}
				} catch (RuntimeException e) {
					// (a biome another mod left half-made: skipped)
				}
			}
		});
		Map<EntityType<?>, String> out = new LinkedHashMap<>();
		for (String strategy : List.of("animals", "monsters")) {
			for (Object o : AutoPopulateRegistry.getEntries(strategy, Identifier.fromNamespaceAndPath("fieldguide", strategy))) {
				if (o instanceof EntityType<?> type && !type.builtInRegistryHolder().is(PEOPLE) && !out.containsKey(type)) {
					out.put(type, chapter(type, where.getOrDefault(type, Map.of())));
				}
			}
		}
		Map<String, List<EntityType<?>>> by = new HashMap<>();
		out.forEach((type, chapter) -> by.computeIfAbsent(chapter, c -> new ArrayList<>()).add(type));
		by.values().forEach(list -> list.sort((a, b) -> BuiltInRegistries.ENTITY_TYPE.getKey(a).compareTo(BuiltInRegistries.ENTITY_TYPE.getKey(b))));
		byChapter = Map.copyOf(by);
		sorted = out;
	}

	/** The chapter of a creature born in these places (a place each: a country, nether, aether, far) this many biomes. */
	private static String chapter(EntityType<?> type, Map<String, Integer> where) {
		boolean monster = type.getCategory() == MobCategory.MONSTER;
		String best = null;
		int most = 0;
		// (countries first, in the Rangers' order, so a tie goes to the overworld)
		List<String> order = new ArrayList<>(List.of(Rangers.LANDS));
		order.addAll(List.of(NETHER, AETHER, FAR));
		for (String place : order) {
			int n = where.getOrDefault(place, 0);
			if (n > most) {
				most = n;
				best = place;
			}
		}
		if (best == null) {
			return monster ? MONSTERS : SELDOM;
		}
		if (best.equals(NETHER) || best.equals(AETHER) || best.equals(FAR)) {
			return best;
		}
		return monster ? MONSTERS : LAND + best;
	}

	/** Where a biome is: a country of the overworld ({@link Rangers#land(Holder)}), the Nether, the Aether, or far. */
	private static String place(Holder.Reference<Biome> biome) {
		if (biome.is(BiomeTags.IS_NETHER)) {
			return NETHER;
		}
		String id = biome.key().identifier().toString();
		if (biome.key().identifier().getNamespace().startsWith("aether")) {
			return AETHER;
		}
		if (biome.is(BiomeTags.IS_END) || !biome.is(BiomeTags.IS_OVERWORLD)) {
			return FAR;
		}
		if (id.contains("cave") || id.contains("deep_dark") || id.contains("underground") || id.contains("cavern")) {
			return "underground";
		}
		return Rangers.land(biome);
	}
}
