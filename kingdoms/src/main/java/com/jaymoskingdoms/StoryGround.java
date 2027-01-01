package com.jaymoskingdoms;

import com.jaymoskingdoms.remnants.Element;
import com.jaymoskingdoms.remnants.Monoliths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.228, Andy: "I need you to generate whatever is required for the player to choose any of the options") What a life
 * story's start needs, made when the world hasn't got it yet, so no start falls back to the wild: a realm's capital (a
 * new world has none till someone walks up to a village's bell), a barbarian camp, a monolith, a harbour for a whaler.
 * A capital or a harbour needs its land loaded and ticking, so those are made over a few seconds while the player waits.
 */
public final class StoryGround {
	/** Chunks kept loaded round a place being made (it ticks two short of this: 128 blocks, past a harbour's search). */
	static final int TICKET_RADIUS = 10;
	/** How often a waiting job tries again, and how long before it settles for less (a citadel, the wild). */
	static final int TRY_EVERY = 20, GIVE_UP_TICKS = 1800;
	/**
	 * How long the capital's Epic town is kept trying (ticks) before another is looked for: 1800 was too short for the
	 * wide land round its bell to load (the 2026-11-17 world gave up and raised a castle). Only an Epic town is crowned.
	 */
	static final int EPIC_GIVE_UP_TICKS = 6000;
	/** How long the capital waits (ticks) for a kingdom in an Epic town further out ({@link EpicTowns#foundFar}) before it goes without one. */
	static final int FAR_GIVE_UP_TICKS = 6000;
	/** The bell searched for round a village's middle. */
	static final int BELL_SEARCH = 96;
	/**
	 * (0.7.243) The first capital: a village at most this far from spawn (chunks), else a citadel by spawn. Andy's world
	 * raised one in a village 900 blocks off, and making all that land at once stalled the server for nearly a minute.
	 * (0.7.350) Really chunks now: findNearestMapStructure counted it in village spacings (24 of them, thousands of
	 * blocks), and its search held a new player's join up for 20 s. 40 chunks still reaches the village Andy's last world
	 * found (30 chunks out).
	 */
	static final int CAPITAL_VILLAGE_SEARCH = 40;
	/** A new barbarian camp: this far from spawn. */
	static final int CAMP_MIN = 200, CAMP_MAX = 360;
	/** A new monolith: this far from spawn, and the spots tried. */
	static final int MONOLITH_MIN = 160, MONOLITH_MAX = 320, MONOLITH_TRIES = 24;
	/** The sea searched for a coastal capital; a coastal realm's seat is within a harbour's reach of it. */
	static final int OCEAN_SEARCH = 4800, OCEAN_STEP = 32, OCEAN_VERTICAL_STEP = 64;
	/** A kingdom raised from nothing at sea or on an island is moved to the nearest mainland within this (blocks), looked for at this step. */
	static final int MAINLAND_SEARCH = 2400, MAINLAND_STEP = 96;
	/** A new coastal capital: walked in from the sea in steps to the shore, then this far inland. */
	static final int SHORE_STEP = 8, SHORE_WALK = 1200, SHORE_INLAND = 40;
	/** New chunks the walk in from the sea may make (several steps share a chunk); out of them, the shore is given up on. */
	static final int SHORE_NEW_CHUNKS = 12;
	/** (0.7.236) How long the loading screen stays up after a story puts you somewhere, while the land there loads. */
	static final int SETTLE_TICKS = 60;
	/** (0.7.236) How often who's held is looked at, and the loading screen raised or let down. */
	static final int HOLD_EVERY = 5;
	/** (0.7.247) Ticks after a newcomer first sees the world before what they'd miss (attuning's flare) may happen. */
	static final int REVEAL_TICKS = 40;
	/** Kept from harm while they wait (refreshed each try). */
	static final int WAIT_RESISTANCE = TRY_EVERY * 3;
	/** (0.7.235) A whaler's story: the sea kept ticking round her mooring, the misses before a realm is passed over, and how long it all may take. */
	static final int WHALER_REACH = 32, WHALER_MISSES = 15, WHALER_GIVE_UP_TICKS = 3600;
	/**
	 * (0.7.414) A trader's road: how long a milestone is waited for (ticks: a road is planned off the server thread, then paved as
	 * its ends load), and how far from the first town a second one is raised when the world has only one (blocks).
	 */
	static final int ROAD_GIVE_UP_TICKS = 4800, SECOND_TOWN_MIN = 220, SECOND_TOWN_MAX = 320;
	/**
	 * A village or shipwreck start's land, made ready before they're put there ({@link #ahead}): the chunks round the
	 * place (radius), and how long it's waited for (ticks) before the start goes ahead and makes what it still needs.
	 */
	static final int AHEAD_RADIUS = 1, AHEAD_GIVE_UP_TICKS = 2400;

	/** Something being made: tried each {@link #TRY_EVERY} ticks till {@code attempt} says it's done, or its time is up. */
	private static final class Job {
		BlockPos at;
		long giveUpAt;
		final Predicate<ServerLevel> attempt;
		final java.util.function.Consumer<ServerLevel> fallback;
		final List<Runnable> then = new ArrayList<>();
		final List<UUID> waiting = new ArrayList<>();
		/** Chunks kept loaded round {@link #at} while it's tried. */
		int radius = TICKET_RADIUS;
		/** More chunks made and kept loaded while it's tried, each on its own ({@link #ahead(ServerPlayer, List, long, Runnable)}). */
		List<ChunkPos> chunks = List.of();
		/** (Andy 2026-12-11) The level its land is made in when it's not the Overworld (the Hornkin-born's Nether), or null. */
		@Nullable ServerLevel in;
		/** (0.7.350) The capital's village still being looked for (null: found, or not looked for). */
		@Nullable VillageSearch search;
		/** The mainland the capital's citadel is looked for round, and its spot there (null: not chosen yet). */
		@Nullable BlockPos citadelNear, citadel;
		/** The capital's Epic town has no building fit for a king (so another is looked for), and the last reason it was waited on. */
		boolean townUnfit;
		@Nullable String waitingOn;
		/** Beyond {@link #TICKET_RADIUS}: how far the land round {@link #landAt} is being loaded so far ({@link #step}). */
		int land;
		@Nullable ChunkPos landAt;

		Job(BlockPos at, long giveUpAt, Predicate<ServerLevel> attempt, java.util.function.Consumer<ServerLevel> fallback) {
			this.at = at;
			this.giveUpAt = giveUpAt;
			this.attempt = attempt;
			this.fallback = fallback;
		}
	}

	/** The capital being raised (one for everyone), and each player's harbour being built. */
	private static @Nullable Job capital;
	private static final Map<UUID, Job> HARBOURS = new HashMap<>();
	/** (0.7.414) Each trader's milestone being waited for, and the milestone found for each (taken by {@link #stone}). */
	private static final Map<UUID, Job> ROADWAYS = new HashMap<>();
	private static final Map<UUID, Roads.Stone> STONES = new HashMap<>();
	/** Each player whose start's land is being made ready first ({@link #ahead}). */
	private static final Map<UUID, Job> AHEAD = new HashMap<>();
	/** Each player being taken somewhere far ({@link #travel}), and the line their loading screen shows meanwhile. */
	private static final Map<UUID, Job> TRAVEL = new HashMap<>();
	private static final Map<UUID, String> TRAVEL_LINE = new HashMap<>();
	/** Each player's realm whose whaler was made ready, while they sign on. */
	private static final Map<UUID, Integer> WHALER_REALMS = new HashMap<>();
	/**
	 * (2026-12-20, Andy's start on the Deck looped 12 minutes) What each player's whaler start has tried through its setting
	 * out, kept across its retries from new points (LifeStory.Departure#elsewhere): before, each retry began afresh, tried
	 * the same realms that couldn't build a harbour, and founded a new kingdom (seconds of the server thread) every round.
	 */
	private static final Map<UUID, WhalerTried> WHALER_TRIED = new HashMap<>();
	/** (0.7.236) Player → server tick their arrival's loading screen comes down; and the hold last sent to each. */
	private static final Map<UUID, Integer> SETTLING = new HashMap<>();
	private static final Map<UUID, String> SENT = new HashMap<>();
	/** (0.7.247) Player → the last server tick they couldn't see the world (story, loading screen, MCA's creator). */
	private static final Map<UUID, Integer> HIDDEN = new HashMap<>();

