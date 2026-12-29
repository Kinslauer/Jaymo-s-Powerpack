package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.StructureStateAccessor;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.jspecify.annotations.Nullable;

/**
 * Each continent builds its own way (Andy: "civilizations continents apart will have different designs and build
 * tendencies"). The shared pools ({@link SharedPools}) hold every structure mod's villages and outposts; here a spot's
 * weights are set by the continent it's on ({@link Continents}): one {@link Style} holds from shore to shore, and its mods
 * build most of what isn't an Epic town.
 * <p>
 * Epic towns stay the most common everywhere (only they are crowned as kingdoms): {@link #EPIC_SHARE} of the draws wherever
 * one can stand, and more where the pool already gave them more. The home continent keeps every mod's own weights, and is
 * the only one built that way. Mohknee, islands and the open sea keep the pool as it is.
 * <p>
 * World generation, the searches that foresee it ({@link PoolPick}) and Moog's Paths all draw with these weights.
 */
public final class RegionalStyles {
	/** An Epic town's least share of the draws where one can stand: about two in three. */
	static final double EPIC_SHARE = 2.0 / 3.0;
	/** What's shared by the villages of a continent's own style, by its style's kin, and by everyone else's. */
	static final int PRIMARY = 20, SECONDARY = 6, FOREIGN = 3;
	/** The weight shared out among everything at a spot that isn't an Epic town. */
	static final int UNITS = 100_000;
	/** Change it with any change to the weights: the searches kept with a world ({@code TownWakes}) are done afresh. */
	static final String DRAW = "continents-1";
	/** How high (blocks) a spot's biome is read: over the caves, where the noise gives the land's own. */
	private static final int SURFACE_Y = 256;

	/** The ways of building a continent may have, by the mods that build them. */
	public enum Style {
		/** The home continent: Epic Structures' towns, and every other mod by its own weights. */
		IMPERIAL(Set.of(), Set.of()),
		/** Guild timber: Overhauled Village. */
		CRAFTSMAN(Set.of("ctov"), Set.of("hearthstead", "nova_structures")),
		/** Walled frontier settlements and watchtowers: Towns and Towers. */
		TOWNS_AND_TOWERS(Set.of("towns_and_towers"), Set.of("epic", "repurposed_structures", "hearthstead")),
		/** Travelling craftsmen's villages: Integrated Villages. */
		INTEGRATED(Set.of("integrated_villages"), Set.of("villages_unbound", "nova_structures", "hearthstead")),
		/** Hearth burghs and walled towns: Hearthstead, the only continents its full towns stand on in the five Epic lands. */
		HEARTHSTEAD(Set.of("hearthstead"), Set.of("ctov", "villages_unbound")),
		/** Rustic old country: Repurposed Structures, Villages Unbound, Dungeons and Taverns. */
		OLD_WORLD(Set.of("repurposed_structures", "villages_unbound", "nova_structures"), Set.of("integrated_villages"));

		private final Set<String> primary, secondary;

		Style(Set<String> primary, Set<String> secondary) {
			this.primary = primary;
			this.secondary = secondary;
		}

		int rank(String mod) {
			return this.primary.contains(mod) ? PRIMARY : this.secondary.contains(mod) ? SECONDARY : FOREIGN;
		}
	}

	private RegionalStyles() {
	}

	/** How the continent at block (x, z) of the Overworld builds, or null where there is none (sea, islands, Mohknee). */
	static @Nullable Style style(Continents continents, long seed, int x, int z) {
		if (Mohknee.on(x, z) || Mohknee.island(x, z)) {
			return null;
		}
		long land = continents.at(x, z);
		if (land == Continents.NONE) {
			return null;
		}
		if (land == continents.home()) {
			return Style.IMPERIAL;
		}
		Style[] all = Style.values();
		return all[1 + (int)Math.floorMod(mix(seed ^ mix(land)), (long)all.length - 1)];
	}

