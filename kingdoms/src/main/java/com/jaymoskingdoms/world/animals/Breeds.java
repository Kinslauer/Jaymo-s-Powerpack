package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WayfarerBreeds;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.feline.CatVariant;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfVariant;
import net.minecraft.world.level.biome.Biomes;
import org.jspecify.annotations.Nullable;

/**
 * Dog and cat breeds (Wayfarers part 6, Andy's picks d1 and d3 of 2026-12-08; lore "Breeds"). A breed is a coat: the
 * game's 9 wolves and 11 cats, and 4 dogs and 4 cats of our own ({@link #OURS}, coats drawn from the game's, data in
 * {@code data/jaymoskingdoms/wolf_variant} and {@code cat_variant}), each living somewhere ({@link #WHERE}). Two different
 * breeds bred together give a named crossbreed, the same one for each pair ({@link #bred}): the first's head on the second's
 * body, named from both ("Ash" and "tail": an Ashtail). A crossbreed bred with its own kind breeds true (the game gives a
 * pup one parent's coat, and both are the same).
 * <p>
 * A breed is named by a key: "dog:ashen", "cat:cross_tabby_red". The coats and the crossbreeds' data are made by
 * {@code tools/breed_textures.py}, which keeps the same lists, in the same order.
 */
public final class Breeds {
	/** Wolves added to the lands our dogs live in (where the game has none): weight, and how many come together. */
	static final int WOLF_WEIGHT = 4, WOLF_MIN = 2, WOLF_MAX = 4;

	/** The dogs, in order: the game's nine, then ours. A cross is named by its pair in this order. */
	static final List<String> DOGS = List.of("pale", "woods", "ashen", "black", "chestnut", "rusty", "spotted", "striped", "snowy",
		"moorhound", "brindle", "mirewood", "fenhound");
	/** The cats, in order: the game's eleven, then ours. */
	static final List<String> CATS = List.of("tabby", "black", "red", "siamese", "british_shorthair", "calico", "persian", "ragdoll", "white",
		"jellie", "all_black", "dune", "frostpaw", "tigerstripe", "lynxpoint");
	/** Ours (the rest are the game's). */
	static final Set<String> OURS = Set.of("moorhound", "brindle", "mirewood", "fenhound", "dune", "frostpaw", "tigerstripe", "lynxpoint");

	/**
	 * Where each breed lives, as {@link WayfarerHelp#find} looks for it: a land for a dog (where the game's wolves of that coat
	 * come), a kind of village for a cat (the game's own cats live in any village; ours in one kind each; the all-black in
	 * witches' huts).
	 */
	public static final Map<String, String> WHERE = Map.ofEntries(
		Map.entry("dog:pale", "biome:taiga"), Map.entry("dog:woods", "biome:forest"), Map.entry("dog:ashen", "biome:snowy_taiga"),
		Map.entry("dog:black", "biome:old_growth_pine_taiga"), Map.entry("dog:chestnut", "biome:old_growth_spruce_taiga"),
		Map.entry("dog:rusty", "biome:sparse_jungle"), Map.entry("dog:spotted", "biome:savanna_plateau"),
		Map.entry("dog:striped", "biome:wooded_badlands"), Map.entry("dog:snowy", "biome:grove"),
		Map.entry("dog:moorhound", "biome:meadow"), Map.entry("dog:brindle", "biome:birch_forest"),
		Map.entry("dog:mirewood", "biome:dark_forest"), Map.entry("dog:fenhound", "biome:swamp"),
		Map.entry("cat:tabby", "structure:village_plains"), Map.entry("cat:black", "structure:village_plains"),
		Map.entry("cat:red", "structure:village_plains"), Map.entry("cat:siamese", "structure:village_plains"),
		Map.entry("cat:british_shorthair", "structure:village_plains"), Map.entry("cat:calico", "structure:village_plains"),
		Map.entry("cat:persian", "structure:village_plains"), Map.entry("cat:ragdoll", "structure:village_plains"),
		Map.entry("cat:white", "structure:village_plains"), Map.entry("cat:jellie", "structure:village_plains"),
		Map.entry("cat:all_black", "structure:swamp_hut"),
		Map.entry("cat:dune", "structure:village_desert"), Map.entry("cat:frostpaw", "structure:village_snowy"),
		Map.entry("cat:tigerstripe", "structure:village_savanna"), Map.entry("cat:lynxpoint", "structure:village_taiga"));

	private Breeds() {
	}