	/**
	 * (0.7.236) Andy: "can the player be held in a stasis menu or faux load screen at the beginning while everything
	 * loads?" Server → player: show the loading screen with this line ({@code key}, a lang key), or take it down ("").
	 */
	public record Hold(String key) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Hold> TYPE = new CustomPacketPayload.Type<>(JaymosKingdoms.id("story_hold"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hold> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Hold::key, Hold::new);

		@Override
		public CustomPacketPayload.Type<Hold> type() {
			return TYPE;
		}
	}

	/** The first capital's job ended with no realm made: it is not asked for again this session ({@link #capital}). */
	static boolean noRealm;

	private StoryGround() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StoryGround::searchVillages);
		ServerTickEvents.END_SERVER_TICK.register(StoryGround::tick);
		ServerTickEvents.END_SERVER_TICK.register(StoryGround::holds);
		PayloadTypeRegistry.clientboundPlay().register(Hold.TYPE, Hold.CODEC);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (capital != null && capital.search != null) {
				capital.search.cancel();
			}
			capital = null;
			noRealm = false;
			HARBOURS.clear();
			ROADWAYS.clear();
			AHEAD.clear();
			TRAVEL.clear();
			TRAVEL_LINE.clear();
			STONES.clear();
			WHALER_REALMS.clear();
			WHALER_TRIED.clear();
			SETTLING.clear();
			SENT.clear();
			HIDDEN.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SETTLING.remove(handler.player.getUUID());
			SENT.remove(handler.player.getUUID());
			HIDDEN.remove(handler.player.getUUID());
		});
		// a newcomer's story will want realms to name: start raising the first capital while they make their MCA character
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (LifeStory.owed(handler.player) && realmless(server)) {
				capital(server, null, null);
			}
		});
	}

	// ---- realms ------------------------------------------------------------------------------------------------------

	/** No standing realm in the world. */
	static boolean realmless(MinecraftServer server) {
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen()) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Raises the world's first capital (in the village nearest spawn, else a citadel there), then runs {@code then};
	 * {@code waiting} is held safe meanwhile. With a realm standing already, {@code then} runs at once.
	 */
	static void capital(MinecraftServer server, @Nullable ServerPlayer waiting, @Nullable Runnable then) {
		if (!realmless(server) || noRealm) {
			if (then != null) {
				then.run();
			}
			return;
		}
		ServerLevel level = Factions.level(server);
		if (capital == null) {
			// (0.7.350) the village is looked for a few places a tick (searchVillages), not all at once on the join
			VillageSearch search = new VillageSearch(level, level.getRespawnData().pos());
			Job job = new Job(search.spawn, Long.MAX_VALUE, l -> {
				if (job().search != null) {
					return false;
				}
				// (0.7.243) with no village near, the citadel is started at the first try, not after waiting out the village's
				// time; a village that never takes it settles for a citadel by it, made the same way
				BlockPos village = search.found;
				if (village != null && job().citadelNear == null && !job().townUnfit && l.getGameTime() < job().giveUpAt) {
					return foundInVillage(l, village);
				}
				return citadelWhenLoaded(l, job());
			}, l -> {
				// (once its land is held the far search has had its time: raising one more town on land not yet made is not tried)
				if (job().citadelNear == null) {
					citadel(l, job().at);
				}
			});
			job.search = search;
			capital = job;
		}
		if (waiting != null) {
			capital.waiting.add(waiting.getUUID());
		}
		if (then != null) {
			capital.then.add(then);
		}
	}

	/**
	 * (Andy 2026-12-04: "it should always load your start, and you can skip later") The first capital for a road that names a
	 * realm ({@code LifeStory#depart}), {@code waiting} held safe meanwhile, then {@code then}: tried afresh even if an earlier
	 * try this session found nowhere ({@link #noRealm}), since this start can't be had without it. The road's loading screen
	 * offers its skip as ever.
	 */
	static void capitalFor(MinecraftServer server, ServerPlayer waiting, Runnable then) {
		if (realmless(server) && capital == null) {
			noRealm = false;
		}
		capital(server, waiting, then);
	}

	/** The capital's job, from inside its own tries (only ever run while it's set). */
	private static Job job() {
		return java.util.Objects.requireNonNull(capital);
	}

	/**
	 * (0.7.350) Where the first capital's village might be: every village's possible starts within
	 * {@link #CAPITAL_VILLAGE_SEARCH} chunks of spawn, nearest first. What vanilla's findNearestMapStructure does, but
	 * bounded in chunks. Whether a village could start at each spot is worked out on a background thread, from the
	 * Overworld's own ground ({@link Stacked#overworldGround}): that check lays out the whole town, loading (and on the
	 * first look in a session, upgrading) every building's template and reading the land and rivers under it, which on the
	 * server thread stalled a newcomer's first seconds for 10-20 s. The server thread only follows its answers in order and
	 * makes the chunk of the first likely one, to see if its village really starts there.
	 */
	private static final class VillageSearch {
		record Spot(StructurePlacement placement, ChunkPos chunk, int distance) {
		}

		final BlockPos spawn;
		final List<Spot> spots = new ArrayList<>();
		/** The background's answer for each spot looked at so far (true: an Epic town will start there), and how many it has. */
		private boolean[] could = new boolean[0];
		/** The structure the game will start at each spot looked at (null: none), from {@link PoolPick#winner}. */
		@SuppressWarnings("unchecked")
		private Holder<Structure>[] winners = new Holder[0];
		private volatile int answered;
		private volatile boolean cancelled;
		int next;
		@Nullable BlockPos found;
		/** The spot whose chunk's structure starts are being worked out, to see if its town really starts, and when that's done (null: none). */
		@Nullable Spot making;
		/** The Epic town foreseen at {@link #making}. */
		@Nullable Structure makingTown;
		@Nullable CompletableFuture<net.minecraft.server.level.ChunkResult<net.minecraft.world.level.chunk.ChunkAccess>> made;
		final long startedAt = System.nanoTime();

		VillageSearch(ServerLevel level, BlockPos spawn) {
			this.spawn = spawn;
			if (!level.structureManager().shouldGenerateStructures()) {
				return;
			}
			Optional<HolderSet.Named<Structure>> villages = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(StructureTags.VILLAGE);
			if (villages.isEmpty()) {
				return;
			}
			// (a One Dimension world's Overworld band's own placements: the stacked level's has none, "0 of 0 places looked at")
			Stacked.Ground ground = Stacked.overworldGround(level);
			ChunkGeneratorStructureState state = ground.structures();
			ChunkPos origin = ChunkPos.containing(spawn);
			int reach = CAPITAL_VILLAGE_SEARCH * CAPITAL_VILLAGE_SEARCH;
			// the placements the Epic towns start by (the five share the pooled villages' one): each spot is looked at once,
			// for whichever structure the game will really start there
			java.util.Set<StructurePlacement> placements = new java.util.LinkedHashSet<>();
			for (Holder<Structure> village : villages.get()) {
				// (0.7.598) a capital only in an Epic town
				if (Seats.epic(village)) {
					placements.addAll(state.getPlacementsForStructure(village));
				}
			}
			for (StructurePlacement placement : placements) {
				if (!(placement instanceof RandomSpreadStructurePlacement spread)) {
					continue;
				}
				int spacing = spread.spacing();
				int cells = CAPITAL_VILLAGE_SEARCH / spacing + 1;
				for (int dx = -cells; dx <= cells; dx++) {
					for (int dz = -cells; dz <= cells; dz++) {
						ChunkPos chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), origin.x() + dx * spacing, origin.z() + dz * spacing);
						int distance = chunk.distanceSquared(origin);
						if (distance <= reach) {
							this.spots.add(new Spot(placement, chunk, distance));
						}
					}
				}
			}
			this.spots.sort(Comparator.comparingInt(Spot::distance));
			this.could = new boolean[this.spots.size()];
			this.winners = new Holder[this.spots.size()];
			if (!this.spots.isEmpty()) {
				lookAhead(level.registryAccess(), level.getServer().getStructureTemplateManager(), ground, state.getLevelSeed());
			}
		}

		/** Asks, on a background thread and nearest first, whether a village could start at each spot, till cancelled. */
		private void lookAhead(net.minecraft.core.RegistryAccess registries, net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates,
			Stacked.Ground ground, long seed) {
			List<Spot> spots = List.copyOf(this.spots);
			boolean[] could = this.could;
			Holder<Structure>[] winners = this.winners;
			CompletableFuture.runAsync(() -> {
				// (this thread's own: a climate sampler's caches aren't shared between threads)
				net.minecraft.world.level.biome.Climate.Sampler climate = ground.randomState().createClimateSampler(
					net.minecraft.world.level.levelgen.densityfunction.SamplerContext.builder().enableCaches().build());
				for (int i = 0; i < spots.size() && !this.cancelled; i++) {
					Spot spot = spots.get(i);
					Holder<Structure> winner = null;
					try {
						// (Deck client test) not "could an Epic town stand here?" but "which village wins this spot's draw?": in the
						// shared pool another mod's village often does, and its chunk was made for nothing
						winner = PoolPick.winner(registries, templates, ground, climate, spot.chunk(), spot.placement());
					} catch (RuntimeException e) {
						JaymosKingdoms.LOGGER.debug("The capital's village search couldn't look at {}", spot.chunk(), e);
					}
					winners[i] = winner;
					could[i] = winner != null && Seats.epic(winner);
					this.answered = i + 1;
				}
			}, net.minecraft.util.Util.backgroundExecutor());
		}

		/** Stops the background looking (the search is over, or the server is stopping). */
		void cancel() {
			this.cancelled = true;
		}

		/** Follows the background's answers as far as it has got; true once it's over (found, or none left). */
		boolean step(ServerLevel level) {
			if (this.making != null) {
				if (!this.made.isDone()) {
					return false;
				}
				Spot spot = this.making;
				this.making = null;
				Structure town = this.makingTown;
				net.minecraft.world.level.chunk.ChunkAccess chunk = this.made.join().orElse(null);
				this.found = chunk == null ? null : Stacked.searchingOverworld(level, () -> started(level, spot, chunk, town));
				if (this.found != null) {
					return true;
				}
			}
			int answered = this.answered;
			while (this.next < answered) {
				int i = this.next++;
				Spot spot = this.spots.get(i);
				if (this.could[i]) {
					// an Epic town will start here: its chunk's structure starts are worked out off the server thread and read
					// once there (made on the server thread, the wait behind Chunky's pregen ran into the 60 s watchdog). Only
					// the starts: making the whole chunk to look took ~30 s a spot on the Deck, for a guess that could miss
					this.making = spot;
					this.makingTown = this.winners[i].value();
					this.made = PoolPick.starts(level, spot.chunk());
					return false;
				}
			}
			return this.next >= this.spots.size();
		}

		/** Whether the town the background foresaw at {@code spot} started in its chunk, made as far as its starts (null: it didn't). */
		private static @Nullable BlockPos started(ServerLevel level, Spot spot, net.minecraft.world.level.chunk.ChunkAccess chunk, Structure town) {
			StructureStart start = chunk.getStartForStructure(town);
			if (start != null && start.isValid() && !EpicTowns.surface(level, start)) {
				JaymosKingdoms.LOGGER.info("The capital's village at chunk {} is in {}, not the Overworld: passed over", spot.chunk(),
					Stacked.realm(level, start.getBoundingBox().getCenter().getY()).identifier());
				return null;
			}
			if (start != null && start.isValid() && Isles.small(level, spot.chunk().getMiddleBlockX(), spot.chunk().getMiddleBlockZ())) {
				JaymosKingdoms.LOGGER.info("The capital's village at chunk {} stands on a small island: passed over", spot.chunk());
				return null;
			}
			return start != null && start.isValid() ? spot.placement().getLocatePos(start.getChunkPos()) : null;
		}
	}

	/** Each tick: the capital's village search followed on, and the capital set going once it's over. */
	private static void searchVillages(MinecraftServer server) {
		Job job = capital;
		if (job == null || job.search == null) {
			return;
		}
		VillageSearch search = job.search;
		ServerLevel level = Factions.level(server);
		boolean over;
		try {
			over = search.step(level);
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The first capital's village search failed; raising it at spawn", e);
			search.found = null;
			over = true;
		}
		if (!over) {
			return;
		}
		job.search = null;
		search.cancel();
		if (search.found != null) {
			job.at = search.found;
		}
		job.giveUpAt = level.getGameTime() + (search.found != null ? EPIC_GIVE_UP_TICKS : GIVE_UP_TICKS);
		JaymosKingdoms.LOGGER.info("No realm yet for a life story: raising a capital {} ({} of {} places looked at in {} ms)",
			search.found != null ? "in the village at " + search.found : "at spawn", search.next, search.spots.size(),
			(System.nanoTime() - search.startedAt) / 1_000_000L);
	}

	/** The village at {@code village} becomes a kingdom's capital, once it's loaded round its bell (false: not yet). */
	private static boolean foundInVillage(ServerLevel level, BlockPos village) {
		if (!realmless(level.getServer())) {
			// someone walked up to a bell meanwhile
			return true;
		}
		// the bell is looked for in made land only (isPositionEntityTicking, like hasChunksAt, is true of chunks only
		// scheduled: see Loaded). Keep the timeout fresh while chunks are still loading so slow generation never gives up early.
		if (!level.isPositionEntityTicking(village) || !loaded(level, village, BELL_SEARCH / 16 + 1)) {
			job().giveUpAt = Math.max(job().giveUpAt, level.getGameTime() + EPIC_GIVE_UP_TICKS);
			return waitOn("its land is not loaded yet");
		}
		// the search found the village's chunk at y 0: the bell is looked for round its ground, or a town on high land (a
		// savanna plateau at y 108) has its bell out of reach of a search that measures height too, and is never found
		Stacked.Ground ground = Stacked.overworldGround(level);
		village = village.atY(ground.generator().getBaseHeight(village.getX(), village.getZ(), Heightmap.Types.WORLD_SURFACE_WG, ground.heights(),
			ground.randomState()) + ground.shift());
		PoiManager poi = level.getPoiManager();
		poi.ensureLoadedAndValid(level, village, BELL_SEARCH);
		Optional<BlockPos> bell = poi.findClosest(holder -> holder.is(PoiTypes.MEETING), village, BELL_SEARCH, PoiManager.Occupancy.ANY);
		if (bell.isEmpty()) {
			return waitOn("no bell found within " + BELL_SEARCH + " blocks of it yet");
		}
		Seats.Found found = Seats.structureAt(level, bell.get(), Seats::epic);
		if (found.status() != Seats.Status.FOUND || found.start() == null) {
			return waitOn("its Epic town is not found at the bell yet (" + found.status() + ")");
		}
		// the land round the bell made first, as for a citadel ({@link #CITADEL_RADIUS}): the town takes its buildings, and if
		// it won't, a castle is raised beside it, its site looked for up to 183 blocks off; the job's ticket is moved to the
		// bell, so the land loads off the server thread over later tries
		BlockPos b = bell.get();
		if (!b.equals(job().at)) {
			job().at = b;
			job().radius = CITADEL_RADIUS;
			// (the wider land takes longer: the village keeps its full time from here)
			job().giveUpAt = Math.max(job().giveUpAt, level.getGameTime() + EPIC_GIVE_UP_TICKS);
			return waitOn("making the wider land round its bell ready");
		}
		if (!loaded(level, b, CITADEL_RADIUS)) {
			job().giveUpAt = Math.max(job().giveUpAt, level.getGameTime() + EPIC_GIVE_UP_TICKS);
			return waitOn("the wider land round its bell is still loading");
		}
		if (!Loaded.startsRead(level, b, CITADEL_RADIUS)) {
			// (a castle's site mustn't cut a building, and one that starts outside that land was read on the spot: 5.9 s of a new world;
			// the time to give up runs on from the land's last look, so this can't hold a start back for good)
			return waitOn("the buildings at the edge of that land are still being read");
		}
		if (KingdomEvents.foundIn(level, b, found.start()) == null) {
			// no lone castle beside it: another Epic town is looked for instead (citadelWhenLoaded)
			JaymosKingdoms.LOGGER.info("The capital's village at {} has no building fit for a king; looking for another Epic town", b);
			job().townUnfit = true;
			return false;
		}
		return true;
	}

	/** The capital's village isn't founded yet: false, saying why the first time and whenever the reason changes. */
	private static boolean waitOn(String why) {
		Job job = job();
		if (!why.equals(job.waitingOn)) {
			job.waitingOn = why;
			JaymosKingdoms.LOGGER.info("The capital's village at {} is not founded yet: {}", job.at, why);
		}
		return false;
	}

	/**
	 * Chunks round a capital's citadel loaded before it's raised: a grand seat's site is looked for up to
	 * {@code GrandSeats.MAX_SIDE / 2 + SITE_MARGIN + SITE_CLEARANCE + SITE_REACH} blocks from its middle and measured
	 * half its side again round that (183 blocks), and its terrain pieces a little past. Read on the server thread,
	 * unloaded ground there was made on the spot, and on a new world that ran into the 60 s watchdog.
	 */
	static final int CITADEL_RADIUS = 13;
	/** Keeps a capital's wider land loaded (made, not run) while it's tried; lapses like a portal's once it's over. */
	private static final TicketType LAND = new TicketType(300L, TicketType.FLAG_LOADING);
	/** Chunks round the mainland loaded before the citadel's spot is looked for there ({@link #citadelSpot}'s 56 blocks). */
	static final int SPOT_RADIUS = 5;

	/**
	 * The capital's citadel ({@link #citadel}), raised only on loaded land: the job's ticket is moved to the mainland
	 * near it and, once that's loaded, to the spot found there; each loads off the server thread over later tries. It
	 * is waited for, never given up on: the job's fallback would raise it on land not yet loaded.
	 */
	private static boolean citadelWhenLoaded(ServerLevel level, Job job) {
		if (!realmless(level.getServer())) {
			return true;
		}
		if (job.citadelNear == null) {
			job.giveUpAt = Long.MAX_VALUE;
			job.citadelNear = mainland(level, job.at);
			job.at = job.citadelNear;
			job.radius = SPOT_RADIUS;
			return false;
		}
		if (job.citadel == null) {
			if (!loaded(level, job.citadelNear, SPOT_RADIUS)) {
				return false;
			}
			job.citadel = citadelSpot(level, job.citadelNear);
			job.at = job.citadel;
			job.radius = CITADEL_RADIUS;
			return false;
		}
		if (!loaded(level, job.citadel, CITADEL_RADIUS)) {
			return false;
		}
		// an Epic town raised there, else the nearest one further out, a try at a time; never a castle. Waited for until
		// one is founded or none is left to look at, then the world goes on without a realm (the first bell a player
		// reaches in an Epic town founds one: KingdomEvents#tryFound)
		if (KingdomEvents.foundTown(level, job.citadel) != null || !realmless(level.getServer())) {
			return true;
		}
		if (!EpicTowns.farLeft(level, job.citadel)) {
			JaymosKingdoms.LOGGER.warn("No Epic town to raise a first kingdom in near {}: going on without a realm", job.citadel);
			return true;
		}
		return false;
	}

	/**
	 * Whether every chunk within {@code radius} chunks of {@code at}'s is made and loaded (not {@code hasChunksAt}: in
	 * 26.3 that's true of chunks only scheduled, see {@link Loaded}).
	 */
	private static boolean loaded(ServerLevel level, BlockPos at, int radius) {
		ChunkPos c = ChunkPos.containing(at);
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (level.getChunkSource().getChunkNow(c.x() + dx, c.z() + dz) == null) {
					return false;
				}
			}
		}
		return true;
	}

	/** Dry, open ground round {@code near}, on the mainland ({@link #mainland}) and loaded there. */
	private static BlockPos citadelSpot(ServerLevel level, BlockPos near) {
		BlockPos ground = LifeStory.ground(level, near, 0, LifeStory.STRUCTURE_NEAR * 4, level.getRandom());
		return ground != null ? ground : level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near);
	}

	/**
	 * A kingdom on open ground near {@code near} (no village would do): an Epic town raised there, else the nearest one
	 * further out (never a castle). Asked once: its town is laid out in the background and founded when ready
	 * ({@link EpicTowns#foundLater}).
	 */
	private static void citadel(ServerLevel level, BlockPos near) {
		if (!realmless(level.getServer())) {
			return;
		}
		// never out at sea or on an island: from the mainland nearest it
		EpicTowns.foundLater(level, citadelSpot(level, mainland(level, near)));
	}

	/**
	 * {@code near} if it is dry ground on the mainland, else the nearest such column within {@link #MAINLAND_SEARCH}
	 * blocks (or {@code near} if there is none): read from the ground's shape, so nothing is loaded.
	 */
	private static BlockPos mainland(ServerLevel level, BlockPos near) {
		// (the Overworld's own ground in a One Dimension world: the level's generator would read the clouds overhead, dry everywhere)
		Stacked.Ground ground = Stacked.overworldGround(level);
		net.minecraft.world.level.chunk.ChunkGenerator generator = ground.generator();
		net.minecraft.world.level.levelgen.RandomState state = ground.randomState();
		int dry = generator.getSeaLevel() + 2;
		for (int r = 0; r <= MAINLAND_SEARCH; r += MAINLAND_STEP) {
			int points = r == 0 ? 1 : Math.max(8, (int)(Math.PI * 2.0 * r / (MAINLAND_STEP * 2)));
			for (int i = 0; i < points; i++) {
				double a = Math.PI * 2.0 * i / points;
				int x = near.getX() + (int)Math.round(Math.cos(a) * r), z = near.getZ() + (int)Math.round(Math.sin(a) * r);
				if (generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ground.heights(), state) >= dry
					&& !com.jaymoskingdoms.seas.Offshore.island(generator, ground.heights(), state, x, z)) {
					if (r > 0) {
						JaymosKingdoms.LOGGER.info("{} is at sea or on an island: the new kingdom goes to the mainland at {}, {}", near, x, z);
					}
					return new BlockPos(x, near.getY(), z);
				}
			}
		}
		return near;
	}

	// ---- camps and monoliths (made at once) --------------------------------------------------------------------------

	/** A new barbarian camp a few hundred blocks from {@code from} (null: no ground found for it). */
	static @Nullable Faction camp(ServerLevel level, BlockPos from, RandomSource random) {
		BlockPos at = LifeStory.ground(level, from, CAMP_MIN, CAMP_MAX, random);
		if (at == null) {
			return null;
		}
		JaymosKingdoms.LOGGER.info("No barbarian camp for a captive's story: raising one at {}", at);
		return Camps.found(level, at, at.getY(), Direction.Plane.HORIZONTAL.getRandomDirection(random));
	}

	/** A new monolith a few hundred blocks from {@code from}: its foot. */
	static @Nullable BlockPos monolith(ServerLevel level, BlockPos from, RandomSource random) {
		BlockPos rough = null;
		int[] made = {LifeStory.NEW_CHUNKS};
		// (land a start's earlier try had made in the background looked at first: LifeStory.Wanted)
		for (BlockPos column : LifeStory.columns(from, MONOLITH_MIN, MONOLITH_MAX, random, MONOLITH_TRIES)) {
			// spots in land not yet made are made only while the budget lasts (24 new chunks held the server past its
			// watchdog), and never while a start is tried: that has them made in the background and tries again.
			// (2026-11-20) Nor where the seed says it's water: no stone stands in the sea
			if (level.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4) == null
				&& !LifeStory.foreseenDry(level, column.getX(), column.getZ())
				|| !LifeStory.reach(level, column.getX(), column.getZ(), made)) {
				continue;
			}
			BlockPos foot = Monoliths.fit(level, column);
			if (foot == null) {
				if (rough == null && level.getFluidState(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below()).isEmpty()) {
					rough = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				}
				continue;
			}
			if (Factions.around(level.getServer(), level, foot, Monoliths.SETTLEMENT_CLEARANCE) == null) {
				return raise(level, foot, random);
			}
		}
		// (rough ground or crowded land everywhere tried: it stands on the first dry ground anyway)
		return rough == null ? null : raise(level, rough, random);
	}

	private static BlockPos raise(ServerLevel level, BlockPos foot, RandomSource random) {
		JaymosKingdoms.LOGGER.info("No monolith for a life story: raising one at {}", foot);
		return Monoliths.raise(level, foot, Element.of(level.getBiome(foot)), random).pos();
	}

	// ---- harbours ----------------------------------------------------------------------------------------------------

	/**
	 * {@code player}'s whaler, fitted out and lying at a realm's harbour, then {@code then}; on giving up, {@code fallback}.
	 * (0.7.235: the whaler start sent everyone to the wild: she was fitted out at once, at a harbour whose sea wasn't
	 * loaded round her.) The realm is the one nearest {@code spawn} (the setting out's own random point: LifeStory.origin)
	 * with a harbour that has a berth, else the coastal realm nearest it (a harbour built for it), else a new kingdom raised
	 * on the shore nearest it; its land is kept
	 * loaded and ticking till she floats. A realm whose harbour can't be built or whose whaler won't float is passed
	 * over for the next. (Tiv) So is one whose harbour isn't {@code free} (someone else's start: LifeStory).
	 */
	static void harbour(ServerPlayer player, BlockPos spawn, java.util.function.BiPredicate<ServerLevel, BlockPos> free, Runnable then, Runnable fallback) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Factions.level(server);
		Whaler w = new Whaler(player.getUUID(), spawn, free, WHALER_TRIED.computeIfAbsent(player.getUUID(), u -> new WhalerTried()));
		w.realm = w.next(level);
		Faction first = w.realm < 0 ? null : Factions.get(server, w.realm);
		if (first == null && w.realm != Whaler.RAISING) {
			fallback.run();
			return;
		}
		if (first != null) {
			JaymosKingdoms.LOGGER.info("A whaler's story: {} fits out a whaler", first.name());
		} else {
			// (the shore's town is laid out in the background: each try asks again till it stands, Whaler#attempt)
			JaymosKingdoms.LOGGER.info("A whaler's story: a town is being raised on the shore at {}", w.shore);
		}
		// waits as long as loading takes; only gives up if Whaler#passOver runs out of coastal realms
		Job job = new Job(first != null ? first.seat() : w.shore, Long.MAX_VALUE, w::attempt, l -> {
			WHALER_REALMS.remove(w.player);
			if (!w.made) {
				fallback.run();
			}
		});
		w.job = job;
		job.waiting.add(player.getUUID());
		job.then.add(() -> {
			if (w.made) {
				WHALER_TRIED.remove(w.player);
				WHALER_REALMS.put(w.player, w.realm);
				then.run();
				WHALER_REALMS.remove(w.player);
			}
		});
		HARBOURS.put(player.getUUID(), job);
	}

	// ---- roads (0.7.414) ---------------------------------------------------------------------------------------------

	/**
	 * (0.7.414) A King's Road milestone for {@code player} to wake beside, then {@code then} ({@link #stone} gives it); on giving
	 * up, {@code fallback}. A capital is raised if there is no realm; a second town (a citadel a few hundred blocks off) if only
	 * one; the road between them is planned and its ends loaded so the milestones are set up ({@link Roads#hurry},
	 * {@link Roads#openEnds}).
	 */
	static void milestone(ServerPlayer player, BlockPos spawn, Runnable then, Runnable fallback) {
		MinecraftServer server = player.level().getServer();
		if (realmless(server)) {
			if (noRealm) {
				fallback.run();
				return;
			}
			capital(server, player, () -> milestone(player, spawn, then, fallback));
			return;
		}
		ServerLevel level = Factions.level(server);
		UUID id = player.getUUID();
		boolean[] raised = {false};
		// waits as long as laying the road and loading its ends take (player can still skip via StoryBegin)
		Job job = new Job(spawn, Long.MAX_VALUE, l -> {
			Roads.Stone stone = Roads.stoneNear(l, spawn);
			if (stone != null) {
				STONES.put(id, stone);
				return true;
			}
			if (Roads.towns(l.getServer()).size() < 2) {
				if (!raised[0]) {
					raised[0] = true;
					secondTown(l, spawn);
				}
				return false;
			}
			Roads.hurry(l.getServer());
			BlockPos opened = Roads.openEnds(l, spawn);
			Job mine = ROADWAYS.get(id);
			if (opened != null && mine != null) {
				mine.at = opened;
			}
			return false;
		}, l -> fallback.run());
		job.waiting.add(id);
		job.then.add(then);
		ROADWAYS.put(id, job);
	}

	/** A second kingdom (its Epic town) a few hundred blocks from the first town's seat (so a road can join them). */
	private static void secondTown(ServerLevel level, BlockPos spawn) {
		List<Faction> towns = Roads.towns(level.getServer());
		BlockPos from = towns.isEmpty() ? spawn : towns.getFirst().seat();
		BlockPos ground = LifeStory.ground(level, from, SECOND_TOWN_MIN, SECOND_TOWN_MAX, level.getRandom());
		if (ground != null) {
			JaymosKingdoms.LOGGER.info("No second town for a trader's road: raising one at {}", ground);
			// (asked once: its town is laid out in the background and founded when ready)
			EpicTowns.foundLater(level, ground);
		}
	}

	/** The milestone made ready for {@code player}'s story (taken: null if there is none). */
	static Roads.@Nullable Stone stone(ServerPlayer player) {
		return STONES.remove(player.getUUID());
	}

	/** The realm whose whaler was made ready for {@code player}'s story, while they're signed on (-1: none). */
	static int whalerRealm(ServerPlayer player) {
		return WHALER_REALMS.getOrDefault(player.getUUID(), -1);
	}

	/** A whaler being made ready for a story: the realm tried, the realms passed over, and how many tries it's missed. */
	private static final class Whaler {
		/** {@link #next}: no realm left, and no shore to raise one on; or the shore's town is still being laid out (asked again). */
		static final int NONE = -1, RAISING = -2;
		final UUID player;
		final BlockPos spawn;
		/** (kept through the setting out's retries, {@link #WHALER_TRIED}) */
		final java.util.Set<Integer> passed;
		final WhalerTried tried;
		final java.util.function.BiPredicate<ServerLevel, BlockPos> free;
		int realm = NONE, misses;
		boolean made, settled;
		/** The shore a town is raised on for her, once looked for (null: not looked for, or none). */
		@Nullable BlockPos shore;
		Job job;

		Whaler(UUID player, BlockPos spawn, java.util.function.BiPredicate<ServerLevel, BlockPos> free, WhalerTried tried) {
			this.player = player;
			this.spawn = spawn;
			this.free = free;
			this.tried = tried;
			this.passed = tried.passed;
		}

		/** The next realm to try ({@link #NONE}: none left, and no shore to raise one on; {@link #RAISING}: ask again later). */
		int next(ServerLevel level) {
			misses = 0;
			Faction f = coastalRealm(level, spawn, passed, free);
			if (f == null && !tried.founded) {
				if (shore == null) {
					shore = shore(level, spawn);
				}
				// (a town on this shore or none: KingdomEvents#foundTown would go on to one further out, away from this sea)
				f = shore == null ? null : EpicTowns.found(level, shore);
				if (f == null && shore != null && EpicTowns.laying(shore)) {
					return RAISING;
				}
				// (once a setting out: a town that can't take a harbour either isn't founded again on the next shore's village)
				tried.founded = true;
			}
			return f == null ? NONE : f.id();
		}

		/** One try: the realm's land ticking, its harbour built, its whaler afloat at her mooring. */
		boolean attempt(ServerLevel level) {
			MinecraftServer server = level.getServer();
			Faction f = realm < 0 ? null : Factions.get(server, realm);
			if (f == null || f.fallen() || f.seat() == null) {
				passOver(level);
				return false;
			}
			Navies.Harbour h = Navies.harbour(server, f.id());
			if (h == null) {
				job.at = f.seat();
				if (!ticking(level, f.seat(), PirateCoves.COAST_REACH)) {
					return false;
				}
				h = Navies.build(level, f);
				if (h == null) {
					if (++misses >= WHALER_MISSES) {
						JaymosKingdoms.LOGGER.info("A whaler's story: {} can't build a harbour, trying elsewhere", f.name());
						passOver(level);
					}
					return false;
				}
				misses = 0;
			}
			job.at = h.mooring();
			if (!ticking(level, h.mooring(), WHALER_REACH)) {
				return false;
			}
			if (!settled) {
				// (one try's grace for her, already afloat there, to load with the land; else she'd be fitted out twice)
				settled = true;
				return false;
			}
			if (Whalers.ready(level, f, h)) {
				made = true;
				return true;
			}
			if (++misses >= WHALER_MISSES) {
				JaymosKingdoms.LOGGER.info("A whaler's story: {}'s whaler won't float at {}, trying elsewhere", f.name(), h.mooring());
				passOver(level);
			}
			return false;
		}

		private void passOver(ServerLevel level) {
			settled = false;
			if (realm >= 0) {
				passed.add(realm);
			}
			realm = next(level);
			if (realm == NONE) {
				// (nowhere left to try: give up now)
				job.giveUpAt = 0L;
			}
		}
	}

	/**
	 * The standing realm nearest {@code from}, not in {@code passed}, with a harbour whose whaler is in or fitting out,
	 * or with no harbour yet and its seat within a harbour's reach of the sea; (Tiv) its harbour (else its seat) {@code free}.
	 */
	private static @Nullable Faction coastalRealm(ServerLevel level, BlockPos from, java.util.Set<Integer> passed,
		java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		MinecraftServer server = level.getServer();
		List<Faction> realms = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen() && f.seat() != null && !passed.contains(f.id())) {
				realms.add(f);
			}
		}
		realms.sort(Comparator.comparingDouble(f -> f.seat().distSqr(from)));
		for (Faction f : realms) {
			Navies.Harbour harbour = Navies.harbour(server, f.id());
			if (!free.test(level, harbour != null ? harbour.mooring() : f.seat())) {
				continue;
			}
			if (harbour != null) {
				if (Whalers.free(server, f)) {
					return f;
				}
			} else if (level.findClosestBiome3d(StoryGround::ocean, f.seat(), PirateCoves.COAST_REACH, OCEAN_STEP / 2, OCEAN_VERTICAL_STEP) != null) {
				return f;
			}
		}
		return null;
	}

	/** Dry ground a little inland of the shore nearest {@code from}, walked in from the sea toward it; or null. */
	private static @Nullable BlockPos shore(ServerLevel level, BlockPos from) {
		com.mojang.datafixers.util.Pair<BlockPos, Holder<Biome>> sea = level.findClosestBiome3d(StoryGround::ocean, from, OCEAN_SEARCH, OCEAN_STEP,
			OCEAN_VERTICAL_STEP);
		if (sea == null) {
			return null;
		}
		BlockPos water = sea.getFirst();
		double dx = from.getX() - water.getX(), dz = from.getZ() - water.getZ();
		double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
		// land not yet made is made only while the budget lasts (each new chunk holds the server while it's made)
		int[] made = {SHORE_NEW_CHUNKS};
		for (int d = 0; d < Math.min(len, SHORE_WALK); d += SHORE_STEP) {
			BlockPos column = water.offset(Mth.floor(dx / len * d), 0, Mth.floor(dz / len * d));
			if (level.getChunkSource().getChunkNow(column.getX() >> 4, column.getZ() >> 4) == null
				&& !LifeStory.foreseenDry(level, column.getX(), column.getZ())) {
				// (2026-11-20) still at sea by the seed (as /locate reads it): walked on without making the chunk, so only the
				// shore's own land is made (before, every chunk of open water on the way was, on the server thread)
				continue;
			}
			if (!LifeStory.reach(level, column.getX(), column.getZ(), made)) {
				return null;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (level.getFluidState(top.below()).isEmpty() && !com.jaymoskingdoms.seas.Offshore.island(level, column.getX(), column.getZ())) {
				// on land (the mainland's, not an island on the way): a little further in, for the castle
				BlockPos inland = water.offset(Mth.floor(dx / len * (d + SHORE_INLAND)), 0, Mth.floor(dz / len * (d + SHORE_INLAND)));
				if (!LifeStory.reach(level, inland.getX(), inland.getZ(), made)) {
					return top;
				}
				BlockPos seat = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, inland);
				return level.getFluidState(seat.below()).isEmpty() ? seat : top;
			}
		}
		return null;
	}

	private static boolean ocean(Holder<Biome> biome) {
		return biome.is(BiomeTags.IS_OCEAN);
	}

	/** {@code center} and the land {@code reach} round it are loaded and ticking. */
	private static boolean ticking(ServerLevel level, BlockPos center, int reach) {
		return level.isPositionEntityTicking(center) && level.isPositionEntityTicking(center.offset(reach, 0, 0))
			&& level.isPositionEntityTicking(center.offset(-reach, 0, 0)) && level.isPositionEntityTicking(center.offset(0, 0, reach))
			&& level.isPositionEntityTicking(center.offset(0, 0, -reach));
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------

	// ---- the loading screen (0.7.236) -----------------------------------------------------------------------------

	/** The loading screen's line while a newcomer is being put at their start. */
	static final String ARRIVING = "gui.jaymoskingdoms.story.hold.arriving";

	/**
	 * Puts the loading screen up for {@code player} now, not at the next look ({@link #HOLD_EVERY}): sent before the
	 * story moves them, so it's up before the move (and before finding their start stalls the server a while), and
	 * they never see the ground they're taken from or the unloaded land they're put in.
	 */
	static void holdNow(ServerPlayer player, String key) {
		SENT.put(player.getUUID(), key);
		if (ServerPlayNetworking.canSend(player, Hold.TYPE)) {
			ServerPlayNetworking.send(player, new Hold(key));
		}
	}

	/** Holds {@code player} behind the loading screen a few seconds more, while the land where the story put them loads. */
	static void settle(ServerPlayer player) {
		SETTLING.put(player.getUUID(), player.level().getServer().getTickCount() + SETTLE_TICKS);
	}

	/**
	 * (0.7.247) Andy: "if they spawn attuned they miss the animation." Whether {@code player} can't see the world yet:
	 * their story is owed, the loading screen is up, MCA's creator is still to come, or they came out from behind
	 * those less than {@link #REVEAL_TICKS} ago. What should play where they can see it (attuning) waits on this.
	 */
	public static boolean unseen(ServerPlayer player) {
		UUID id = player.getUUID();
		int now = player.level().getServer().getTickCount();
		if (LifeStory.owed(player) || SENT.containsKey(id) || SETTLING.containsKey(id) || McaCompat.destinyPending(player)) {
			HIDDEN.put(id, now);
			return true;
		}
		Integer last = HIDDEN.get(id);
		if (last == null) {
			return false;
		}
		if (now - last < REVEAL_TICKS) {
			return true;
		}
		HIDDEN.remove(id);
		return false;
	}

	/** (0.7.304) Whether {@code player} waits on a capital or a harbour being made for their start. */
	static boolean waiting(ServerPlayer player) {
		UUID id = player.getUUID();
		return capital != null && capital.waiting.contains(id) || HARBOURS.containsKey(id) || ROADWAYS.containsKey(id) || AHEAD.containsKey(id);
	}

	/** What {@code player} is held for (the loading screen's line), or null: free to go. */
	private static @Nullable String held(ServerPlayer player, int now) {
		UUID id = player.getUUID();
		if (capital != null && capital.waiting.contains(id)) {
			return "gui.jaymoskingdoms.story.hold.realm";
		}
		if (HARBOURS.containsKey(id)) {
			return "gui.jaymoskingdoms.story.hold.harbour";
		}
		if (ROADWAYS.containsKey(id)) {
			return "gui.jaymoskingdoms.story.hold.road";
		}
		if (AHEAD.containsKey(id)) {
			return ARRIVING;
		}
		if (TRAVEL.containsKey(id)) {
			return TRAVEL_LINE.getOrDefault(id, ARRIVING);
		}
		if (LifeStory.of(player) != null && PowersCompat.waitingForFuture(player)) {
			return "gui.jaymoskingdoms.story.hold.future";
		}
		// (Andy: "the player is spawned into the world before they teleport to their start, instead of this it should keep
		// them in the loading screen") told, and on their way to the start: never let down into the world in between
		if (LifeStory.departing(player) && !LifeStory.owed(player) && !McaCompat.destinyPending(player)) {
			return ARRIVING;
		}
		Integer until = SETTLING.get(id);
		if (until != null) {
			if (now < until) {
				return ARRIVING;
			}
			SETTLING.remove(id);
		}
		// (Andy 2026-12-03: "Begin Journey") put down at their start, held till they press it
		if (StoryBegin.waiting(player)) {
			return StoryBegin.READY;
		}
		return null;
	}

	/**
	 * (2026-12-03) {@code player} skipped the wait for their start (the skip load button): no longer waiting on anything being
	 * made for them. What's made for everyone (the first capital) goes on being made; its run for them, when it comes, is a
	 * road since skipped and does nothing (LifeStory.Departure).
	 */
	static void drop(ServerPlayer player) {
		UUID id = player.getUUID();
		if (capital != null) {
			capital.waiting.remove(id);
		}
		HARBOURS.remove(id);
		ROADWAYS.remove(id);
		AHEAD.remove(id);
		WHALER_TRIED.remove(id);
	}

	/** A new setting out for {@code player}: nothing its whaler start tried before counts against it now. */
	static void setOut(ServerPlayer player) {
		WHALER_TRIED.remove(player.getUUID());
	}

	/** The realms a player's whaler start passed over, and whether it has founded a town on a shore for her yet. */
	private static final class WhalerTried {
		final java.util.Set<Integer> passed = new java.util.HashSet<>();
		boolean founded;
	}

	/** Raises or lets down each player's loading screen as what they're held for changes. */
	private static void holds(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % HOLD_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			String key = held(player, now);
			if (!java.util.Objects.equals(key, SENT.get(player.getUUID()))) {
				if (key == null) {
					SENT.remove(player.getUUID());
				} else {
					SENT.put(player.getUUID(), key);
				}
				if (ServerPlayNetworking.canSend(player, Hold.TYPE)) {
					ServerPlayNetworking.send(player, new Hold(key == null ? "" : key));
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (capital == null && HARBOURS.isEmpty() && ROADWAYS.isEmpty() && AHEAD.isEmpty() && TRAVEL.isEmpty() || server.getTickCount() % TRY_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		if (capital != null && step(level, capital, "message.jaymoskingdoms.story.making.realm")) {
			Job done = capital;
			capital = null;
			noRealm = realmless(server);
			done.then.forEach(Runnable::run);
		}
		for (UUID id : List.copyOf(HARBOURS.keySet())) {
			Job job = HARBOURS.get(id);
			if (server.getPlayerList().getPlayer(id) == null) {
				HARBOURS.remove(id);
			} else if (step(level, job, "message.jaymoskingdoms.story.making.harbour")) {
				HARBOURS.remove(id);
				job.then.forEach(Runnable::run);
			}
		}
		for (UUID id : List.copyOf(ROADWAYS.keySet())) {
			Job job = ROADWAYS.get(id);
			if (server.getPlayerList().getPlayer(id) == null) {
				ROADWAYS.remove(id);
			} else if (step(level, job, "message.jaymoskingdoms.story.making.road")) {
				ROADWAYS.remove(id);
				job.then.forEach(Runnable::run);
			}
		}
		for (UUID id : List.copyOf(TRAVEL.keySet())) {
			Job job = TRAVEL.get(id);
			if (server.getPlayerList().getPlayer(id) == null || step(level, job, "")) {
				TRAVEL.remove(id);
				TRAVEL_LINE.remove(id);
				job.then.forEach(Runnable::run);
			}
		}
		for (UUID id : List.copyOf(AHEAD.keySet())) {
			Job job = AHEAD.get(id);
			// (gone meanwhile: the start's own check sees it and keeps the road owed for when they're back)
			if (server.getPlayerList().getPlayer(id) == null || step(job.in != null ? job.in : level, job, "")) {
				AHEAD.remove(id);
				job.then.forEach(Runnable::run);
			}
		}
	}

	/**
	 * Makes the land round {@code at} ready in the background, then runs {@code then}; {@code player} waits behind the
	 * loading screen meanwhile (Andy: longer loading screens are fine, the tips are on them). Made while the start runs,
	 * each chunk held the server thread, and right after a join the world generation queue is long: the Steam Deck's
	 * server ran past its watchdog (crash 2026-11-13 07:43). Taking too long, the start goes ahead and makes what it needs.
	 */
	static void ahead(ServerPlayer player, BlockPos at, Runnable then) {
		ServerLevel level = player.level().getServer().overworld();
		// waits as long as the start's chunks take to load (player can still skip via StoryBegin)
		Job job = new Job(at, Long.MAX_VALUE, l -> ready(l, at), l -> {
		});
		job.radius = AHEAD_RADIUS;
		job.waiting.add(player.getUUID());
		job.then.add(then);
		AHEAD.put(player.getUUID(), job);
	}

	/**
	 * Makes {@code chunks} in the background, then runs {@code then}; {@code player} waits behind the loading screen. The
	 * land a start looked at and found not made yet ({@link LifeStory.Wanted}): it's tried again once this is done, or
	 * once {@code deadline} has passed (for a chosen start, {@code deadline} is {@link Long#MAX_VALUE} so it never gives up).
	 */
	static void ahead(ServerPlayer player, List<ChunkPos> chunks, long deadline, Runnable then) {
		ServerLevel level = player.level().getServer().overworld();
		BlockPos at = chunks.getFirst().getMiddleBlockPosition(level.getSeaLevel());
		long giveUpAt = deadline == Long.MAX_VALUE ? Long.MAX_VALUE : level.getGameTime() + AHEAD_GIVE_UP_TICKS;
		Job job = new Job(at, giveUpAt, l -> made(l, chunks) || System.nanoTime() >= deadline, l -> {
		});
		job.radius = 0;
		job.chunks = List.copyOf(chunks);
		job.waiting.add(player.getUUID());
		job.then.add(then);
		AHEAD.put(player.getUUID(), job);
	}

	/**
	 * (Andy 2026-12-11) {@link #ahead(ServerPlayer, BlockPos, Runnable)} in another level than the Overworld: the land within
	 * {@code radius} chunks of {@code at} in {@code in} (the Nether, for a Hornkin-born's war fort) made in the background while {@code player} waits.
	 */
	static void aheadIn(ServerPlayer player, ServerLevel in, BlockPos at, int radius, Runnable then) {
		Job job = new Job(at, Long.MAX_VALUE, l -> loaded(l, at, radius), l -> {
		});
		job.in = in;
		job.radius = radius;
		job.waiting.add(player.getUUID());
		job.then.add(then);
		AHEAD.put(player.getUUID(), job);
	}

	/**
	 * {@code player} waits {@code ms} behind the loading screen (kept safe, the chunk at {@code at} held), then {@code then}
	 * runs: a start that found nowhere, before it looks again from {@code at} (LifeStory.Departure#elsewhere).
	 */
	static void pause(ServerPlayer player, BlockPos at, long ms, Runnable then) {
		long until = System.nanoTime() + ms * 1_000_000L;
		Job job = new Job(at, Long.MAX_VALUE, l -> System.nanoTime() >= until, l -> {
		});
		job.radius = 0;
		job.waiting.add(player.getUUID());
		job.then.add(then);
		AHEAD.put(player.getUUID(), job);
	}

	/** Whether each of {@code chunks} is made and loaded. */
	private static boolean made(ServerLevel level, List<ChunkPos> chunks) {
		for (ChunkPos chunk : chunks) {
			if (level.getChunkSource().getChunkNow(chunk.x(), chunk.z()) == null) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Takes {@code player} somewhere far ({@code at}, in the Overworld) without making its land on the server thread: the
	 * land round it is made in the background while they wait behind the loading screen ({@code line}, a lang key), then
	 * {@code arrive} puts them there. Taking too long ({@link #AHEAD_GIVE_UP_TICKS}), or gone meanwhile, {@code gaveUp}
	 * runs instead and they stay where they are. Andy, after the Deck froze making Mohknee's shore for
	 * {@code /kingdom mohknee go} (crash 2026-11-13 13:51): "go waits behind loading".
	 */
	public static void travel(ServerPlayer player, BlockPos at, String line, Runnable arrive, Runnable gaveUp) {
		ServerLevel level = player.level().getServer().overworld();
		UUID id = player.getUUID();
		Job job = new Job(at, level.getGameTime() + AHEAD_GIVE_UP_TICKS, l -> ready(l, at), l -> {
		});
		job.radius = AHEAD_RADIUS;
		job.waiting.add(id);
		job.then.add(() -> {
			if (level.getServer().getPlayerList().getPlayer(id) != null && ready(level, at)) {
				arrive.run();
			} else {
				gaveUp.run();
			}
		});
		TRAVEL.put(id, job);
		TRAVEL_LINE.put(id, line);
		holdNow(player, line);
	}

	/** Whether {@code player} is waiting to be taken somewhere far ({@link #travel}). */
	public static boolean travelling(ServerPlayer player) {
		return TRAVEL.containsKey(player.getUUID());
	}

	/** Whether every chunk within {@link #AHEAD_RADIUS} of {@code at} is made and loaded. */
	private static boolean ready(ServerLevel level, BlockPos at) {
		ChunkPos centre = ChunkPos.containing(at);
		for (int dx = -AHEAD_RADIUS; dx <= AHEAD_RADIUS; dx++) {
			for (int dz = -AHEAD_RADIUS; dz <= AHEAD_RADIUS; dz++) {
				if (level.getChunkSource().getChunkNow(centre.x() + dx, centre.z() + dz) == null) {
					return false;
				}
			}
		}
		return true;
	}

	/** One try at {@code job} (its land kept loaded, its waiting players kept safe): whether it's over, made or given up. */
	private static boolean step(ServerLevel level, Job job, String making) {
		ChunkPos centre = ChunkPos.containing(job.at);
		level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, centre, Math.min(job.radius, TICKET_RADIUS));
		if (job.radius > TICKET_RADIUS) {
			// a capital's wider land (CITADEL_RADIUS): loaded, never run, a ring more each try once the last is made; all
			// 729 chunks asked for at once (and simulated) put a new world's Deck 60 s behind, past the watchdog
			if (!centre.equals(job.landAt)) {
				job.landAt = centre;
				job.land = TICKET_RADIUS;
			}
			if (job.land < job.radius && loaded(level, job.at, job.land)) {
				job.land++;
			}
			level.getChunkSource().addTicketWithRadius(LAND, centre, job.land);
		}
		for (ChunkPos chunk : job.chunks) {
			level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunk, 0);
		}
		for (UUID id : job.waiting) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
			if (player != null) {
				// (0.7.236: what they wait for is on their loading screen now, not the overlay)
				player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, WAIT_RESISTANCE, 4, false, false));
			}
		}
		boolean made;
		try {
			made = job.attempt.test(level);
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("A life story's start couldn't be made at {}", job.at, e);
			made = false;
		}
		if (made) {
			return true;
		}
		if (level.getGameTime() >= job.giveUpAt) {
			job.fallback.accept(level);
			return true;
		}
		return false;
	}
}