	private static @Nullable Style style(RandomState state, long seed, ChunkPos chunk) {
		return style(Continents.of(state), seed, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
	}

	/** {@code entries} of a shared pool, weighted for the continent at {@code chunk}; any other set, and any other realm's, as it is. */
	public static List<StructureSet.StructureSelectionEntry> weighted(ChunkGeneratorStructureState state, ChunkPos chunk, ResourceKey<Level> realm,
		List<StructureSet.StructureSelectionEntry> entries) {
		if (entries.size() <= 1 || !Level.OVERWORLD.equals(realm) || !SharedPools.pooled(entries)) {
			return entries;
		}
		Style style = style(state.randomState(), state.getLevelSeed(), chunk);
		if (style == null) {
			return entries;
		}
		Holder<Biome> biome = ((StructureStateAccessor)state).jaymoskingdoms$biomeSource().createUncachedResolver(state.randomState())
			.getNoiseBiome(QuartPos.fromBlock(chunk.getMiddleBlockX()), QuartPos.fromBlock(SURFACE_Y), QuartPos.fromBlock(chunk.getMiddleBlockZ()));
		List<Option> options = new ArrayList<>(entries.size());
		for (StructureSet.StructureSelectionEntry e : entries) {
			boolean stands = e.structure().value().biomes().contains(biome)
				&& (style == Style.HEARTHSTEAD || !e.structure().is(PlacementReasons.NEVER));
			options.add(new Option(e.structure().unwrapKey().map(k -> k.identifier().getNamespace()).orElse(""), e.weight(), SharedPools.epicTown(e.structure()), stands));
		}
		int[] weights = weights(style, options);
		List<StructureSet.StructureSelectionEntry> out = new ArrayList<>(entries.size());
		for (int i = 0; i < weights.length; i++) {
			out.add(new StructureSet.StructureSelectionEntry(entries.get(i).structure(), weights[i]));
		}
		return out;
	}

	/** One structure of a pool at a spot: its mod, its weight in the pool, whether it's an Epic town, whether it suits the land there. */
	record Option(String mod, int weight, boolean epic, boolean stands) {
	}

	/**
	 * The weights at a spot, never under 1: a structure that doesn't suit the land is still drawn last, in case the land a
	 * little way off its middle does suit it. Each rank's share is split by the pool's own weights, so what a mod made rare
	 * stays rare; a rank with nothing for this land leaves its share to the others.
	 */
	static int[] weights(Style style, List<Option> options) {
		Map<Integer, Integer> ranked = new HashMap<>();
		int epics = 0;
		double epicSum = 0.0, otherSum = 0.0;
		for (Option o : options) {
			if (o.stands() && o.epic()) {
				epics++;
				epicSum += o.weight();
			} else if (o.stands()) {
				ranked.merge(style.rank(o.mod()), o.weight(), Integer::sum);
				otherSum += o.weight();
			}
		}
		double ranks = ranked.keySet().stream().mapToInt(Integer::intValue).sum();
		double epicOdds = otherSum == 0.0 ? 1.0 : Math.max(EPIC_SHARE / (1.0 - EPIC_SHARE), epicSum / otherSum);
		int[] out = new int[options.size()];
		for (int i = 0; i < out.length; i++) {
			Option o = options.get(i);
			double share = !o.stands() ? 0.0
				: o.epic() ? epicOdds / epics
				: style == Style.IMPERIAL ? o.weight() / otherSum
				: style.rank(o.mod()) / ranks * o.weight() / ranked.get(style.rank(o.mod()));
			out[i] = Math.max(1, (int)Math.round(share * UNITS));
		}
		return out;
	}

	/** Whether a structure kept out of the world ({@link PlacementReasons#NEVER}) stands here after all: Hearthstead's full towns, on a continent built its way. */
	public static boolean allows(Holder<Structure> structure, Structure.GenerationContext context) {
		return structure.unwrapKey().filter(k -> k.identifier().getNamespace().equals("hearthstead")).isPresent()
			&& Mohknee.overworld(context.chunkGenerator()) && style(context.randomState(), context.seed(), context.chunkPos()) == Style.HEARTHSTEAD;
	}

	private static long mix(long h) {
		h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
		h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
		return h ^ (h >>> 33);
	}
}