	public static void register() {
		// (wolves come to the lands our four dogs live in; their coats are picked there by the variants' spawn conditions)
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.MEADOW, Biomes.BIRCH_FOREST, Biomes.DARK_FOREST, Biomes.SWAMP),
			MobCategory.CREATURE, EntityTypes.WOLF, WOLF_WEIGHT, WOLF_MIN, WOLF_MAX);
	}

	// ---- naming ---------------------------------------------------------------------------------------------------------

	/** "dog" or "cat", of a breed key. */
	public static String kind(String breed) {
		return breed.startsWith("cat:") ? "cat" : "dog";
	}

	private static String id(String breed) {
		return breed.substring(breed.indexOf(':') + 1);
	}

	private static List<String> list(String kind) {
		return "cat".equals(kind) ? CATS : DOGS;
	}

	/** A crossbreed's two parent breeds' ids (first, second), or null if {@code breed} isn't a cross. */
	static String @Nullable [] parents(String breed) {
		String id = id(breed);
		if (!id.startsWith("cross_")) {
			return null;
		}
		String pair = id.substring("cross_".length());
		for (String a : list(kind(breed))) {
			if (pair.startsWith(a + "_") && list(kind(breed)).contains(pair.substring(a.length() + 1))) {
				return new String[] {a, pair.substring(a.length() + 1)};
			}
		}
		return null;
	}

	/** A breed's name: "Ashen", "Moorhound"; a cross's from its parents' parts: "Ashtail". */
	public static Component name(String breed) {
		String kind = kind(breed);
		String[] pair = parents(breed);
		if (pair != null) {
			return Component.translatable("breed.jaymoskingdoms.cross", Component.translatable("breed.jaymoskingdoms." + kind + "." + pair[0] + ".prefix"),
				Component.translatable("breed.jaymoskingdoms." + kind + "." + pair[1] + ".suffix"));
		}
		return Component.translatable("breed.jaymoskingdoms." + kind + "." + id(breed));
	}

	/** One of the natural breeds (not a cross). */
	static boolean natural(String breed) {
		return WHERE.containsKey(breed);
	}

	// ---- on the animal --------------------------------------------------------------------------------------------------

	/** The breed of {@code e} ("dog:ashen"...), or null if it's no dog or cat, or of a coat from elsewhere. */
	public static @Nullable String of(Entity e) {
		Holder<?> variant = e instanceof Wolf wolf ? wolf.get(DataComponents.WOLF_VARIANT) : e instanceof Cat cat ? cat.get(DataComponents.CAT_VARIANT) : null;
		Optional<? extends ResourceKey<?>> key = variant == null ? Optional.empty() : variant.unwrapKey();
		if (key.isEmpty()) {
			return null;
		}
		Identifier at = key.get().identifier();
		String kind = e instanceof Wolf ? "dog" : "cat";
		String id = at.getPath();
		boolean known = "minecraft".equals(at.getNamespace()) ? list(kind).contains(id) && !OURS.contains(id)
			: JaymosKingdoms.MOD_ID.equals(at.getNamespace()) && (OURS.contains(id) || id.startsWith("cross_"));
		return known ? kind + ":" + id : null;
	}

	/** Gives {@code e} (a dog or cat of the right kind) the coat of {@code breed}. False if there's no such coat. */
	public static boolean set(ServerLevel level, Entity e, String breed) {
		String id = id(breed);
		Identifier at = OURS.contains(id) || id.startsWith("cross_") ? JaymosKingdoms.id(id) : Identifier.withDefaultNamespace(id);
		if (e instanceof Wolf wolf && "dog".equals(kind(breed))) {
			Optional<Holder.Reference<WolfVariant>> v = level.registryAccess().lookupOrThrow(Registries.WOLF_VARIANT)
				.get(ResourceKey.create(Registries.WOLF_VARIANT, at));
			v.ifPresent(h -> wolf.setComponent(DataComponents.WOLF_VARIANT, h));
			return v.isPresent();
		}
		if (e instanceof Cat cat && "cat".equals(kind(breed))) {
			Optional<Holder.Reference<CatVariant>> v = level.registryAccess().lookupOrThrow(Registries.CAT_VARIANT)
				.get(ResourceKey.create(Registries.CAT_VARIANT, at));
			v.ifPresent(h -> cat.setComponent(DataComponents.CAT_VARIANT, h));
			return v.isPresent();
		}
		return false;
	}

	/** The cross of two natural breeds of a kind (in list order), or null if either is a cross, they're the same, or unknown. */
	static @Nullable String cross(String a, String b) {
		if (!natural(a) || !natural(b) || a.equals(b) || !kind(a).equals(kind(b))) {
			return null;
		}
		List<String> order = list(kind(a));
		int i = order.indexOf(id(a)), j = order.indexOf(id(b));
		return kind(a) + ":cross_" + order.get(Math.min(i, j)) + "_" + order.get(Math.max(i, j));
	}

	/**
	 * (from the wolf's and cat's breeding: mixin.tweaks.BreedOffspringMixin) {@code baby}, of {@code mother} and {@code father}: two
	 * different natural breeds give their cross. Others keep the game's way (a parent's coat): a crossbreed with its own kind
	 * breeds true.
	 */
	public static void bred(ServerLevel level, Entity mother, Entity father, @Nullable Entity baby) {
		if (baby == null) {
			return;
		}
		String a = of(mother), b = of(father);
		String cross = a == null || b == null ? null : cross(a, b);
		if (cross != null && set(level, baby, cross)) {
			WayfarerBreeds.crossBorn(level, mother, cross, a, b);
		}
	}
}
