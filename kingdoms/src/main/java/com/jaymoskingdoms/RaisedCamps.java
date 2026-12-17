package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-16: "why cant the server locate wherever the spawn is, and spawn the player there? is there no orc
 * encampment spawning in world?") The camp a "Raised by another people" start ({@link LifeStory.Start#GREENSKIN}) is raised
 * in, made for it when none stands free. Orc camps, goblin villages and barbarian camps aren't world generation: they rise
 * in play, near a kingdom a player walks by ({@link Camps}), so a new world has none, and the start looked for one for
 * ever. Now, as every start that needs a place does (a realm's first capital, a Hornkin's war fort), it makes one: the
 * nearest world-gen site of that kind not yet built ({@link WildCamps#nearestFree}, Andy's s1), else a site read from the
 * seed ({@link #plan}) in that camp's own country, {@link Camps#MIN_DISTANCE}-{@link Camps#MAX_DISTANCE}
 * blocks from the kingdom nearest where they set out (as a camp would rise by itself), else near that point; its land is
 * made behind the loading screen, and the camp is founded as they arrive ({@link #raise}), manned and stocked as any.
 */
final class RaisedCamps {
	// ================================================================================================================
	// Tuning
	/** Chunks out each way from the site made before the camp is raised (its clearing, the slack round it, the wake spot). */
	static final int LAND = 3;
	/** How far from where they set out a kingdom is looked for to raise the camp near (blocks). */
	static final int REALM_REACH = 2000;
	/** How far from where they set out the camp's country is looked for, with no kingdom near (blocks), and the step. */
	static final int COUNTRY_REACH = 1024, COUNTRY_STEP = 32;
	/** The step of the search round a kingdom (blocks). */
	static final int REALM_STEP = 16;
	/** The seed's ground may rise and fall this much across a site (blocks), read this far out from its middle. */
	static final int SEED_SPREAD = 6, SEED_SPAN = 20;
	/** Spots round the site tried for the camp's floor as it's raised: this far apart, out to this far. */
	static final int RAISE_STEP = 8, RAISE_REACH = 16;
	/** World-gen sites ({@link WildCamps}) looked at for the start: this many squares out each way from where they set out. */
	static final int WILD_SQUARES = 2;
	/** A site whose ground wouldn't take the camp: no other is planned this near it (blocks). */
	static final int BAD_SITE_APART = 64;
	// ================================================================================================================

	/**
	 * A planned camp: its kind ({@link Camps.CampData#kind}), its site, the seat of the kingdom it rises near (or null), and
	 * the world-gen site it is ({@link WildCamps.Site#key}, or null: one picked for the start alone).
	 */
	record Site(String kind, BlockPos at, @Nullable BlockPos realm, @Nullable String wild) {
	}

	/** Player → the camp planned for their start (server thread only). */
	private static final Map<UUID, Site> PLANNED = new HashMap<>();
	/** Player → sites tried for their start whose ground wouldn't take a camp (server thread only). */
	private static final Map<UUID, List<BlockPos>> BAD = new HashMap<>();

	private RaisedCamps() {
	}

	/** The kind of camp raising {@code people} ({@link RaisedPeoples}): orcs for a half-orc or born orc (and an old save's none), goblins, sellswords' barbarians. */
	static String kind(RaisedPeoples.@Nullable People people) {
		if (people == null) {
			return OrcCamps.KIND;
		}
		return switch (people) {
			case GOBLIN, GOBLIN_RAISED -> GoblinVillages.KIND;
			case SCALEBANE -> Camps.BARBARIAN;
			default -> OrcCamps.KIND;
		};
	}

	/** Whether {@code biome} is country a camp of {@code kind} may stand in. */
	private static boolean country(String kind, Holder<Biome> biome) {
		if (OrcCamps.KIND.equals(kind)) {
			return OrcCamps.country(biome);
		}
		if (GoblinVillages.KIND.equals(kind)) {
			return GoblinVillages.country(biome);
		}
		return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_DEEP_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && !biome.is(BiomeTags.IS_BEACH);
	}

	/**
	 * Plans a camp of {@code kind} for {@code player}'s start, set out from {@code origin}: its site read from the seed (nothing
	 * made to read it), kept till {@link #raise}. Null: no site found (the start looks again from elsewhere).
	 */
	static @Nullable BlockPos plan(ServerLevel level, ServerPlayer player, String kind, BlockPos origin) {
		MinecraftServer server = level.getServer();
		List<BlockPos> bad = BAD.getOrDefault(player.getUUID(), List.of());
		Predicate<Holder<Biome>> biome = b -> country(kind, b);
		Faction realm = nearestRealm(server, origin);
		// (Andy's s1, world-gen camps) the nearest world-gen site of their people's camps not yet built, built for them now
		WildCamps.Site wild = WildCamps.nearestFree(level, kind, origin, WILD_SQUARES);
		if (wild != null && bad.stream().noneMatch(b -> WildCamps.flat(b, wild.at()) < (double)BAD_SITE_APART * BAD_SITE_APART)) {
			Faction near = nearestRealm(server, wild.at());
			JaymosKingdoms.LOGGER.info("{}'s start: no {} camp stands free; raising the world's own at {}, {}", player.getName().getString(), kind,
				wild.at().getX(), wild.at().getZ());
			PLANNED.put(player.getUUID(), new Site(kind, wild.at(), near == null ? null : near.seat(), wild.key()));
			return wild.at();
		}
		BlockPos at = null;
		if (realm != null) {
			// (as a camp rises by itself: out from the kingdom, on the side they set out from)
			BlockPos seat = realm.seat();
			double dx = origin.getX() - seat.getX(), dz = origin.getZ() - seat.getZ();
			double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
			double mid = (Camps.MIN_DISTANCE + Camps.MAX_DISTANCE) / 2.0;
			BlockPos from = new BlockPos(seat.getX() + (int)Math.round(dx / len * mid), 0, seat.getZ() + (int)Math.round(dz / len * mid));
			at = HomeLands.nearest(level, from, (int)Camps.MAX_DISTANCE * 2, REALM_STEP, false, biome, c -> {
				double d = Math.sqrt(WildCamps.flat(c, seat));
				return d >= Camps.MIN_DISTANCE && d <= Camps.MAX_DISTANCE && fits(server, level, c, bad);
			});
		}
		if (at == null) {
			at = HomeLands.nearest(level, origin, COUNTRY_REACH, COUNTRY_STEP, false, biome, c -> fits(server, level, c, bad));
		}
		JaymosKingdoms.LOGGER.info("{}'s start: no {} camp stands free; {}", player.getName().getString(), kind,
			at == null ? "no site for one found from " + origin.getX() + ", " + origin.getZ()
				: "raising one at " + at.getX() + ", " + at.getZ() + (realm != null ? " by " + realm.name() : ""));
		if (at == null) {
			PLANNED.remove(player.getUUID());
			return null;
		}
		PLANNED.put(player.getUUID(), new Site(kind, at, realm == null ? null : realm.seat(), null));
		return at;
	}

	/** The standing kingdom or fiefdom nearest {@code from}, within {@link #REALM_REACH}; null if none. */
	static @Nullable Faction nearestRealm(MinecraftServer server, BlockPos from) {
		Faction best = null;
		double bestD = (double)REALM_REACH * REALM_REACH;
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			double d = WildCamps.flat(f.seat(), from);
			if (d < bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	/**
	 * Whether the seed's column {@code at} could take a camp: dry, ground near flat across it, nobody's land, clear of the
	 * settlements and the other camps as {@link Camps#open} keeps them, and not by a site already tried.
	 */
	private static boolean fits(MinecraftServer server, ServerLevel level, BlockPos at, List<BlockPos> bad) {
		for (BlockPos b : bad) {
			if (WildCamps.flat(b, at) < (double)BAD_SITE_APART * BAD_SITE_APART) {
				return false;
			}
		}
		return free(server, level, at) && seedGround(level, at, SEED_SPAN, SEED_SPREAD);
	}

	/** Whether the seed's ground round {@code at} is dry and rises and falls at most {@code spread} out to {@code span} blocks. */
	static boolean seedGround(ServerLevel level, BlockPos at, int span, int spread) {
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		int[][] round = {{0, 0}, {span, 0}, {-span, 0}, {0, span}, {0, -span}};
		for (int[] d : round) {
			int h = HomeLands.heightAboveSea(level, at.getX() + d[0], at.getZ() + d[1]);
			low = Math.min(low, h);
			high = Math.max(high, h);
		}
		return low >= 1 && high - low <= spread && LifeStory.foreseenDry(level, at.getX(), at.getZ());
	}

	/** {@code at} is nobody's land, {@link Camps#MIN_DISTANCE} from every standing settlement, {@link Camps#CAMP_SPACING} from every camp. */
	static boolean free(MinecraftServer server, ServerLevel level, BlockPos column) {
		// (at the Overworld band's sea level: in a stacked world a claim is only its own band's, Factions.at)
		BlockPos at = column.atY(Stacked.shift(server, net.minecraft.world.level.Level.OVERWORLD) + Stacked.overworldGround(level).generator().getSeaLevel());
		int reach = Math.max(OrcBuildings.CLEAR_RADIUS, GoblinBuildings.CLEAR_RADIUS);
		for (BlockPos corner : new BlockPos[] {at, at.offset(-reach, 0, -reach), at.offset(reach, 0, -reach), at.offset(-reach, 0, reach),
			at.offset(reach, 0, reach)}) {
			if (Factions.at(server, level, corner) != null) {
				return false;
			}
		}
		for (Faction f : Factions.all(server)) {
			double d = WildCamps.flat(f.seat(), at);
			if (f.type() == FactionType.BARBARIAN ? d < Camps.CAMP_SPACING * Camps.CAMP_SPACING : !f.fallen() && d < Camps.MIN_DISTANCE * Camps.MIN_DISTANCE) {
				return false;
			}
		}
		return true;
	}

	/**
	 * (As {@code player} arrives, the site's land made) the camp of {@code kind} planned for them ({@link #plan}), founded
	 * now on the flattest spot at or round its site. Null: none was planned, or its ground wouldn't take one (that site isn't
	 * planned again; the start looks again from elsewhere).
	 */
	static @Nullable Faction raise(ServerLevel level, ServerPlayer player, String kind) {
		UUID id = player.getUUID();
		Site site = PLANNED.remove(id);
		if (site == null || !site.kind().equals(kind)) {
			return null;
		}
		if (site.wild() != null) {
			if (WildCamps.done(level.getServer(), site.wild())) {
				// (built by the world meanwhile, or tried: the camp standing there is looked for as ever)
				return null;
			}
			WildCamps.markDone(level.getServer(), site.wild());
		}
		Faction camp = WildCamps.found(level, kind, site.at(), site.realm());
		if (camp != null) {
			BAD.remove(id);
			JaymosKingdoms.LOGGER.info("{}'s start: raised {} camp {} at {}, {}", player.getName().getString(), kind, camp.name(),
				camp.seat().getX(), camp.seat().getZ());
			return camp;
		}
		BAD.computeIfAbsent(id, k -> new ArrayList<>()).add(site.at());
		JaymosKingdoms.LOGGER.info("{}'s start: the ground at {}, {} wouldn't take a {} camp", player.getName().getString(), site.at().getX(),
			site.at().getZ(), kind);
		return null;
	}

	/** {@code player}'s start was let go of (skipped, given up, or it found a camp standing): what was planned for it goes too. */
	static void forget(ServerPlayer player) {
		PLANNED.remove(player.getUUID());
		BAD.remove(player.getUUID());
	}
}
