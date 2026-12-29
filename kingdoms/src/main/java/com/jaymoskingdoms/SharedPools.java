package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * Shared spawn pools (0.7.276): Andy wanted every mod's villages and outposts to "spawn interchangeably". Each structure
 * mod places its own villages through its own structure set (vanilla's villages, which Epic Structures redraws; Towns
 * and Towers'; any other), so each mod filled its own spots. Here every set made only of villages becomes one set (all
 * their entries, at vanilla's village spacing), and every set made only of pillager outposts another: each village spot
 * draws any village that suits its biome, from whichever mod, by the continent it's on ({@link RegionalStyles}). Done on the world's structure placement in code
 * ({@code ChunkGeneratorStructureStateMixin}), as {@link AtiCompounds} is, so no mod's files are overridden.
 */
public final class SharedPools {
	/** The sets whose spacing the shared ones keep. */
	static final Identifier VILLAGES = Identifier.withDefaultNamespace("villages"), OUTPOSTS = Identifier.withDefaultNamespace("pillager_outposts");

	/** Overhauled Village's and Towns and Towers' namespaces. */
	static final String CTOV = "ctov", TOWNS_AND_TOWERS = "towns_and_towers";

	static final Identifier TOWN_HALL = Identifier.fromNamespaceAndPath("nova_structures", "dappled_townhall");

	/** A set that keeps its own placement: the villages on the islands of Mohknee's crossing stand at exact places ({@code IslandStructure}'s only_at). */
	static final Identifier OWN_PLACES = JaymosKingdoms.id("crossing_isle_villages");

	/**
	 * Structures taken out of the world altogether. Moog's Voyager Structures' villager statue: its id has "village" in it,
	 * so it joined the village pool, and it won village spots that should have held towns (seven of seven near spawn on
	 * one stacked world). Andy asked for it gone completely.
	 */
	static final Set<Identifier> REMOVED = Set.of(Identifier.fromNamespaceAndPath("mvs", "villager_statue"));

	private SharedPools() {
	}

	public static List<Holder<StructureSet>> merge(List<Holder<StructureSet>> sets) {
		List<Holder<StructureSet>> out = pool(withoutRemoved(sets), VILLAGES, SharedPools::settlement);
		return pool(out, OUTPOSTS, SharedPools::outpost);
	}

	/** Whether {@code entries} are one of the shared pools' own: all villages or all outposts. */
	static boolean pooled(List<StructureSet.StructureSelectionEntry> entries) {
		return entries.stream().allMatch(e -> settlement(e.structure())) || entries.stream().allMatch(e -> outpost(e.structure()));
	}

	/**
	 * The set a world really draws from in place of {@code set}: the shared pool it was merged into, from {@code state}'s
	 * placement (the world's, made by {@code ChunkGeneratorStructureStateMixin}), or {@code set} itself when it wasn't pooled.
	 * For other mods that work out "which structure starts here" from a set's registry entry (Moog's Paths, which finds the
	 * towns its roads start from that way): the registry still holds each mod's own set, so they drew from vanilla's five
	 * villages where the world draws from every mod's, and took a spot another mod's village won for one of vanilla's.
	 */
	public static StructureSet drawnFrom(ChunkGeneratorStructureState state, StructureSet set) {
		if (set.structures().isEmpty()) {
			return set;
		}
		for (Holder<StructureSet> h : state.possibleStructureSets()) {
			StructureSet pooled = h.value();
			if (pooled != set && h.unwrapKey().isEmpty() && pooled.structures().size() > set.structures().size()
				&& set.structures().stream().allMatch(e -> pooled.structures().stream().anyMatch(p -> p.structure().equals(e.structure())))) {
				return pooled;
			}
		}
		return set;
	}

	/** {@code sets} with every {@link #REMOVED} structure taken out, and any set left empty by that dropped, so it never generates. */
	static List<Holder<StructureSet>> withoutRemoved(List<Holder<StructureSet>> sets) {
		List<Holder<StructureSet>> out = new ArrayList<>(sets.size());
		for (Holder<StructureSet> h : sets) {
			List<StructureSet.StructureSelectionEntry> entries = h.value().structures();
			if (entries.stream().noneMatch(e -> removed(e.structure()))) {
				out.add(h);
				continue;
			}
			List<StructureSet.StructureSelectionEntry> kept = entries.stream().filter(e -> !removed(e.structure())).toList();
			if (!kept.isEmpty()) {
				out.add(Holder.direct(new StructureSet(kept, h.value().placement())));
			}
			JaymosKingdoms.LOGGER.info("Removed structure taken out of {}", h.unwrapKey().map(k -> k.identifier().toString()).orElse("a structure set"));
		}
		return out;
	}

	static boolean removed(Holder<Structure> s) {
		return s.unwrapKey().map(k -> REMOVED.contains(k.identifier())).orElse(false);
	}

	/**
	 * A village for pooling: tagged as one, or named one. Towns and Towers' set holds a Nether piglin village that isn't in
	 * the village tag, which would keep its whole set out (it never spawns in the overworld, so pooling it is harmless).
	 */
	static boolean village(Holder<Structure> s) {
		return Seats.village(s) || s.unwrapKey().map(k -> k.identifier().getPath().toLowerCase(Locale.ROOT).contains("village")).orElse(false);
	}

	/** A village, or Dungeons and Taverns' dappled town hall, which shares its villages' set and kept all of them out of the pool. */
	static boolean settlement(Holder<Structure> s) {
		return village(s) || s.unwrapKey().map(k -> k.identifier().equals(TOWN_HALL)).orElse(false);
	}

	/** One of the five Epic towns, which outweigh every other village in the pool ({@link EpicTowns#POOL_WEIGHT}). */
	static boolean epicTown(Holder<Structure> s) {
		return s.unwrapKey().map(k -> EpicTowns.TOWNS.contains(k.identifier().toString())).orElse(false);
	}

	/**
	 * A pillager outpost, vanilla's or a structure mod's (by id): Repurposed Structures names its own just
	 * {@code outpost_badlands} and the like.
	 */
	static boolean outpost(Holder<Structure> s) {
		String path = s.unwrapKey().map(k -> k.identifier().getPath().toLowerCase(Locale.ROOT)).orElse("");
		return path.contains("outpost") || s.unwrapKey().map(k -> ctovOutpost(k.identifier())).orElse(false);
	}

	/**
	 * (village mods 1) One of Overhauled Village's pillager outposts (its ids, in its own namespace, name an outpost): pooled with
	 * the other outposts, and a hold of the illagers ({@link IllagerTongue#theirs}). Inert while that mod is absent.
	 */
	static boolean ctovOutpost(Identifier id) {
		return id.getNamespace().equals(CTOV) && id.getPath().toLowerCase(Locale.ROOT).contains("outpost");
	}

	/** One of Towns and Towers' pillager outposts: a hold of the illagers ({@link IllagerTongue#theirs}). */
	static boolean ttOutpost(Identifier id) {
		return id.getNamespace().equals(TOWNS_AND_TOWERS) && id.getPath().toLowerCase(Locale.ROOT).contains("outpost");
	}

	/** {@code sets} with every set made only of structures {@code which} accepts merged into one, at {@code lead}'s spacing (else the first's). */
	private static List<Holder<StructureSet>> pool(List<Holder<StructureSet>> sets, Identifier lead, Predicate<Holder<Structure>> which) {
		List<Holder<StructureSet>> group = new ArrayList<>();
		for (Holder<StructureSet> h : sets) {
			List<StructureSet.StructureSelectionEntry> entries = h.value().structures();
			// (village mods patch 7) Tidal Towns' rafts keep their own spacing: in the pool every deep-ocean village spot would take one
			if (!entries.isEmpty() && !h.unwrapKey().map(k -> k.identifier().equals(OWN_PLACES)).orElse(false)
				&& entries.stream().noneMatch(e -> TidalTowns.is(e.structure()))
				&& entries.stream().allMatch(e -> which.test(e.structure()))) {
				group.add(h);
			}
		}
		if (group.size() < 2) {
			return sets;
		}
		Holder<StructureSet> spacing = group.stream().filter(h -> h.unwrapKey().map(k -> k.identifier().equals(lead)).orElse(false)).findFirst()
			.orElse(group.getFirst());
		List<StructureSet.StructureSelectionEntry> all = new ArrayList<>();
		for (Holder<StructureSet> h : group) {
			for (StructureSet.StructureSelectionEntry e : h.value().structures()) {
				if (all.stream().noneMatch(a -> a.structure().equals(e.structure()))) {
					all.add(lead.equals(VILLAGES) && epicTown(e.structure()) ? new StructureSet.StructureSelectionEntry(e.structure(), EpicTowns.POOL_WEIGHT) : e);
				}
			}
		}
		Holder<StructureSet> shared = Holder.direct(new StructureSet(List.copyOf(all), spacing.value().placement()));
		List<Holder<StructureSet>> out = new ArrayList<>();
		boolean placed = false;
		for (Holder<StructureSet> h : sets) {
			if (!group.contains(h)) {
				out.add(h);
			} else if (!placed) {
				out.add(shared);
				placed = true;
			}
		}
		JaymosKingdoms.LOGGER.info("Shared spawn pool: {} sets, {} structures, at {}'s spacing", group.size(), all.size(),
			spacing.unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
		return List.copyOf(out);
	}
}
