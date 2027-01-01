package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Ledges;
import com.jaymoskingdoms.player.faith.Temples;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The foreman's planning: while a faction's economy is healthy, it has the people it needs and it's at peace
 * ({@link Economy}), it picks its next building from its type's growth order ({@link Blueprint#catalogue}) and a site
 * for it, and starts a project ({@link Works.Project}). Plots its lords marked come first. Otherwise the site is open
 * natural ground inside its land, near its roads, never on anything built (only the land's own soil and stone, plants
 * and air; no logs, no paths, nothing placed), not over water or lava, level within {@link #LEVEL_TOLERANCE}, and clear
 * of every other building, project and plot. Sites are looked for ring by ring outward from the seat, so the town grows
 * outward; an entry may have its own rings ({@link #setRings}: walls go up at the edge of town).
 * <p>
 * Since 0.4.1 a site may also stand on an old structure the world generated ({@link Ruins}: a village's empty houses,
 * ATi's ruins): the builders tear it down as they go. Natural ground is preferred ({@link #RUINS_PENALTY}); old
 * structures win when the natural ground is much further out, so the town grows through them instead of round them.
 */
public final class Planner {
	/** (0.5.7) How many variants of a building are tried for a site before the next building in line. */
	static final int VARIANT_TRIES = 3;
	/** Projects a faction runs at once. */
	public static final int PROJECTS_AT_ONCE = 1;
	/** How far the ground under a site may rise or fall from its floor. */
	static final int LEVEL_TOLERANCE = 2;
	/** Ground-level band relative to the settlement's seat: surface buildings stay on ground level (cellars and mines go deeper). */
	static final int MAX_BELOW_SEAT = 6, MAX_ABOVE_SEAT = 10;
	/** Score weight per block of elevation difference from the settlement seat. */
	static final double ELEVATION_WEIGHT = 1.5;
	/** Ravine avoidance: perimeter ring distance, steep drop threshold, immediate chasm drop, and max allowed perimeter drops. */
	static final int RAVINE_RING = 3, RAVINE_DROP = 4, CHASM_DROP = 6, RAVINE_MAX_DROPS = 3;
	/** Canyon-floor rejection: scan distance outside the footprint, wall height above floor, and how many compass directions make a ravine. */
	static final int CANYON_SCAN = 8, CANYON_WALL = 8, CANYON_SIDES = 3;
	/** Sample spacing (blocks) when checking whether builders can walk from the seat to a site without crossing a cliff or ravine. */
	static final int APPROACH_STEP = 2;
	/** Untouched ground kept round a site (it must be natural too), and the gap kept to other buildings. */
	static final int MARGIN = 1, GAP = 2;
	/** Open air needed above a site's tallest part. */
	static final int CLEARANCE = 2;
	/** Rings: the first (blocks from the seat), the step between them, the spacing of candidates along a ring. */
	static final int RING_MIN = 12, RING_STEP = 6, ANGLE_SPACING = 7, MIN_ANGLES = 12;
	/** Rings looked at past the first that had a site (a site by a road a little further out may be better). */
	static final int RING_LOOKAHEAD = 2;
	/** The most candidates looked at in one go. */
	static final int MAX_CANDIDATES = 700;
	/** The bell (or fire) keeps this much open ground round it. */
	static final int SEAT_CLEAR = 6;
	/** Land's reach when a faction holds no chunks (a village inside a realm's land): this far round its seat. */
	static final int NO_LAND_RADIUS = 44;
	/** The furthest out it ever builds. */
	static final int MAX_RADIUS = 120;
	/** A road this close to a site; how far it looks for one; the penalty for none; a ring's weight against roads. */
	static final int ROAD_REACH = 10, ROAD_STEP = 2, NO_ROAD_PENALTY = 30, RING_WEIGHT = 3;
	/**
	 * A street this close to a site's middle (blocks) turns its door to the street; the yard kept between its front and the
	 * street, and how much a block off that counts against the site ({@link Streets}).
	 */
	static final int STREET_REACH = 22, STREET_YARD = 2;
	static final double STREET_WEIGHT = 0.5;
	/** A site on an old structure scores this much worse than natural ground (four rings' worth). */
	static final double RUINS_PENALTY = 12.0;
	/** How long a faction's next needs are remembered (ticks). */
	static final long NEEDS_CACHE_TICKS = 100L;

	/** One block of a layout: where it goes, what, and what it costs. */
	public record Op(BlockPos pos, BlockState state, Materials.@Nullable Cost cost) {
	}

	/**
	 * A blueprint set down at a site and turned: its footprint ({@code min} to {@code max}, x and z), its height, its
	 * blocks in the order they're laid (bottom up, like materials together), and the spots it fills. On an old structure,
	 * {@code wreck} holds the columns round the footprint where the rest of that structure comes down too
	 * ({@link Ruins#wreck}); they're readied after the footprint's own. A street's stretch ({@link Streets}) has no
	 * rectangle: {@code cells} are its own columns, each at the height it's graded to, readied in order along it.
	 */
	public record Layout(Blueprint blueprint, String entry, BlockPos min, BlockPos max, int height, List<Op> ops, Set<BlockPos> filled, boolean plot,
		boolean ruins, List<BlockPos> wreck, List<BlockPos> cells) {
		/** A building's layout: its footprint is its rectangle. */
		public Layout(Blueprint blueprint, String entry, BlockPos min, BlockPos max, int height, List<Op> ops, Set<BlockPos> filled, boolean plot,
			boolean ruins, List<BlockPos> wreck) {
			this(blueprint, entry, min, max, height, ops, filled, plot, ruins, wreck, List.of());
		}

		/** A street's stretch: its columns are its own, not a rectangle's. */
		public boolean street() {
			return !this.cells.isEmpty();
		}

		public int width() {
			return this.max.getX() - this.min.getX() + 1;
		}

		public int depth() {
			return this.max.getZ() - this.min.getZ() + 1;
		}

		/** The columns readied before the building goes up: the footprint's, then the old structure's round it. */
		public int columns() {
			return this.footprint() + this.wreck.size();
		}

		/** The footprint's own columns (the first {@link #columns} are these). */
		public int footprint() {
			return this.street() ? this.cells.size() : this.width() * this.depth();
		}

		public BlockPos center() {
			if (this.street()) {
				// (a street's middle column, on it: its box's middle may be off it)
				return this.cells.get(this.cells.size() / 2);
			}
			return new BlockPos((this.min.getX() + this.max.getX()) / 2, this.min.getY(), (this.min.getZ() + this.max.getZ()) / 2);
		}

		/** Column {@code i} (prep goes column by column, row by row, then round the footprint on an old structure). */
		public BlockPos column(int i) {
			if (i >= this.footprint()) {
				return this.wreck.get(i - this.footprint());
			}
			if (this.street()) {
				return this.cells.get(i);
			}
			return new BlockPos(this.min.getX() + i % this.width(), this.min.getY(), this.min.getZ() + i / this.width());
		}
	}

	/** Where a building goes: its corner, how it's turned, and whether it's on an old structure to be torn down. */
	record Placing(BlockPos origin, Rotation rotation, double score, boolean ruins) {
	}

	/** A site's floor, and whether it stands on an old structure. */
	record Footing(int floor, boolean ruins) {
	}

	private static final Map<String, int[]> RINGS = new HashMap<>();
	/** (0.7.490) Builds that stand on the shore, by entry: {the blueprint row their water end starts at, the least of their columns over water}. */
	private static final Map<String, int[]> SHORE = new HashMap<>();
	/** Builds with a test of their own on top of the usual ones (a watermill's wheel must be over running water), by entry. */
	private static final Map<String, SiteTest> TESTS = new HashMap<>();

	/** A build's own test of a site that passed the usual ones: its blueprint at {@code origin} (floor height), turned. */
	@FunctionalInterface
	interface SiteTest {
		boolean ok(ServerLevel level, Blueprint bp, BlockPos origin, Rotation rotation);
	}
	/** (Andy's leather picks) builds kept downwind of the seat for their smell, and how many rings' worth the wrong side costs. */
	private static final java.util.Set<String> DOWNWIND = new java.util.HashSet<>();
	static final double DOWNWIND_WEIGHT = 4.0 * RING_WEIGHT;
	private static final Map<Integer, Map<Item, Integer>> NEEDS = new HashMap<>();
	/**
	 * How long one background plan may search in a tick (ns). A town with nowhere to build used to try every building,
	 * three designs each and up to {@link #MAX_CANDIDATES} sites a design, in a single tick: several hundred ms on the
	 * Deck, again every few minutes. Past this the search stops and goes on from there the next time ({@link #SEARCHES}).
	 */
	static final long BUDGET_NANOS = 8_000_000L;
	/** Ticks a search that ended with no site, or one not gone on with, is kept before it starts over (land and claims change). */
	static final long SEARCH_KEEP_TICKS = 2400L;
	/** Each faction's background search under way, or ended with no site, by faction and the building asked for. */
	private static final Map<String, Search> SEARCHES = new HashMap<>();
	/** Before the faction in a {@link #SEARCHES} key whose plan was asked for by force ({@link TownNeeds}, {@link StormCellars}). */
	private static final String FORCED = "forced|";
	private static final Map<Integer, Long> NEEDS_AT = new HashMap<>();

	private Planner() {
	}

	/** (Andy's leather picks) Builds of {@code entry} go up downwind of the seat where they can ({@link #DOWNWIND_WEIGHT}): a tannery's stink. */
	public static void setDownwind(String entry) {
		DOWNWIND.add(entry);
	}

	/** How far {@code center} lies upwind of {@code seat}: 0 straight downwind (the world's wind just now), 1 straight upwind. */
	static double upwind(BlockPos seat, BlockPos center) {
		double dx = center.getX() - seat.getX(), dz = center.getZ() - seat.getZ(), len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0) {
			return 0.5;
		}
		net.minecraft.world.phys.Vec3 way = com.jaymoskingdoms.sailing.Winds.way();
		return (1.0 - (dx * way.x + dz * way.z) / len) / 2.0;
	}

	/** Builds of {@code entry} (any faction type) go up between {@code min} and {@code max} blocks from the seat. */
	public static void setRings(String entry, int min, int max) {
		RINGS.put(entry, new int[] {min, max});
	}

	/**
	 * (0.7.490) Builds of {@code entry} stand on the shore: the blueprint's rows from {@code fromRow} on (drawn north, its
	 * head toward the seat) may lie over water, and at least {@code leastWet} of its columns must, its surface no higher
	 * than the floor and within {@link #LEVEL_TOLERANCE} below it. The rows before stand on dry ground as usual.
	 */
	public static void setShore(String entry, int fromRow, int leastWet) {
		SHORE.put(entry, new int[] {fromRow, leastWet});
	}

	/** Builds of {@code entry} also need {@code test} to pass where they go ({@link SiteTest}). */
	static void setSiteTest(String entry, SiteTest test) {
		TESTS.put(entry, test);
	}

	/** (0.7.490) Whether builds of {@code entry} stand partly over water (their builders don't fill under them). */
	static boolean shore(String entry) {
		return SHORE.containsKey(entry);
	}

	/** The settlement's size, for the catalogue's gates: its villagers and its folk. */
	public static int size(Faction faction) {
		return faction.holdings().population() + faction.holdings().staff();
	}

	/**
	 * It may start a project now: healthy, staffed, at peace, room for another project, no rubble left to clear
	 * ({@link Debris}), and no mine being dug unless its crew can spare the hands ({@link Mines#mayBuild}).
	 */
	static boolean ready(ServerLevel level, Faction f) {
		// (players' commissions are the crew's too, but not the town's own: HouseOrders)
		return HouseOrders.own(level.getServer(), f.id(), Works.of(level.getServer(), f.id()).projects()).size() < PROJECTS_AT_ONCE
			&& !Debris.busy(level.getServer(), f.id())
			&& Mines.mayBuild(level.getServer(), f)
			&& Economy.adequatePersonnel(f)
			&& Economy.atPeace(level.getServer(), f) && Economy.healthy(level, f);
	}

	/** The tavern: any settlement of {@link GuildTaverns#MIN_SIZE} or more builds one (Andy's taverns pick r2). */
	static final String TAVERN = "tavern";

	/** The catalogue entries it may build next (in growth order), whatever the site. */
	static List<Blueprint.Entry> eligible(MinecraftServer server, Faction f) {
		Works.Site works = Works.of(server, f.id());
		int size = size(f);
		List<Blueprint.Entry> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		// (0.7.488) plans its people gave it come first ({@link Commissions})
		for (Blueprint.Entry e : Commissions.next(server, f)) {
			if (seen.add(e.id())) {
				out.add(e);
			}
		}
		for (Blueprint.Entry e : Blueprint.catalogue(f.type())) {
			// (0.5.11) the wall goes up as a whole, round everything, once the rest is built ({@link Enclosure})
			if (Enclosure.piece(e.id())) {
				continue;
			}
			if (e.id().equals(HavenBuildings.RING) && !HavenBuildings.ringFor(server, f)) {
				// (0.7.441) only a Warrior-born or mixed haven builds a fighting ring
				continue;
			}
			if (e.id().equals(Temples.GREAT_TEMPLE) && !Temples.greatTempleFor(server, f)) {
				// (0.7.518) only the capital of a Faith-creed realm builds the great temple
				continue;
			}
			if (Library.unavailable(server, f, e.id())) {
				// a chapel, windmill or barn: only where a pattern book suits the land
				continue;
			}
			if (VpBuildings.unavailable(server, f, e.id())) {
				// a VillagersPlus job house it has none of for this land
				continue;
			}
			if (e.id().equals(Painters.STUDIO) && !Painters.mayBuild(server, f)) {
				// a painter's studio only in the wealthiest third of the realms
				continue;
			}
			StoreKind store = StoreKind.of(e.id());
			if (store != null && !store.mayBuild(server, f)) {
				// a storefront only of the kinds a place this size keeps
				continue;
			}
			if (e.id().equals(Modules.GREAT_HALL) && !Wealth.atLeast(server, f, Wealth.Tier.WEALTHY)) {
				// a great hall only for a wealthy kingdom (Dege: "they gotta flaunt it somehow")
				continue;
			}
			if (CampLayouts.skips(server, f, e.id())) {
				// (Andy's bigger camps pick m4) a camp on the open builds' layout raises their tents and walls, not our hide tents
				continue;
			}
			if (e.id().equals(CampPosts.PICKET)) {
				// (Andy's camp posts pick p3) a camp's picket goes up out past its land, where CampPosts sites it: never chosen here
				continue;
			}
			if (e.id().equals(SmelteryWork.CAMP_FORGE) && (!TownSmelteries.available() || !Camps.BARBARIAN.equals(Camps.kind(server, f.id())))) {
				// (Andy's smeltery pick w2) a rough smeltery only in a barbarian camp (Grim's or a plain one), with Powers in
				continue;
			}
			if (e.id().equals(Banks.ID) && !Banks.mayBuild(server, f)) {
				// a bank only where there's the trade for it: a market, and wealth or the Coin creed
				continue;
			}
			// (0.7.490) a haven's works by its blood and its size ({@link HavenGrowth})
			if (size >= e.minPopulation() && works.count(e.id()) < HavenGrowth.max(server, f, e.id(), Focus.max(server, f, e.id(), e.max())) && seen.add(e.id())) {
				out.add(e);
			} else if (e.id().equals("house") && HomelessNights.shortOf(f.id()) > 0 && seen.add(e.id())) {
				// ((w5) Andy's note, 2026-12-15: "there NEEDS to be enough beds for the inhabitants, more homes should be built
				// if necessary": while its people outnumber its beds, another house past the growth order's count, first)
				out.add(0, e);
			}
		}
		return out;
	}

	/**
	 * (0.5.11) Every building in {@code f}'s growth order but houses and the wall's own pieces is up to the most of it the
	 * order ever asks for: time for the wall ({@link Enclosure}).
	 */
	static boolean utilitiesDone(MinecraftServer server, Faction f) {
		Works.Site works = Works.of(server, f.id());
		Map<String, Integer> most = new HashMap<>();
		for (Blueprint.Entry e : Blueprint.catalogue(f.type())) {
			if (!e.id().equals("house") && !e.id().equals(TAVERN) && !e.id().equals(Banks.ID) && !e.id().equals(Modules.GREAT_HALL) && !Enclosure.piece(e.id()) && !HavenGrowth.isWork(e.id()) && e.minPopulation() < Integer.MAX_VALUE
				&& !(e.id().equals(HavenBuildings.RING) && !HavenBuildings.ringFor(server, f))
				&& !(e.id().equals(Temples.GREAT_TEMPLE) && !Temples.greatTempleFor(server, f)) && !Library.unavailable(server, f, e.id())
				&& !VpBuildings.isJob(e.id()) && StoreKind.of(e.id()) == null) {
				most.merge(e.id(), Focus.max(server, f, e.id(), e.max()), Math::max);
			}
		}
		for (Map.Entry<String, Integer> e : most.entrySet()) {
			if (e.getValue() > 0 && works.count(e.getKey()) < e.getValue()) {
				return false;
			}
		}
		return !most.isEmpty();
	}

	/** The catalogue entry {@code id} for this faction's type (or any type, if its own has none). */
	static Blueprint.@Nullable Entry entry(Faction f, String id) {
		if (Wings.ID.equals(id)) {
			// a wing on a standing building (never in a catalogue)
			return Wings.ENTRY;
		}
		if (Designs.isDesign(id)) {
			// (0.7.116) a player's own design
			return Designs.entry(id);
		}
		if (HousePlanner.isPlanned(id)) {
			// a house drawn with the planner for a player's commission
			return HousePlanner.entry(id);
		}
		for (Blueprint.Entry e : Blueprint.catalogue(f.type())) {
			if (e.id().equals(id)) {
				return e;
			}
		}
		for (FactionType type : FactionType.values()) {
			for (Blueprint.Entry e : Blueprint.catalogue(type)) {
				if (e.id().equals(id)) {
					return e;
				}
			}
		}
		return null;
	}

	/**
	 * Chooses the next building and its site and starts the project (plots first). {@code force} skips the economy's
	 * say (operators). Returns the project, or null if there's nothing to build or nowhere to put it.
	 */
	static Works.@Nullable Project plan(ServerLevel level, Faction f, boolean force, @Nullable String only) {
		return plan(level, f, force, only, Long.MAX_VALUE).project();
	}

	/**
	 * What a background plan came to: a project started, nothing (no building, or nowhere to put it), or {@code unfinished}:
	 * the time ran out mid-search, and the next call goes on where it stopped.
	 */
	record Result(Works.@Nullable Project project, boolean unfinished) {
		static final Result NONE = new Result(null, false);
		static final Result UNFINISHED = new Result(null, true);
	}

	/** Whether {@code faction}'s own planning has a background search to go on with. */
	static boolean searching(int faction) {
		String prefix = faction + "|";
		for (Map.Entry<String, Search> e : SEARCHES.entrySet()) {
			if (e.getKey().startsWith(prefix) && !e.getValue().ended) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@link #plan(ServerLevel, Faction, boolean, String)} that stops looking for a site once {@code deadline}
	 * ({@link System#nanoTime}) has passed, and goes on with the same search at the next call. A search is started over
	 * once the faction's works change or it's {@link #SEARCH_KEEP_TICKS} old.
	 */
	static Result plan(ServerLevel level, Faction f, boolean force, @Nullable String only, long deadline) {
		MinecraftServer server = level.getServer();
		if (!force && !ready(level, f) || FarRealms.finished(server, f)) {
			return Result.NONE;
		}
		Works.Site works = Works.of(server, f.id());
		// a lord's plot first
		for (Works.Plot plot : works.plots()) {
			if (plot.done() || works.projects().stream().anyMatch(p -> p.plot() == plot.id())) {
				continue;
			}
			List<Blueprint.Entry> choices = new ArrayList<>();
			if (plot.building().isPresent()) {
				Blueprint.Entry chosen = entry(f, plot.building().get());
				if (chosen != null) {
					choices.add(chosen);
				}
			} else {
				choices.addAll(eligible(server, f));
			}
			for (Blueprint.Entry e : choices) {
				if (only != null && !only.equals(e.id())) {
					continue;
				}
				// a few of its variants, then the plain design (the one a plot was measured for)
				for (int attempt = 0; attempt <= VARIANT_TRIES; attempt++) {
					long variant = attempt < VARIANT_TRIES ? variant(level, f, e.id(), attempt) : 0L;
					Placing at = onPlot(f, plot, e.maker().make(level, f, variant));
					if (at != null) {
						return new Result(start(level, f, e.id(), at, plot.id(), variant), false);
					}
				}
			}
		}
		if (only == null) {
			// (Villager Legion pick p2) the next stretch of a street, the lords' or the town's own, before anything new is sited
			Works.Project street = Streets.next(level, f);
			if (street != null) {
				return new Result(street, false);
			}
		}
		if (Wings.ID.equals(only)) {
			// a wing on a standing building, or nothing
			return wing(level, f, null);
		}
		List<Blueprint.Entry> choices = new ArrayList<>();
		if (only == null) {
			choices.addAll(eligible(server, f));
		} else if (entry(f, only) != null && !Enclosure.piece(only)) {
			choices.add(entry(f, only));
		}
		// (0.5.11) once every other kind of building is up to its full count, the builders wall the settlement in
		// (0.5.14) not a fiefdom: it lives to supply its overlord, not to hold out ({@link Focus})
		// (0.7.490) not a walled town past its first tier: its own rings wall it in ({@link WalledTowns})
		// nor a city the world ringed with a wall ({@link CityWalls})
		if (only == null && Focus.walled(server, f) && !WalledTowns.walled(server, f) && !CityWalls.ringed(level, f) && utilitiesDone(server, f)
			|| only != null && Enclosure.piece(only)) {
			Enclosure.Piece piece = Enclosure.next(level, f);
			Blueprint.Entry wallEntry = piece == null ? null : entry(f, piece.entry());
			if (piece != null && wallEntry != null) {
				return new Result(start(level, f, piece.entry(), new Placing(piece.origin(), piece.rotation(), 0.0, true), -1,
					variant(level, f, piece.entry(), 0)), false);
			}
		}
		// (a search asked for by force has its own place: {@link #searching} tells the crew's own planning to go on with its)
		String key = (force ? FORCED : "") + f.id() + "|" + only;
		long stamp = stamp(works);
		long now = level.getGameTime();
		Search s = SEARCHES.get(key);
		// (an unfinished search is let go only when the works change or it hasn't been gone on with for a while, never for
		// its age: one too big to end in the keeping time would otherwise start over for ever)
		if (deadline == Long.MAX_VALUE || s == null || s.stamp != stamp || now - s.touched >= SEARCH_KEEP_TICKS) {
			// now and then a room or two onto a standing building of the kind it would put up, not a new one ({@link Wings})
			if (only == null && !choices.isEmpty() && Wings.takes(choices.get(0).id())
				&& Math.floorMod(f.id() * 31L + works.built().size(), Wings.SHARE) == 0) {
				Result wing = wing(level, f, choices.get(0).id());
				if (wing.project() != null) {
					return wing;
				}
			}
			s = new Search(stamp, List.copyOf(choices), now);
			if (deadline != Long.MAX_VALUE) {
				SEARCHES.put(key, s);
			}
		}
		s.touched = s.ended ? s.touched : now;
		if (s.ended) {
			return Result.NONE;
		}
		for (; s.choice < s.choices.size(); s.choice++, s.attempt = 0, s.site = null) {
			Blueprint.Entry e = s.choices.get(s.choice);
			for (; s.attempt < VARIANT_TRIES; s.attempt++, s.site = null) {
				long variant = variant(level, f, e.id(), s.attempt);
				if (s.site == null) {
					s.site = new SiteSearch(level, f, e.id(), e.maker().make(level, f, variant));
				}
				if (!s.site.run(level, f, deadline)) {
					return Result.UNFINISHED;
				}
				if (s.site.best != null && !s.site.stillFits(level, f)) {
					// (claimed by another faction while this search went on over several ticks: look again for this design)
					s.attempt--;
					continue;
				}
				if (s.site.best != null) {
					SEARCHES.remove(key);
					return new Result(start(level, f, e.id(), s.site.best, -1, variant), false);
				}
			}
		}
		if (only == null && !s.choices.isEmpty() && CityWalls.ringed(level, f)) {
			// (nowhere left inside its city wall: it's full, and raises a ring outside it, WalledTowns)
			WalledTowns.cramped(level, f);
		}
		// (kept, ended, so a Master Builder's pick with no site doesn't search all over again before the rest each time;
		// it's looked through afresh once it has been ended for the keeping time)
		s.ended = true;
		s.touched = now;
		// nothing new to build, or nowhere left to put it: a wing on a standing building instead ({@link Wings})
		return only == null ? wing(level, f, null) : Result.NONE;
	}

	/** A wing started on one of {@code f}'s standing buildings ({@code host}'s kind, if given), or nothing if none fits. */
	private static Result wing(ServerLevel level, Faction f, @Nullable String host) {
		Wings.Fit fit = Wings.find(level, f, host);
		return fit == null ? Result.NONE : new Result(start(level, f, Wings.ID, fit.at(), -1, fit.variant()), false);
	}

	/**
	 * What a kept search hangs on: the faction's works (the designs tried depend on them). The buildings it chooses among
	 * are the ones it began with: a town grown by a villager meanwhile doesn't start it over.
	 */
	private static long stamp(Works.Site works) {
		return works.built().size() * 31L + works.projects().size() * 961L + works.plots().size() * 29791L;
	}

	/** A background plan's place in its choices: the building, its design try, and that design's site search. */
	private static final class Search {
		final long stamp;
		final List<Blueprint.Entry> choices;
		/** When it was last gone on with, or when it ended. */
		long touched;
		int choice, attempt;
		@Nullable SiteSearch site;
		boolean ended;

		Search(long stamp, List<Blueprint.Entry> choices, long touched) {
			this.stamp = stamp;
			this.choices = choices;
			this.touched = touched;
		}
	}

	/**
	 * (0.5.7) The variant of {@code f}'s next {@code entry}: different for every building it puts up (and every world),
	 * never 0 (the plain design). {@code attempt} gives the alternatives tried when one doesn't fit anywhere.
	 */
	static long variant(ServerLevel level, Faction f, String entry, int attempt) {
		Works.Site works = Works.of(level.getServer(), f.id());
		long v = level.getSeed() * 0x9E3779B97F4A7C15L + f.id() * 0xC2B2AE3D27D4EB4FL + entry.hashCode() * 0x165667B19E3779F9L
			+ (works.built().size() + works.projects().size()) * 0x27D4EB2F165667C5L + attempt * 0x94D049BB133111EBL;
		v ^= v >>> 31;
		v *= 0xBF58476D1CE4E5B9L;
		v ^= v >>> 29;
		// (0.7.521) a trade's building may be CTOV's (every second try), marked so older ones keep their look
		// (0.7.629) or Dungeons and Taverns' ({@link DntBuildings})
		// or a pattern book's ({@link Library})
		// (or the 5x5 method's: Modules)
		// (a tavern's first two tries: the adventurers' guild's, at the settlement's tier: GuildTaverns)
		return GuildTaverns.tag(level, f, entry,
			Modules.tag(entry, Library.tag(entry, DntBuildings.tag(entry, CtovHalls.tag(entry, v == 0L ? 1L : v, attempt), attempt), attempt), attempt), attempt);
	}

	/**
	 * Starts {@code entry} at {@code origin} (its corner at floor height), turned by {@code rotation}, on open ground chosen
	 * elsewhere than this planner's rings (a camp's outer picket: {@link CampPosts}).
	 */
	static Works.Project startAt(ServerLevel level, Faction f, String entry, BlockPos origin, Rotation rotation) {
		return start(level, f, entry, new Placing(origin, rotation, 0.0, false), -1, variant(level, f, entry, 0));
	}

	private static Works.Project start(ServerLevel level, Faction f, String entry, Placing at, int plot, long variant) {
		Works.Project project = new Works.Project(entry, at.origin(), at.rotation(), Works.STAKE, 0, Map.of(), List.of(), plot, level.getGameTime(),
			at.ruins(), variant);
		Works.update(level.getServer(), f.id(), s -> {
			List<Works.Project> list = new ArrayList<>(s.projects());
			list.add(project);
			return s.withProjects(list);
		});
		NEEDS.remove(f.id());
		JaymosKingdoms.LOGGER.info("{} begins a {} at {} ({})", f.name(), entry, at.origin(),
			plot >= 0 ? "on plot " + plot : at.ruins() ? "over an old structure" : "open ground");
		return project;
	}

	// ---- layouts --------------------------------------------------------------------------------------------------

	/** The footprint's size turned by {@code rotation}: {width, depth}. */
	static int[] turned(Blueprint bp, Rotation rotation) {
		return rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90 ? new int[] {bp.depth(), bp.width()}
			: new int[] {bp.width(), bp.depth()};
	}

	/** Where a blueprint's offset lands, turned by {@code rotation} inside its footprint (its door, drawn north, faces the rotation's way). */
	static BlockPos turn(Blueprint bp, BlockPos offset, Rotation rotation) {
		int x = offset.getX(), z = offset.getZ(), w = bp.width(), d = bp.depth();
		return switch (rotation) {
			case CLOCKWISE_90 -> new BlockPos(d - 1 - z, offset.getY(), x);
			case CLOCKWISE_180 -> new BlockPos(w - 1 - x, offset.getY(), d - 1 - z);
			case COUNTERCLOCKWISE_90 -> new BlockPos(z, offset.getY(), w - 1 - x);
			default -> offset;
		};
	}

	/** The rotation that turns a door drawn facing north to face {@code way}. */
	static Rotation facing(Direction way) {
		return switch (way) {
			case EAST -> Rotation.CLOCKWISE_90;
			case SOUTH -> Rotation.CLOCKWISE_180;
			case WEST -> Rotation.COUNTERCLOCKWISE_90;
			default -> Rotation.NONE;
		};
	}

	/** Lays {@code bp} out at {@code origin}, turned: its blocks bottom up, each layer's blocks of one material together. */
	static Layout layout(ServerLevel level, Faction f, String entry, Blueprint bp, BlockPos origin, Rotation rotation, boolean plot, boolean ruins) {
		int[] size = turned(bp, rotation);
		List<Op> ops = new ArrayList<>();
		Set<BlockPos> filled = new HashSet<>();
		for (Blueprint.Placement pl : bp.blocks()) {
			BlockPos at = origin.offset(turn(bp, pl.offset(), rotation));
			BlockState state = pl.state().rotate(rotation);
			ops.add(new Op(at, state, Materials.cost(level, f, state)));
			filled.add(at);
		}
		// bottom up; within a layer, one material after another (a load goes further)
		ops.sort((a, b) -> {
			int y = Integer.compare(a.pos().getY(), b.pos().getY());
			if (y != 0) {
				return y;
			}
			String ka = a.cost() == null ? "" : Materials.key(a.cost().item());
			String kb = b.cost() == null ? "" : Materials.key(b.cost().item());
			return ka.compareTo(kb);
		});
		BlockPos max = origin.offset(size[0] - 1, 0, size[1] - 1);
		boolean onRuins = ruins && !plot;
		List<BlockPos> wreck = List.of();
		if (onRuins) {
			// the rest of the old structure comes down with it (none if it now reaches too far: the footprint alone, as before)
			List<BlockPos> round = Ruins.wreck(level, origin.getX(), origin.getZ(), max.getX(), max.getZ(), origin.getY(),
				origin.getY() + bp.height() + CLEARANCE, kept(level.getServer()));
			wreck = round == null ? List.of() : List.copyOf(round);
		}
		return new Layout(bp, entry, origin, max, bp.height(), List.copyOf(ops), filled, plot, onRuins, wreck);
	}

	/** Every building finished and every plot marked, of every faction ({minX, minZ, maxX, maxZ}): never torn down round a new one. */
	static List<int[]> kept(MinecraftServer server) {
		List<int[]> out = new ArrayList<>(WalledTowns.raised(server));
		// (and every player's commissioned house)
		out.addAll(HouseOrders.boxes(server));
		for (Works.Site site : Works.all(server).values()) {
			for (Works.Built b : site.built()) {
				out.add(new int[] {b.min().getX(), b.min().getZ(), b.max().getX(), b.max().getZ()});
			}
			for (Works.Plot p : site.plots()) {
				out.add(new int[] {p.min().getX(), p.min().getZ(), p.max().getX(), p.max().getZ()});
			}
		}
		return out;
	}

	// ---- sites ----------------------------------------------------------------------------------------------------

	/** Fits {@code bp} on a lord's plot, centred, its door to the seat if it fits that way (a design as built). Null if it doesn't fit. */
	static @Nullable Placing onPlot(Faction f, Works.Plot plot, Blueprint bp) {
		BlockPos mid = new BlockPos((plot.min().getX() + plot.max().getX()) / 2, plot.min().getY(), (plot.min().getZ() + plot.max().getZ()) / 2);
		// (0.7.116) a player's design stands as it was built, if it fits that way
		Rotation best = Designs.isDesign(bp.id()) ? Rotation.NONE
			: facing(Direction.getApproximateNearest(f.seat().getX() - mid.getX(), 0, f.seat().getZ() - mid.getZ()));
		List<Rotation> order = new ArrayList<>(List.of(best, best.getRotated(Rotation.CLOCKWISE_90), best.getRotated(Rotation.CLOCKWISE_180),
			best.getRotated(Rotation.COUNTERCLOCKWISE_90)));
		for (Rotation r : order) {
			int[] size = turned(bp, r);
			if (size[0] <= plot.width() && size[1] <= plot.depth()) {
				BlockPos origin = new BlockPos(plot.min().getX() + (plot.width() - size[0]) / 2, plot.min().getY(),
					plot.min().getZ() + (plot.depth() - size[1]) / 2);
				return new Placing(origin, r, 0, false);
			}
		}
		return null;
	}

	/** Half a footprint ({@code size}: width, depth) toward {@code way}: from its middle to its front. */
	private static double frontDepth(Direction way, int[] size) {
		return (way.getAxis() == Direction.Axis.X ? size[0] : size[1]) / 2.0;
	}

	/** How far out its land reaches from the seat. */
	static int landRadius(Faction f) {
		if (f.claims().isEmpty()) {
			return NO_LAND_RADIUS;
		}
		double far = 0;
		for (long packed : f.claims()) {
			ChunkPos c = ChunkPos.unpack(packed);
			double dx = c.getMiddleBlockX() - f.seat().getX();
			double dz = c.getMiddleBlockZ() - f.seat().getZ();
			far = Math.max(far, Math.sqrt(dx * dx + dz * dz));
		}
		return (int)Math.min(MAX_RADIUS, far);
	}

	/** The best open site for {@code bp} in {@code f}'s land, ring by ring out from the seat; null if none. */
	static @Nullable Placing site(ServerLevel level, Faction f, String entry, Blueprint bp) {
		SiteSearch search = new SiteSearch(level, f, entry, bp);
		search.run(level, f, Long.MAX_VALUE);
		return search.best;
	}

	/**
	 * {@link #site}'s search, ring by ring out from the seat, able to stop when its time is up and go on from the same
	 * site at the next {@link #run}. What other factions have claimed is read afresh at each run.
	 */
	static final class SiteSearch {
		private final Blueprint bp;
		private final int @Nullable [] shore;
		private final @Nullable SiteTest test;
		private final int reach;
		private final Palette palette;
		private final double start;
		private final boolean downwind;
		private int r, ringIndex, i, candidates, firstRing = -1;
		private boolean done;
		private int runs;
		@Nullable Placing best;

		SiteSearch(ServerLevel level, Faction f, String entry, Blueprint bp) {
			this.bp = bp;
			int[] rings = RINGS.getOrDefault(entry, new int[] {RING_MIN, MAX_RADIUS});
			this.shore = SHORE.get(entry);
			this.test = TESTS.get(entry);
			this.downwind = DOWNWIND.contains(entry);
			this.reach = Math.min(rings[1], landRadius(f));
			this.palette = Palette.at(level, f.seat());
			this.start = (f.id() * 0.618) % 1.0 * Math.PI * 2.0;
			this.r = Math.max(rings[0], SEAT_CLEAR + Math.max(bp.width(), bp.depth()));
		}

		/**
		 * Looks on until the search is done (true; {@link #best} is the answer) or {@code deadline} has passed (false;
		 * call again). At least one site is looked at each run, so it always gets further.
		 */
		boolean run(ServerLevel level, Faction f, long deadline) {
			if (done) {
				return true;
			}
			runs++;
			List<int[]> taken = taken(level, f);
			Works.Site works = Works.of(level.getServer(), f.id());
			// (a city the world ringed with a wall keeps its builders inside it too: WalledTowns.plannable)
			boolean town = WalledTowns.walled(level.getServer(), f) || CityWalls.ringed(level, f);
			boolean looked = false;
			for (; r <= reach; r += RING_STEP, ringIndex++, i = 0) {
				if (firstRing >= 0 && ringIndex > firstRing + RING_LOOKAHEAD) {
					break;
				}
				int angles = Math.max(MIN_ANGLES, (int)(Math.PI * 2.0 * r / ANGLE_SPACING));
				for (; i < angles && candidates < MAX_CANDIDATES; i++) {
					if (looked && System.nanoTime() > deadline) {
						return false;
					}
					looked = true;
					double a = start + (i + (ringIndex % 2) * 0.5) / angles * Math.PI * 2.0;
					BlockPos center = f.seat().offset((int)Math.round(Math.cos(a) * r), 0, (int)Math.round(Math.sin(a) * r));
					if (!com.jaymoskingdoms.Loaded.made(level, center)) {
						continue;
					}
					candidates++;
					// (Villager Legion pick p2) by a street, its door faces the street; else the seat
					Streets.Front front = Streets.front(level.getServer(), f, center, STREET_REACH);
					Rotation rotation = facing(front != null ? front.way()
						: Direction.getApproximateNearest(f.seat().getX() - center.getX(), 0, f.seat().getZ() - center.getZ()));
					int[] size = turned(bp, rotation);
					BlockPos corner = center.offset(-size[0] / 2, 0, -size[1] / 2);
					// (0.7.490) a walled town's builders keep inside its newest wall and off its band's plots, whatever rectangle it had
					if (town ? !WalledTowns.plannable(level, f, corner.getX() - GAP, corner.getZ() - GAP, corner.getX() + size[0] + GAP,
						corner.getZ() + size[1] + GAP) : !Enclosure.inside(works, corner.getX() - GAP, corner.getZ() - GAP, corner.getX() + size[0] + GAP,
						corner.getZ() + size[1] + GAP)) {
						continue;
					}
					Footing footing = check(level, f, corner, size[0], size[1], bp.height(), taken, rotation, bp.depth(), shore);
					if (footing == null || test != null && !test.ok(level, bp, corner.atY(footing.floor()), rotation)) {
						continue;
					}
					int floor = footing.floor();
					// (a site fronting a street, its yard {@link #STREET_YARD} deep, beats one by a path, which beats one by neither)
					double way = front != null ? Math.abs(front.distance() - frontDepth(front.way(), size) - STREET_YARD) * STREET_WEIGHT
						: road(level, palette, corner.atY(floor), size[0], size[1]);
					double score = ringIndex * RING_WEIGHT + way
						+ Math.abs(floor - f.seat().getY()) * ELEVATION_WEIGHT
						+ (footing.ruins() ? RUINS_PENALTY : 0.0) + (downwind ? upwind(f.seat(), center) * DOWNWIND_WEIGHT : 0.0);
					if (best == null || score < best.score()) {
						best = new Placing(corner.atY(floor), rotation, score, footing.ruins());
					}
					// (only natural ground ends the search: old structures nearer in are weighed against it)
					if (firstRing < 0 && !footing.ruins()) {
						firstRing = ringIndex;
					}
				}
			}
			done = true;
			return true;
		}

		/**
		 * Whether {@link #best} still fits: a search that ran over several ticks checked it against what was claimed then,
		 * and another faction may have staked the ground since. One that ran in one go needs no second look.
		 */
		boolean stillFits(ServerLevel level, Faction f) {
			if (best == null || runs <= 1) {
				return best != null;
			}
			int[] size = turned(bp, best.rotation());
			// (check reads only land made and loaded, and turns the site down otherwise)
			return check(level, f, best.origin(), size[0], size[1], bp.height(), taken(level, f), best.rotation(), bp.depth(), shore) != null
				&& (test == null || test.ok(level, bp, best.origin(), best.rotation()));
		}
	}

	/**
	 * Every footprint already spoken for (all factions' buildings, projects and plots, and (0.7.490) every walled town's
	 * raised band buildings, {@link WalledTowns#raised}), as {minX, minZ, maxX, maxZ}.
	 */
	static List<int[]> taken(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		List<int[]> out = new ArrayList<>(WalledTowns.raised(server));
		// (players' commissioned houses, set, going up or handed over)
		out.addAll(HouseOrders.boxes(server));
		// (the ground a camp on the open builds' layout keeps for the pieces it hasn't built yet: CampLayouts)
		out.addAll(CampLayouts.reserved(level));
		for (var e : Works.all(server).entrySet()) {
			Faction owner = Factions.get(server, e.getKey());
			for (Works.Built b : e.getValue().built()) {
				out.add(new int[] {b.min().getX(), b.min().getZ(), b.max().getX(), b.max().getZ()});
			}
			for (Works.Plot p : e.getValue().plots()) {
				out.add(new int[] {p.min().getX(), p.min().getZ(), p.max().getX(), p.max().getZ()});
			}
			if (owner == null) {
				continue;
			}
			for (Works.Project p : e.getValue().projects()) {
				// (a street's stretch has no footprint: its columns are kept off by Streets#crosses)
				if (Streets.ID.equals(p.entry())) {
					continue;
				}
				Layout l = Construction.layout(level, owner, p);
				if (l != null) {
					out.add(new int[] {l.min().getX(), l.min().getZ(), l.max().getX(), l.max().getZ()});
				}
			}
		}
		return out;
	}

	/**
	 * Whether a footprint ({@code w} x {@code d} from {@code corner}) can be built on: in the faction's land, clear of
	 * the seat and of everything taken, every column (and the margin round it) natural ground, dry, level within
	 * {@link #LEVEL_TOLERANCE}, and open air above. A column may instead stand on an old structure ({@link Ruins}): its
	 * ground is then the land under the structure, and the structure's blocks above count as open (they'll be torn
	 * down), unless the site is {@link Ruins#guarded} or has a bell. Returns the floor height (the median ground block)
	 * and whether it's on an old structure, or null. (0.7.490) With {@code shore} (see {@link #setShore}), the rows of the
	 * blueprint ({@code depth} deep, turned by {@code rotation}) from its water end on may lie over water instead.
	 */
	static @Nullable Footing check(ServerLevel level, Faction f, BlockPos corner, int w, int d, int height, List<int[]> taken, Rotation rotation,
		int depth, int @Nullable [] shore) {
		int x0 = corner.getX(), z0 = corner.getZ(), x1 = x0 + w - 1, z1 = z0 + d - 1;
		// in its land
		for (int[] c : new int[][] {{x0 - MARGIN, z0 - MARGIN}, {x1 + MARGIN, z0 - MARGIN}, {x0 - MARGIN, z1 + MARGIN}, {x1 + MARGIN, z1 + MARGIN}}) {
			BlockPos at = new BlockPos(c[0], 0, c[1]);
			if (f.claims().isEmpty() ? f.seat().atY(0).distSqr(at) > (double)NO_LAND_RADIUS * NO_LAND_RADIUS : !f.claims(ChunkPos.containing(at))) {
				return null;
			}
		}
		// clear of the seat
		int sx = f.seat().getX(), sz = f.seat().getZ();
		if (sx >= x0 - SEAT_CLEAR && sx <= x1 + SEAT_CLEAR && sz >= z0 - SEAT_CLEAR && sz <= z1 + SEAT_CLEAR) {
			return null;
		}
		// clear of everything taken
		for (int[] t : taken) {
			if (x0 - GAP <= t[2] && x1 + GAP >= t[0] && z0 - GAP <= t[3] && z1 + GAP >= t[1]) {
				return null;
			}
		}
		// and off the streets, laid or planned, a block's yard between ({@link Streets})
		if (Streets.crosses(level.getServer(), x0 - MARGIN, z0 - MARGIN, x1 + MARGIN, z1 + MARGIN)) {
			return null;
		}
		// the ground (a margin column over an old structure is left as it stands, and not looked over)
		int[] grounds = new int[(w + 2 * MARGIN) * (d + 2 * MARGIN)];
		List<Integer> inside = new ArrayList<>(), surfaces = new ArrayList<>();
		boolean ruins = false;
		int n = 0;
		for (int x = x0 - MARGIN; x <= x1 + MARGIN; x++) {
			for (int z = z0 - MARGIN; z <= z1 + MARGIN; z++) {
				BlockPos column = new BlockPos(x, 0, z);
				if (!com.jaymoskingdoms.Loaded.made(level, column)) {
					return null;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				BlockState ground = level.getBlockState(top.below());
				boolean margin = x < x0 || x > x1 || z < z0 || z > z1;
				int at;
				boolean wet = false;
				if (!level.getFluidState(top).isEmpty() || !level.getFluidState(top.below()).isEmpty()) {
					// (0.7.490) only a shore build's water end may lie over water, and only open water
					if (shore == null || row(rotation, x - x0, z - z0, depth) < shore[0] || !level.getFluidState(top).isEmpty()
						|| !level.getFluidState(top.below()).is(FluidTags.WATER)) {
						return null;
					}
					at = top.getY() - 1;
					wet = true;
					if (!margin) {
						surfaces.add(at);
					}
				} else if (Storehouse.ground(ground) || (margin && road(ground, null))) {
					at = top.getY() - 1;
				} else if (Ruins.inPiece(level, top.below())) {
					if (margin) {
						at = Integer.MIN_VALUE;
					} else {
						Integer under = underRuins(level, top.below());
						if (under == null) {
							return null;
						}
						at = under;
						ruins = true;
					}
				} else {
					return null;
				}
				grounds[n++] = at;
				if (!margin && !wet) {
					inside.add(at);
				}
			}
		}
		if (inside.isEmpty() || shore != null && surfaces.size() < shore[1]) {
			return null;
		}
		inside.sort(Integer::compare);
		int floor = inside.get(inside.size() / 2);
		// keep surface builds on the settlement's ground level (only cellars and mineshafts go deep)
		int seatY = f.seat().getY();
		if (floor < seatY - MAX_BELOW_SEAT || floor > seatY + MAX_ABOVE_SEAT) {
			return null;
		}
		for (int g : inside) {
			if (Math.abs(g - floor) > LEVEL_TOLERANCE) {
				return null;
			}
		}
		for (int g : surfaces) {
			if (g > floor || floor - g > LEVEL_TOLERANCE) {
				return null;
			}
		}
		if (nearRavine(level, x0, z0, x1, z1, floor, shore != null)
			|| !walkableApproach(level, f.seat(), new BlockPos((x0 + x1) / 2, floor, (z0 + z1) / 2))) {
			return null;
		}
		// open air above (no trees, nothing built): plants, snow and air only; or an old structure's blocks to tear down
		n = 0;
		for (int x = x0 - MARGIN; x <= x1 + MARGIN; x++) {
			for (int z = z0 - MARGIN; z <= z1 + MARGIN; z++) {
				int ground = grounds[n++];
				if (ground == Integer.MIN_VALUE) {
					continue;
				}
				boolean margin = x < x0 || x > x1 || z < z0 || z > z1;
				for (int y = ground + 1; y <= floor + height + CLEARANCE; y++) {
					BlockPos at = new BlockPos(x, y, z);
					BlockState state = level.getBlockState(at);
					if (state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty())) {
						continue;
					}
					if (!state.is(Blocks.BELL) && Ruins.inPiece(level, at) && (margin || Ruins.tearable(level, at, state))) {
						ruins |= !margin;
						continue;
					}
					return null;
				}
			}
		}
		if (ruins) {
			// the whole of the old structure comes down, not just what's in the footprint: it must be small enough, and
			// nothing round it that mustn't be cleared
			List<BlockPos> wreck = Ruins.wreck(level, x0, z0, x1, z1, floor, floor + height + CLEARANCE, taken);
			if (wreck == null) {
				return null;
			}
			int wx0 = x0, wz0 = z0, wx1 = x1, wz1 = z1;
			for (BlockPos c : wreck) {
				wx0 = Math.min(wx0, c.getX());
				wz0 = Math.min(wz0, c.getZ());
				wx1 = Math.max(wx1, c.getX());
				wz1 = Math.max(wz1, c.getZ());
			}
			if (Ruins.guarded(level, wx0, wz0, wx1, wz1, floor - LEVEL_TOLERANCE, floor + height + CLEARANCE)) {
				return null;
			}
		}
		return new Footing(floor, ruins);
	}

	/**
	 * Whether the footprint sits inside a ravine/chasm or perched on a steep drop-off that NPCs cannot safely descend
	 * or climb out of: checks the surrounding rim for sheer drops and scans eight compass lines for enclosing canyon walls.
	 */
	static boolean nearRavine(ServerLevel level, int x0, int z0, int x1, int z1, int floor, boolean allowWater) {
		int steepDrops = 0;
		for (int x = x0 - RAVINE_RING; x <= x1 + RAVINE_RING; x++) {
			for (int z = z0 - RAVINE_RING; z <= z1 + RAVINE_RING; z++) {
				if (x >= x0 && x <= x1 && z >= z0 && z <= z1) {
					continue;
				}
				boolean immediate = x >= x0 - MARGIN && x <= x1 + MARGIN && z >= z0 - MARGIN && z <= z1 + MARGIN;
				// sample every other block on the outer ring to keep checks cheap
				if (!immediate && ((x - x0) & 1) != 0 && ((z - z0) & 1) != 0) {
					continue;
				}
				BlockPos col = new BlockPos(x, 0, z);
				if (!com.jaymoskingdoms.Loaded.made(level, col)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col);
				if (allowWater && !level.getFluidState(top.below()).isEmpty()) {
					continue;
				}
				int drop = floor - (top.getY() - 1);
				if (immediate && drop > CHASM_DROP) {
					return true;
				}
				if (drop > RAVINE_DROP && ++steepDrops > RAVINE_MAX_DROPS) {
					return true;
				}
			}
		}
		// canyon-floor check: if steep walls enclose the site on 3+ sides, it is down inside a ravine or sinkhole
		int cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
		int halfW = Math.max(1, (x1 - x0) / 2) + 1, halfD = Math.max(1, (z1 - z0) / 2) + 1;
		int highSides = 0;
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
		for (int[] dir : dirs) {
			for (int step = 2; step <= CANYON_SCAN; step += 2) {
				BlockPos probe = new BlockPos(cx + dir[0] * (halfW + step), 0, cz + dir[1] * (halfD + step));
				if (!com.jaymoskingdoms.Loaded.made(level, probe)) {
					break;
				}
				BlockPos probeTop = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe);
				// (only the land itself makes a canyon wall: a house, a town wall or a tree trunk is no cliff)
				if (!Storehouse.ground(level.getBlockState(probeTop.below()))) {
					continue;
				}
				int y = probeTop.getY() - 1;
				if (y - floor >= CANYON_WALL) {
					highSides++;
					break;
				}
			}
			if (highSides >= CANYON_SIDES) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a builder can walk from {@code from} to {@code to} along the land without meeting a sheer ravine drop or
	 * cliff face steeper than {@link Ledges#SAFE_DROP} a sample (unless a road or bridge crosses it). Only the land itself
	 * is read: a column topped by a building, a wall, a tree trunk or water is passed over, and the next piece of open
	 * ground is measured against the last one seen, a sample's worth of drop allowed for each sample between them.
	 */
	static boolean walkableApproach(ServerLevel level, BlockPos from, BlockPos to) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
		double dist = Math.hypot(dx, dz);
		if (dist < APPROACH_STEP * 2.0) {
			return true;
		}
		int steps = (int)Math.ceil(dist / APPROACH_STEP);
		int prevY = Integer.MIN_VALUE;
		int since = 0;
		for (int s = 0; s <= steps; s++) {
			double t = (double)s / steps;
			BlockPos col = new BlockPos((int)Math.round(from.getX() + dx * t), 0, (int)Math.round(from.getZ() + dz * t));
			if (!com.jaymoskingdoms.Loaded.made(level, col)) {
				return false;
			}
			since++;
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col);
			int y = top.getY() - 1;
			BlockState surface = level.getBlockState(top.below());
			if (road(surface, null)) {
				// (a road or bridge is a way across, whatever the land does under it)
				prevY = y;
				since = 0;
				continue;
			}
			if (!level.getFluidState(top.below()).isEmpty() || !Storehouse.ground(surface)) {
				continue;
			}
			if (prevY != Integer.MIN_VALUE && Math.abs(y - prevY) > Ledges.SAFE_DROP * since) {
				return false;
			}
			prevY = y;
			since = 0;
		}
		return true;
	}

	/** (0.7.490) Which row of a {@code depth}-deep blueprint, turned by {@code rotation}, the footprint's column at {@code (x, z)} is. */
	private static int row(Rotation rotation, int x, int z, int depth) {
		return switch (rotation) {
			case CLOCKWISE_90 -> depth - 1 - x;
			case CLOCKWISE_180 -> depth - 1 - z;
			case COUNTERCLOCKWISE_90 -> x;
			default -> z;
		};
	}

	/**
	 * The land's own ground under an old structure's block at {@code from} (looking down through the structure, at most
	 * {@link Ruins#GROUND_SCAN}); null if there's none, or a street or something not the structure's is in the way.
	 */
	private static @Nullable Integer underRuins(ServerLevel level, BlockPos from) {
		for (int dy = 0; dy <= Ruins.GROUND_SCAN; dy++) {
			BlockPos at = from.below(dy);
			BlockState state = level.getBlockState(at);
			if (state.is(Blocks.DIRT_PATH)) {
				return null;
			}
			if (Storehouse.ground(state)) {
				return at.getY();
			}
			if (!(state.isAir() || state.canBeReplaced() || Ruins.inPiece(level, at))) {
				return null;
			}
		}
		return null;
	}

	/** A road or path block (a village's dirt path, or the realm's own road stone). */
	static boolean road(BlockState state, @Nullable Palette palette) {
		return state.is(Blocks.DIRT_PATH) || (palette != null && state.is(palette.path().getBlock()));
	}

	/** How far the nearest road is from the footprint's edge (a penalty if there's none within {@link #ROAD_REACH}). */
	private static double road(ServerLevel level, Palette palette, BlockPos corner, int w, int d) {
		int x0 = corner.getX(), z0 = corner.getZ(), x1 = x0 + w - 1, z1 = z0 + d - 1;
		int best = Integer.MAX_VALUE;
		for (int x = x0 - ROAD_REACH; x <= x1 + ROAD_REACH; x += ROAD_STEP) {
			for (int z = z0 - ROAD_REACH; z <= z1 + ROAD_REACH; z += ROAD_STEP) {
				int dx = Math.max(0, Math.max(x0 - x, x - x1));
				int dz = Math.max(0, Math.max(z0 - z, z - z1));
				int dist = Math.max(dx, dz);
				if (dist == 0 || dist >= best) {
					continue;
				}
				BlockPos column = new BlockPos(x, 0, z);
				if (!com.jaymoskingdoms.Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (road(level.getBlockState(top.below()), palette)) {
					best = dist;
				}
			}
		}
		return best == Integer.MAX_VALUE ? NO_ROAD_PENALTY : best;
	}

	// ---- the economy's view -------------------------------------------------------------------------------------

	/**
	 * What {@code f}'s next building needs ({@link Economy#nextNeeds}): what's left of the project under way (less what's
	 * already on site), or all of the next building in its growth order. Empty when it has nothing left to build.
	 */
	static Map<Item, Integer> needs(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		Long at = NEEDS_AT.get(f.id());
		if (at != null && now - at < NEEDS_CACHE_TICKS && NEEDS.containsKey(f.id())) {
			return NEEDS.get(f.id());
		}
		Map<Item, Integer> needs = compute(level, f);
		NEEDS.put(f.id(), needs);
		NEEDS_AT.put(f.id(), now);
		return needs;
	}

	private static Map<Item, Integer> compute(ServerLevel level, Faction f) {
		MinecraftServer server = level.getServer();
		List<Works.Project> projects = HouseOrders.own(server, f.id(), Works.of(server, f.id()).projects());
		if (!projects.isEmpty()) {
			return Construction.remaining(level, f, projects.getFirst());
		}
		List<Blueprint.Entry> next = eligible(server, f);
		if (next.isEmpty()) {
			return Map.of();
		}
		Blueprint bp = next.getFirst().maker().make(level, f, variant(level, f, next.getFirst().id(), 0));
		List<BlockState> states = new ArrayList<>();
		for (Blueprint.Placement pl : bp.blocks()) {
			states.add(pl.state());
		}
		return new LinkedHashMap<>(Materials.total(level, f, states));
	}

	static void forget(int faction) {
		NEEDS.remove(faction);
		NEEDS_AT.remove(faction);
		SEARCHES.keySet().removeIf(k -> k.startsWith(faction + "|") || k.startsWith(FORCED + faction + "|"));
	}

	static void clear() {
		NEEDS.clear();
		NEEDS_AT.clear();
		SEARCHES.clear();
	}
}
