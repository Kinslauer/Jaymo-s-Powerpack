package com.jaymoskingdoms;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import org.jspecify.annotations.Nullable;

/**
 * Seat compounds ({@code jaymoskingdoms:seat_compound}): a kingdom's seat the world generates whole, in every kind of
 * country, not only where an Epic town stands. Andy (of Hedmere's chateau): "make bits and pieces (castle, garden,
 * square, barracks, homes) generate together and allow builders to expand". In the middle, one of the seat castles the
 * pack's structure mods ship ({@link GrandSeats#CHOICES}, or one of Grim Kingdoms' castles, {@link #GRIM_CASTLES}, picked
 * by the land and read from its own mod by id, as the grand seats are); beside it a paved square with the bell, a walled
 * garden with a fountain and the barracks, drawn in the land's materials by the same designs the builders use
 * ({@link Buildings}), each door turned toward the castle; and round all of it the land's Epic town (Andy, 2026-11-20:
 * "a kingdom built around a castle like fenford's and the surrounding kingdom's buildings made like the ati thalstead"),
 * generated from its own mod by id with the castle where its middle would be, every piece of it that would stand on the
 * castle or the square, garden and barracks left out. No town round it, no compound. The ground under all of it is
 * levelled as a village's is (beard_box).
 * <p>
 * The castle comes as a lived-in seat, not a dungeon: its spawners and loot are taken out as it generates. When a
 * player first comes near the bell, the compound is founded ({@link #found}): an Epic town with a castle at its heart is
 * a great town, so it is a kingdom of its own when no realm stands within {@link KingdomEvents#CAPITAL_SPACING}, its
 * throne in the castle's hall ({@link KingdomEvents#foundIn}; the castle's rooms are looked at first, {@link Seats#buildings});
 * near a kingdom, that kingdom's fiefdom ({@link GrimSites#foundFief}); else a village allied to the nearest. Every
 * piece is kept from the builders' tearing down ({@link Holds}), and the barracks counts as built, so the builders grow
 * the town outward from there as any other ({@link Planner}).
 */
public final class SeatCompounds {
	/** The structure's id. */
	static final Identifier ID = JaymosKingdoms.id("seat_compound");
	/** Chunks kept from the world's middle, where players start. */
	static final int SPAWN_CLEARANCE = 24;
	/** The town round the castle: at least this many of its pieces must stand clear of the castle, or there's no compound. */
	static final int TOWN_MIN_PIECES = 12;
	/** Blocks kept clear between two pieces; how many times a crowded piece is pushed out, and how far each time. */
	static final int GAP = 4, PUSHES = 3, PUSH_STEP = 6;
	/** Angles tried round the castle for each piece (each side of its own, in turn), and the step between them (degrees). */
	static final int ANGLE_TRIES = 8, ANGLE_STEP = 25;
	/** How far the ground under a piece may rise or fall across it. */
	static final int MAX_SLOPE = 6;
	/** The furthest a piece may reach from the compound's chunk (the game only looks 8 chunks round for structures). */
	static final int REACH = 128;
	/** Blocks cleared above a piece's roof (trees, hillside); its footing filled this deep at most. */
	static final int HEADROOM = 3, FOOTING = 10;
	/** Trees standing on a piece's ground are cleared this high over its floor (the town is laid after the trees grow). */
	static final int TREE_CLEAR = 40;
	/** Fiefdoms a seat compound may become: a kingdom this near (blocks) takes it. */
	static final double FIEF_RANGE = GrimSites.RANGE;
	/** The share of compounds whose castle also has a hedge maze ({@link HedgeMaze}) in its grounds. */
	static final double MAZE_CHANCE = 0.4;

	public static StructureType<Compound> TYPE;
	public static StructurePieceType PIECE, CLEAN, BOOK;

	/**
	 * Grim Kingdoms' castles (Vanilla Edition: all rights reserved, "feel free to add to any modpack"; read from its own
	 * mod by id, nothing copied), Fenford's kind (Andy, 2026-11-20). Only ever at the heart of a town here: alone they
	 * stay fiefdoms' holds ({@link GrimSites}), never a kingdom's seat ({@link GrandSeats}).
	 */
	static final List<GrandSeats.Choice> GRIM_CASTLES = List.of(
		new GrandSeats.Choice("grim_kingdoms:glacierfall_keep_plains", Palette.PLAINS),
		new GrandSeats.Choice("grim_kingdoms:glimmervault_fortress_plains", Palette.PLAINS),
		new GrandSeats.Choice("grim_kingdoms:silentgale_citadel_plains", Palette.PLAINS),
		new GrandSeats.Choice("grim_kingdoms:eldermoor", Palette.PLAINS),
		new GrandSeats.Choice("grim_kingdoms:grain_sack_keep", Palette.PLAINS),
		new GrandSeats.Choice("grim_kingdoms:zweiberg_plains", Palette.PLAINS),
		new GrandSeats.Choice("grim_kingdoms:glacierfall_keep", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:glimmervault_fortress", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:silentgale_citadel", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:snowgrave_citadel", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:winterhold_citadel", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:shardspire_castle", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:whitewarden_keep", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:frostbloom_bastion", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:zweiberg", Palette.SNOWY),
		new GrandSeats.Choice("grim_kingdoms:winterhold_citadel_taiga", Palette.TAIGA),
		new GrandSeats.Choice("grim_kingdoms:zweiberg_taiga", Palette.TAIGA),
		new GrandSeats.Choice("grim_kingdoms:frozen_onion_fort_taiga", Palette.TAIGA));

	/** What a ring piece is (HOUSE: no longer drawn, kept for compounds already in saved chunks). */
	enum Kind {
		SQUARE("meeting_point_square"), GARDEN("decor_garden"), BARRACKS("barracks"), HOUSE("house"), MAZE("decor_hedge_maze");

		/** Its piece's name ({@link Seats#name}): a square and a garden are no building to seat a lord in. */
		final String name;

		Kind(String name) {
			this.name = name;
		}
	}

	/** The lands by name, for a piece kept in a saved chunk. */
	private static final Map<String, Palette> LANDS = new LinkedHashMap<>();

	static {
		LANDS.put("plains", Palette.PLAINS);
		LANDS.put("taiga", Palette.TAIGA);
		LANDS.put("snowy", Palette.SNOWY);
		LANDS.put("savanna", Palette.SAVANNA);
		LANDS.put("desert", Palette.DESERT);
		LANDS.put("badlands", Palette.BADLANDS);
		LANDS.put("jungle", Palette.JUNGLE);
		LANDS.put("swamp", Palette.SWAMP);
		LANDS.put("cherry", Palette.CHERRY);
	}

	private SeatCompounds() {
	}

	static void register() {
		TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, ID, () -> Compound.CODEC);
		PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("seat_piece"), (StructurePieceType.ContextlessType) Piece::new);
		CLEAN = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("seat_clean"), (StructurePieceType.ContextlessType) Clean::new);
		BOOK = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, JaymosKingdoms.id("seat_book_castle"), (StructurePieceType.ContextlessType) BookCastle::new);
	}

	/** A seat compound, by its holder. */
	static boolean is(Holder<Structure> holder) {
		return holder.unwrapKey().map(k -> k.identifier().equals(ID)).orElse(false);
	}

	/** A seat compound, by its id. */
	static boolean is(String id) {
		return ID.toString().equals(id);
	}

	/** A place a settlement may rise in: a village ({@link Seats#village}) or a seat compound. */
	static boolean settled(Holder<Structure> holder) {
		return Seats.village(holder) || is(holder);
	}

	private static String landName(Palette land) {
		for (Map.Entry<String, Palette> e : LANDS.entrySet()) {
			if (e.getValue() == land) {
				return e.getKey();
			}
		}
		return "plains";
	}

	/** A ring piece's design: the same kind, land and seed always draw the same building. */
	static Blueprint draw(Kind kind, Palette land, long seed) {
		Buildings.Kit k = Buildings.Kit.wild(land, seed);
		return switch (kind) {
			case SQUARE -> square(k);
			case GARDEN -> garden(k);
			case BARRACKS -> Buildings.barracks(k);
			case HOUSE -> Buildings.house(k);
			case MAZE -> HedgeMaze.draw(k, seed);
		};
	}

	// ---- founding ---------------------------------------------------------------------------------------------------

	/**
	 * The compound round {@code bell} founded: its castle emptied of what world generation left in it, then a kingdom
	 * then a fiefdom of the kingdom near, or a village allied to the nearest (never a kingdom: {@link EpicTowns#seek}). Every piece is held, and its
	 * barracks and homes count as built. Null if nothing could be founded.
	 */
	static @Nullable Faction found(ServerLevel level, BlockPos bell, StructureStart start) {
		MinecraftServer server = level.getServer();
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof Clean) {
				GrandSeats.empty(level, piece.getBoundingBox());
				underpin(level, start, piece.getBoundingBox());
			}
		}
		// an Epic town with its castle is a great town: a kingdom far from any realm, its throne in the castle (Andy, 2026-11-20);
		// a compound from before the town came round it (homes of ours only) is never one. Near a kingdom, its fiefdom, else a village
		Faction founded = null;
		boolean town = !homes(start);
		// (on a small island never a kingdom: a fief of the mainland's nearest, else a free village: Isles)
		boolean isle = Isles.small(level, bell);
		if (town && !isle && Factions.realmNear(server, bell, KingdomEvents.CAPITAL_SPACING) == null) {
			founded = KingdomEvents.foundIn(level, bell, start);
		}
		if (founded == null) {
			Faction lord = isle ? Isles.lord(level, bell) : nearestKingdom(server, bell);
			founded = lord != null && GrimSites.count(server, lord, true) < GrimSites.FIEFS_PER_KINGDOM
				? GrimSites.foundFief(level, start, "seat_compound", lord, "message.jaymoskingdoms.seat.fiefdom") : null;
			if (founded == null) {
				founded = Villages.found(level, bell);
				Villages.ally(server, founded);
			} else {
				Isles.settle(level, founded);
			}
			if (!isle && Factions.realmNear(server, bell, KingdomEvents.CAPITAL_SPACING) == null) {
				EpicTowns.seek(level, bell);
			}
		}
		if (founded != null) {
			settle(server, founded, start);
			JaymosKingdoms.LOGGER.info("The seat compound by {} is {}'s ({})", bell, founded.name(), founded.type());
		}
		return founded;
	}

	/**
	 * Fills the gap under a castle that generated floating: in a compound laid while its {@link Clean} box still reached
	 * below the castle, beard_box dug the ground out from under it. The castle's foot is the lowest of its pieces (those
	 * standing inside {@code clean}); when that is above the box's floor, every column standing on the foot gets ground
	 * down to the land ({@link GrandSeats#footing}). A compound laid since is on the ground already and left as it is.
	 */
	private static void underpin(ServerLevel level, StructureStart start, BoundingBox clean) {
		int foot = Integer.MAX_VALUE;
		for (StructurePiece piece : start.getPieces()) {
			BoundingBox b = piece.getBoundingBox();
			if (piece instanceof Clean || piece instanceof Piece || b.minX() < clean.minX() || b.minZ() < clean.minZ() || b.maxX() > clean.maxX()
				|| b.maxZ() > clean.maxZ()) {
				continue;
			}
			foot = Math.min(foot, b.minY());
		}
		if (foot == Integer.MAX_VALUE || foot <= clean.minY()) {
			return;
		}
		GrandSeats.footing(level, new BoundingBox(clean.minX() + 2, foot, clean.minZ() + 2, clean.maxX() - 2, clean.maxY(), clean.maxZ() - 2), foot);
	}

	/** A compound laid before the Epic town came round the castle: our own drawn homes instead. */
	private static boolean homes(StructureStart start) {
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof Piece p && p.kind == Kind.HOUSE) {
				return true;
			}
		}
		return false;
	}

	/** The kingdom whose seat is nearest {@code at}, within {@link #FIEF_RANGE}. */
	private static @Nullable Faction nearestKingdom(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = FIEF_RANGE * FIEF_RANGE;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() != FactionType.KINGDOM) {
				continue;
			}
			double d = f.seat().distSqr(at);
			if (d <= bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	/** Every piece held from the builders; the barracks (and an old compound's homes) entered as built (never rebuilt to another design). */
	private static void settle(MinecraftServer server, Faction f, StructureStart start) {
		List<Works.Built> built = new ArrayList<>();
		for (StructurePiece piece : start.getPieces()) {
			Holds.guard(server, f.id(), piece.getBoundingBox());
			if (piece instanceof Piece p && (p.kind == Kind.BARRACKS || p.kind == Kind.HOUSE)) {
				BoundingBox b = p.getBoundingBox();
				built.add(new Works.Built(p.kind.name, new BlockPos(b.minX(), b.minY(), b.minZ()), new BlockPos(b.maxX(), b.maxY(), b.maxZ()),
					Optional.empty(), 0L, 0L));
			}
		}
		if (!built.isEmpty()) {
			Works.update(server, f.id(), w -> {
				List<Works.Built> all = new ArrayList<>(w.built());
				all.addAll(built);
				return w.withBuilt(all);
			});
		}
	}

	// ---- the structure ----------------------------------------------------------------------------------------------

	public static final class Compound extends Structure {
		public static final MapCodec<Compound> CODEC = simpleCodec(Compound::new);

		public Compound(StructureSettings settings) {
			super(settings);
		}

		@Override
		protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
			ChunkPos middle = context.chunkPos();
			if ((long)middle.x() * middle.x() + (long)middle.z() * middle.z() < (long)SPAWN_CLEARANCE * SPAWN_CLEARANCE) {
				return Optional.empty();
			}
			ChunkGenerator generator = context.chunkGenerator();
			int mx = middle.getMiddleBlockX(), mz = middle.getMiddleBlockZ();
			int my = generator.getFirstOccupiedHeight(mx, mz, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
			Holder<Biome> biome = context.biomeResolver().getNoiseBiome(QuartPos.fromBlock(mx), QuartPos.fromBlock(my), QuartPos.fromBlock(mz));
			if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)
				|| peak(biome) || wet(context, mx, mz, my)) {
				return Optional.empty();
			}
			Palette land = Palette.of(biome);
			RandomSource random = context.random();
			StructurePiecesBuilder all = new StructurePiecesBuilder();
			List<BoundingBox> placed = new ArrayList<>();
			// the castle in the middle: a structure mod's, or one of the pattern books' (Andy's castle picks, 2026-12-19),
			// its gate toward the square
			double base = random.nextDouble() * Math.PI * 2.0;
			BoundingBox core = null;
			BlockPos first = null;
			List<Option> castles = new ArrayList<>();
			for (Holder<Structure> h : castles(context.registryAccess(), land)) {
				castles.add(new Option(h, null));
			}
			for (Library.Book b : books(land)) {
				castles.add(new Option(null, b));
			}
			java.util.Collections.shuffle(castles, new java.util.Random(random.nextLong()));
			for (Option option : castles) {
				if (option.book() != null) {
					BookCastle piece = BookCastle.at(context, option.book(), middle, base);
					if (piece == null) {
						continue;
					}
					all.addPiece(piece);
					core = piece.castle();
					first = new BlockPos(core.getCenter().getX(), core.minY(), core.getCenter().getZ());
					placed.add(core);
					break;
				}
				Holder<Structure> castle = option.holder();
				GenerationContext there = new GenerationContext(context.registryAccess(), generator, context.biomeSource(), context.climateSampler(),
					context.randomState(), context.structureTemplateManager(), context.seed(), middle, context.heightAccessor(), b -> true);
				Optional<GenerationStub> stub = castle.value().findValidGenerationPoint(there);
				if (stub.isEmpty() || stub.get().getPiecesBuilder().isEmpty()) {
					continue;
				}
				List<StructurePiece> pieces = new ArrayList<>();
				for (StructurePiece piece : stub.get().getPiecesBuilder().build().pieces()) {
					if (pieces.isEmpty() || !GrandSeats.outlying(Seats.name(piece))) {
						pieces.add(piece);
					}
				}
				List<StructurePiece> built = pieces.stream().filter(p -> !GrandSeats.terrain(Seats.name(p))).toList();
				BoundingBox box = StructurePiece.createBoundingBox(built.stream());
				if (box.getXSpan() > GrandSeats.MAX_SIDE || box.getZSpan() > GrandSeats.MAX_SIDE) {
					continue;
				}
				for (StructurePiece piece : pieces) {
					all.addPiece(piece);
				}
				core = box;
				first = stub.get().position();
				placed.add(box);
				break;
			}
			if (core == null) {
				return Optional.empty();
			}
			// the square, the barracks and the garden beside it, and now and then a hedge maze on one side of the castle
			List<Kind> plan = new ArrayList<>(List.of(Kind.SQUARE, Kind.BARRACKS, Kind.GARDEN));
			if (random.nextDouble() < MAZE_CHANCE) {
				plan.add(Kind.MAZE);
			}
			boolean squared = false;
			Piece maze = null;
			for (int i = 0; i < plan.size(); i++) {
				Kind kind = plan.get(i);
				// (the square at the front, the barracks beside it, the garden behind)
				double want = switch (kind) {
					case SQUARE -> base;
					case BARRACKS -> base + Math.PI / 3.0;
					case GARDEN, HOUSE -> base + Math.PI;
					case MAZE -> base + Math.PI * 1.5;
				};
				Piece piece = this.ring(context, kind, land, random.nextLong(), want, core, placed, middle);
				if (piece != null) {
					if (kind == Kind.MAZE) {
						// (held back until the town fits round it)
						maze = piece;
					} else {
						all.addPiece(piece);
					}
					placed.add(piece.getBoundingBox());
					squared |= kind == Kind.SQUARE;
				}
			}
			if (!squared) {
				// (no bell, nothing to found)
				return Optional.empty();
			}
			// the land's Epic town round all of it, its middle under the castle
			if (!this.town(context, land, middle, placed, all)) {
				// the maze crowded the town out: try without it
				if (maze == null) {
					return Optional.empty();
				}
				placed.remove(maze.getBoundingBox());
				maze = null;
				if (!this.town(context, land, middle, placed, all)) {
					return Optional.empty();
				}
			}
			if (maze != null) {
				all.addPiece(maze);
			}
			// last, the castle cleared of its spawners and loot as each chunk of it is made. Its box is widened only
			// sideways: beard_box levels the ground to every piece's foot, so a box reaching below the castle dug the
			// land out from under it and left it floating (Andy's clip of Dragard)
			all.addPiece(new Clean(core.inflatedBy(2, 0, 2)));
			return Optional.of(new GenerationStub(first, Either.right(all)));
		}

		/**
		 * The land's Epic town ({@link EpicTowns#villageFor}) generated at the compound's chunk, as world generation would,
		 * each of its pieces added that stands clear of everything {@code placed} (the castle, the square, the garden and
		 * the barracks) and within {@link #REACH}. False if the town won't generate or too little of it is left.
		 */
		private boolean town(GenerationContext context, Palette land, ChunkPos middle, List<BoundingBox> placed, StructurePiecesBuilder all) {
			Optional<Holder.Reference<Structure>> village = context.registryAccess().lookupOrThrow(Registries.STRUCTURE)
				.get(Identifier.parse(EpicTowns.villageFor(land)));
			if (village.isEmpty()) {
				return false;
			}
			GenerationContext there = new GenerationContext(context.registryAccess(), context.chunkGenerator(), context.biomeSource(),
				context.climateSampler(), context.randomState(), context.structureTemplateManager(), context.seed(), middle,
				context.heightAccessor(), b -> true);
			Optional<GenerationStub> stub = village.get().value().findValidGenerationPoint(there);
			if (stub.isEmpty() || stub.get().getPiecesBuilder().isEmpty()) {
				return false;
			}
			int x0 = middle.getMinBlockX() - REACH, z0 = middle.getMinBlockZ() - REACH, x1 = middle.getMaxBlockX() + REACH,
				z1 = middle.getMaxBlockZ() + REACH;
			List<StructurePiece> kept = new ArrayList<>();
			for (StructurePiece piece : stub.get().getPiecesBuilder().build().pieces()) {
				BoundingBox b = piece.getBoundingBox();
				if (b.minX() < x0 || b.minZ() < z0 || b.maxX() > x1 || b.maxZ() > z1 || crowded(b, placed)) {
					continue;
				}
				kept.add(piece);
			}
			if (kept.size() < TOWN_MIN_PIECES) {
				return false;
			}
			for (StructurePiece piece : kept) {
				all.addPiece(piece);
			}
			return true;
		}

		/** A ring piece set round the castle near the angle it wants, on ground level and dry enough; null if none fits. */
		private @Nullable Piece ring(GenerationContext context, Kind kind, Palette land, long seed, double want, BoundingBox core,
			List<BoundingBox> placed, ChunkPos middle) {
			Blueprint plain = draw(kind, land, seed);
			BlockPos centre = core.getCenter();
			int coreHalf = Math.max(core.getXSpan(), core.getZSpan()) / 2;
			int pieceHalf = Math.max(plain.width(), plain.depth()) / 2 + 1;
			int x0 = middle.getMinBlockX() - REACH, z0 = middle.getMinBlockZ() - REACH, x1 = middle.getMaxBlockX() + REACH,
				z1 = middle.getMaxBlockZ() + REACH;
			for (int push = 0; push <= PUSHES; push++) {
				int dist = coreHalf + pieceHalf + GAP + push * PUSH_STEP;
				for (int t = 0; t < ANGLE_TRIES; t++) {
					// its own angle, then a step either side, then two...
					int side = (t + 1) / 2 * (t % 2 == 0 ? 1 : -1);
					double angle = want + Math.toRadians(side * ANGLE_STEP);
					int cx = centre.getX() + (int)Math.round(Math.cos(angle) * dist), cz = centre.getZ() + (int)Math.round(Math.sin(angle) * dist);
					// the door toward the castle
					int dx = centre.getX() - cx, dz = centre.getZ() - cz;
					Direction door = Math.abs(dx) > Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
					Rotation rotation = Planner.facing(door);
					int[] size = Planner.turned(plain, rotation);
					int ox = cx - size[0] / 2, oz = cz - size[1] / 2;
					if (ox < x0 || oz < z0 || ox + size[0] - 1 > x1 || oz + size[1] - 1 > z1) {
						continue;
					}
					BoundingBox foot = new BoundingBox(ox, 0, oz, ox + size[0] - 1, 0, oz + size[1] - 1);
					if (crowded(foot, placed)) {
						continue;
					}
					int floor = ground(context, foot);
					if (floor == Integer.MIN_VALUE) {
						continue;
					}
					return new Piece(kind, landName(land), seed, new BlockPos(ox, floor, oz), rotation, size[0], size[1], plain.height());
				}
			}
			return null;
		}

		@Override
		public StructureType<?> type() {
			return TYPE;
		}
	}

	/** The seat castles and Grim castles that suit {@code land} in this world (the plains' if it has none of its own). */
	private static List<Holder<Structure>> castles(RegistryAccess access, Palette land) {
		Registry<Structure> registry = access.lookupOrThrow(Registries.STRUCTURE);
		List<Holder<Structure>> out = new ArrayList<>();
		for (List<GrandSeats.Choice> choices : List.of(GrandSeats.CHOICES, GRIM_CASTLES)) {
			for (GrandSeats.Choice c : choices) {
				if (c.suits(land)) {
					registry.get(Identifier.parse(c.id())).ifPresent(out::add);
				}
			}
		}
		return out.isEmpty() && land != Palette.PLAINS ? castles(access, Palette.PLAINS) : out;
	}

	/** A castle to draw: a structure mod's ({@code holder}) or a pattern book's ({@code book}). */
	private record Option(@Nullable Holder<Structure> holder, Library.@Nullable Book book) {
	}

	/** The pattern books' castles (the shipped ones: a world's own are read only with a server) that suit {@code land}, the plains' if none. */
	private static List<Library.Book> books(Palette land) {
		List<Library.Book> out = new ArrayList<>();
		for (Library.Book b : Library.shipped()) {
			if (b.castle() && b.suits(land)) {
				out.add(b);
			}
		}
		return out.isEmpty() && land != Palette.PLAINS ? books(Palette.PLAINS) : out;
	}

	/** Bare peaks and steep slopes, no place for a town (a meadow or a grove under them is). */
	private static boolean peak(Holder<Biome> biome) {
		String name = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		return name.contains("peaks") || name.contains("slopes");
	}

	/** Water (or lava) on top at {@code (x, z)}, whose top block is at {@code top}. */
	private static boolean wet(Structure.GenerationContext context, int x, int z, int top) {
		return !context.chunkGenerator().getBaseColumn(x, z, context.heightAccessor(), context.randomState()).getBlock(top).getFluidState().isEmpty();
	}

	/** Its floor (the ground's top under its middle) if the ground under {@code foot} is level enough and dry; else MIN_VALUE. */
	private static int ground(Structure.GenerationContext context, BoundingBox foot) {
		ChunkGenerator generator = context.chunkGenerator();
		int[][] at = {{foot.minX(), foot.minZ()}, {foot.maxX(), foot.minZ()}, {foot.minX(), foot.maxZ()}, {foot.maxX(), foot.maxZ()},
			{foot.getCenter().getX(), foot.getCenter().getZ()}};
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, mid = 0;
		for (int i = 0; i < at.length; i++) {
			int h = generator.getFirstOccupiedHeight(at[i][0], at[i][1], Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
			low = Math.min(low, h);
			high = Math.max(high, h);
			mid = h;
		}
		if (high - low > MAX_SLOPE || wet(context, at[4][0], at[4][1], mid)) {
			return Integer.MIN_VALUE;
		}
		return mid;
	}

	private static boolean crowded(BoundingBox foot, List<BoundingBox> placed) {
		BoundingBox wide = foot.inflatedBy(GAP, 0, GAP);
		for (BoundingBox other : placed) {
			if (wide.intersects(other.minX(), other.minZ(), other.maxX(), other.maxZ())) {
				return true;
			}
		}
		return false;
	}

	// ---- the pieces -------------------------------------------------------------------------------------------------

	/** A ring piece: one of the town's first buildings, drawn as the builders would draw it, laid on the levelled ground. */
	public static final class Piece extends StructurePiece {
		final Kind kind;
		private final String land;
		private final long seed;
		private final BlockPos origin;
		private final Rotation rotation;

		Piece(Kind kind, String land, long seed, BlockPos origin, Rotation rotation, int w, int d, int h) {
			super(PIECE, 0, new BoundingBox(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + w - 1, origin.getY() + h - 1 + HEADROOM,
				origin.getZ() + d - 1));
			this.kind = kind;
			this.land = land;
			this.seed = seed;
			this.origin = origin;
			this.rotation = rotation;
		}

		Piece(CompoundTag tag) {
			super(PIECE, tag);
			this.kind = Kind.valueOf(tag.getStringOr("kind", "HOUSE"));
			this.land = tag.getStringOr("land", "plains");
			this.seed = tag.getLongOr("seed", 0L);
			this.origin = BlockPos.of(tag.getLongOr("origin", 0L));
			this.rotation = Rotation.values()[Math.floorMod(tag.getIntOr("rotation", 0), Rotation.values().length)];
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putString("kind", this.kind.name());
			tag.putString("land", this.land);
			tag.putLong("seed", this.seed);
			tag.putLong("origin", this.origin.asLong());
			tag.putInt("rotation", this.rotation.ordinal());
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			Blueprint bp = draw(this.kind, LANDS.getOrDefault(this.land, Palette.PLAINS), this.seed);
			BoundingBox box = this.getBoundingBox();
			Set<BlockPos> laid = new HashSet<>();
			for (Blueprint.Placement pl : bp.blocks()) {
				laid.add(this.origin.offset(Planner.turn(bp, pl.offset(), this.rotation)));
			}
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			BlockState air = Blocks.AIR.defaultBlockState();
			for (int x = box.minX(); x <= box.maxX(); x++) {
				for (int z = box.minZ(); z <= box.maxZ(); z++) {
					if (x < chunkBox.minX() || x > chunkBox.maxX() || z < chunkBox.minZ() || z > chunkBox.maxZ()) {
						continue;
					}
					// clear what stands over it (trees, a hillside's top)
					for (int y = box.minY() + 1; y <= box.maxY(); y++) {
						at.set(x, y, z);
						if (!laid.contains(at) && !level.getBlockState(at).isAir()) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS);
						}
					}
					// and the rest of any tree over it, so no crown hangs over the roofs
					for (int y = box.maxY() + 1; y <= box.minY() + TREE_CLEAR; y++) {
						at.set(x, y, z);
						BlockState there = level.getBlockState(at);
						if (there.is(BlockTags.LOGS) || there.is(BlockTags.LEAVES) || there.is(Blocks.VINE) || there.is(Blocks.BEE_NEST)) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS);
						}
					}
					// a footing down to the ground
					for (int d = 1; d <= FOOTING; d++) {
						at.set(x, box.minY() - d, z);
						BlockState there = level.getBlockState(at);
						if (there.isSolid() && there.getFluidState().isEmpty()) {
							break;
						}
						level.setBlock(at, d == 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			for (Blueprint.Placement pl : bp.blocks()) {
				BlockPos p = this.origin.offset(Planner.turn(bp, pl.offset(), this.rotation));
				if (chunkBox.isInside(p)) {
					level.setBlock(p, pl.state().rotate(this.rotation), Block.UPDATE_CLIENTS);
				}
			}
		}

		@Override
		public String toString() {
			return "jaymoskingdoms:seat/" + this.kind.name;
		}
	}

	/**
	 * A pattern book's castle at the heart of a castle town (Andy's castle picks, 2026-12-19: "add the pattern-book castles,
	 * The Lost Castle included, and let the castle be up to 128 across"), laid chunk by chunk from its book
	 * ({@link Library#whole}) as a lived-in seat ({@link Library#lived}: its portal room a vault, no silverfish in its
	 * stone), on ground levelled under it (the structure's beard_box), trees and hillside cleared from inside it.
	 */
	public static final class BookCastle extends StructurePiece {
		/** The most the ground under a book castle may rise or fall across it (the beard levels the rest). */
		static final int MAX_CASTLE_SLOPE = 12;
		private final String book;
		private final BlockPos origin;
		private final Rotation rotation;
		/** Someone's lived-in seat ({@link Library#lived}); false: a wild castle, as its builders left it ({@link LostCastles}). */
		private final boolean lived;

		/**
		 * {@code origin}: the corner of its lowest layer, {@code buried} rows below its box: beard_box levels the land to just
		 * under a piece's box, so the box holds only what stands over the grass ({@link #whole} is all of it).
		 */
		BookCastle(String book, BlockPos origin, int buried, Rotation rotation, int w, int d, int h, boolean lived) {
			super(BOOK, 0, new BoundingBox(origin.getX(), origin.getY() + buried, origin.getZ(), origin.getX() + w - 1,
				origin.getY() + h - 1 + HEADROOM, origin.getZ() + d - 1));
			this.book = book;
			this.origin = origin;
			this.rotation = rotation;
			this.lived = lived;
		}

		BookCastle(CompoundTag tag) {
			super(BOOK, tag);
			this.book = tag.getStringOr("book", "");
			this.origin = BlockPos.of(tag.getLongOr("origin", 0L));
			this.rotation = Rotation.values()[Math.floorMod(tag.getIntOr("rotation", 0), Rotation.values().length)];
			this.lived = tag.getBooleanOr("lived", true);
		}

		/** The pattern book it was drawn from, the corner of its lowest layer, and how it was turned (for {@link RoomMarks}). */
		String book() {
			return this.book;
		}

		BlockPos origin() {
			return this.origin;
		}

		Rotation rotation() {
			return this.rotation;
		}

		/** Book {@code b}'s castle as a lived-in seat ({@link #at(Structure.GenerationContext, Library.Book, ChunkPos, double, boolean)}). */
		static @Nullable BookCastle at(Structure.GenerationContext context, Library.Book b, ChunkPos middle, double toward) {
			return at(context, b, middle, toward, true);
		}

		/**
		 * Book {@code b}'s castle centred on {@code middle}, its gate turned toward {@code toward} (an angle), on the ground
		 * there; null if it can't be read, is wider than {@link GrandSeats#BOOK_SIDE}, or the ground is too steep or wet.
		 */
		static @Nullable BookCastle at(Structure.GenerationContext context, Library.Book b, ChunkPos middle, double toward, boolean lived) {
			Blueprint bp = Library.whole(context.structureTemplateManager(), b);
			if (bp == null || bp.width() > GrandSeats.BOOK_SIDE || bp.depth() > GrandSeats.BOOK_SIDE) {
				return null;
			}
			Direction gate = Direction.getApproximateNearest(Math.cos(toward), 0.0, Math.sin(toward));
			Rotation rotation = Planner.facing(gate);
			int[] size = Planner.turned(bp, rotation);
			int ox = middle.getMiddleBlockX() - size[0] / 2, oz = middle.getMiddleBlockZ() - size[1] / 2;
			BoundingBox foot = new BoundingBox(ox, 0, oz, ox + size[0] - 1, 0, oz + size[1] - 1);
			int floor = level(context, foot);
			if (floor == Integer.MIN_VALUE) {
				return null;
			}
			// (floor: the land's top block, which its last buried row takes the place of)
			return new BookCastle(b.id(), new BlockPos(ox, floor + 1 - b.buried(), oz), b.buried(), rotation, size[0], size[1], bp.height(), lived);
		}

		/** Its floor (the ground's middle height under {@code foot}) if level enough and dry; else MIN_VALUE. */
		private static int level(Structure.GenerationContext context, BoundingBox foot) {
			ChunkGenerator generator = context.chunkGenerator();
			List<Integer> heights = new ArrayList<>();
			int step = Math.max(8, Math.max(foot.getXSpan(), foot.getZSpan()) / 6);
			for (int x = foot.minX(); x <= foot.maxX(); x += step) {
				for (int z = foot.minZ(); z <= foot.maxZ(); z += step) {
					int h = generator.getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
					if (wet(context, x, z, h)) {
						return Integer.MIN_VALUE;
					}
					heights.add(h);
				}
			}
			heights.sort(Integer::compare);
			if (heights.isEmpty() || heights.getLast() - heights.getFirst() > MAX_CASTLE_SLOPE) {
				return Integer.MIN_VALUE;
			}
			return heights.get(heights.size() / 2);
		}

		/** All of it, its buried rows too (a castle laid before any were buried: its box). */
		BoundingBox whole() {
			BoundingBox b = this.getBoundingBox();
			return new BoundingBox(b.minX(), this.origin.getY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
		}

		/** The castle's own box over the ground (without the headroom over it). */
		BoundingBox castle() {
			BoundingBox b = this.getBoundingBox();
			return new BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY() - HEADROOM, b.maxZ());
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
			tag.putString("book", this.book);
			tag.putLong("origin", this.origin.asLong());
			tag.putInt("rotation", this.rotation.ordinal());
			tag.putBoolean("lived", this.lived);
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			Library.Book b = null;
			for (Library.Book s : Library.shipped()) {
				if (s.id().equals(this.book)) {
					b = s;
					break;
				}
			}
			Blueprint bp = b == null ? null : Library.whole(level.getLevel().getStructureTemplateManager(), b);
			if (bp == null) {
				return;
			}
			BoundingBox box = this.getBoundingBox();
			int x0 = Math.max(box.minX(), chunkBox.minX()), x1 = Math.min(box.maxX(), chunkBox.maxX());
			int z0 = Math.max(box.minZ(), chunkBox.minZ()), z1 = Math.min(box.maxZ(), chunkBox.maxZ());
			if (x0 > x1 || z0 > z1) {
				return;
			}
			// this chunk's share of the castle, and where every portal frame stands (for the vault's middle)
			Map<BlockPos, BlockState> here = new HashMap<>();
			List<BlockPos> frames = new ArrayList<>();
			for (Blueprint.Placement pl : bp.blocks()) {
				BlockPos p = this.origin.offset(Planner.turn(bp, pl.offset(), this.rotation));
				if (pl.state().is(Blocks.END_PORTAL_FRAME)) {
					frames.add(p);
				}
				if (p.getX() >= x0 && p.getX() <= x1 && p.getZ() >= z0 && p.getZ() <= z1) {
					BlockState state = Library.bed(pl);
					here.put(p, (this.lived ? Library.lived(state) : state).rotate(this.rotation));
				}
			}
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			BlockState air = Blocks.AIR.defaultBlockState();
			// the land's top block (a castle laid before any rows were buried: its lowest layer)
			int bottom = this.origin.getY(), ground = Math.max(box.minY() - 1, bottom);
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					// the hillside and trees inside it cleared (the ground beside its walls kept, the hollows within them not), and
					// any crown hanging over it
					at.set(x, bottom, z);
					for (int y = (here.containsKey(at) ? bottom : ground) + 1; y <= box.maxY(); y++) {
						at.set(x, y, z);
						if (!here.containsKey(at) && !level.getBlockState(at).isAir()) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS);
						}
					}
					for (int y = box.maxY() + 1; y <= box.minY() + TREE_CLEAR; y++) {
						at.set(x, y, z);
						BlockState there = level.getBlockState(at);
						if (there.is(BlockTags.LOGS) || there.is(BlockTags.LEAVES) || there.is(Blocks.VINE) || there.is(Blocks.BEE_NEST)) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS);
						}
					}
					// a footing down to the ground under what stands on its lowest layer
					at.set(x, bottom, z);
					if (!here.containsKey(at)) {
						continue;
					}
					for (int d = 1; d <= FOOTING; d++) {
						at.set(x, bottom - d, z);
						BlockState there = level.getBlockState(at);
						if (there.isSolid() && there.getFluidState().isEmpty()) {
							break;
						}
						level.setBlock(at, d == 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			for (Map.Entry<BlockPos, BlockState> e : here.entrySet()) {
				level.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS);
				// (a wild castle's chests and barrels hold what its last lords left: LostCastles)
				if (!this.lived && (e.getValue().is(Blocks.CHEST) || e.getValue().is(Blocks.BARREL) || e.getValue().is(Blocks.TRAPPED_CHEST))) {
					net.minecraft.world.RandomizableContainer.setBlockEntityLootTable(level, random, e.getKey(), LostCastles.LOOT);
				}
			}
			if (this.lived && !frames.isEmpty() && chunkBox.isInside(Library.vaultMiddle(frames))) {
				Library.vault(level, frames);
			}
		}

		@Override
		public String toString() {
			// (Seats#name: its rooms are the seat's)
			return "jaymoskingdoms:castle/" + this.book;
		}
	}

	/** Takes the castle's spawners out and its chests' loot as each chunk of it is made (it's someone's home, not a dungeon). */
	public static final class Clean extends StructurePiece {
		Clean(BoundingBox box) {
			super(CLEAN, 0, box);
		}

		Clean(CompoundTag tag) {
			super(CLEAN, tag);
		}

		@Override
		protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
		}

		@Override
		public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
			ChunkPos chunk, BlockPos reference) {
			BoundingBox box = this.getBoundingBox();
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = Math.max(box.minX(), chunkBox.minX()); x <= Math.min(box.maxX(), chunkBox.maxX()); x++) {
				for (int z = Math.max(box.minZ(), chunkBox.minZ()); z <= Math.min(box.maxZ(), chunkBox.maxZ()); z++) {
					for (int y = box.minY(); y <= box.maxY(); y++) {
						at.set(x, y, z);
						BlockState state = level.getBlockState(at);
						if (state.is(Blocks.SPAWNER)) {
							level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						} else if (state.hasBlockEntity()) {
							BlockEntity be = level.getBlockEntity(at);
							if (be instanceof RandomizableContainerBlockEntity chest && chest.getLootTable() != null) {
								chest.setLootTable(null);
							}
						}
					}
				}
			}
		}

		@Override
		public String toString() {
			return "jaymoskingdoms:seat/terrain_clean";
		}
	}

	// ---- the square and the garden ----------------------------------------------------------------------------------

	/**
	 * The town square (15 x 15): paved in the land's stone, a ring of trim round a dais in the middle with the bell on it,
	 * benches facing it on four sides, a lamp post at each corner and planted beds between them. Its open side is north
	 * (turned toward the castle).
	 */
	static Blueprint square(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("seat_square", 15, 15, 6);
		Palette p = k.p;
		for (int x = 0; x < 15; x++) {
			for (int z = 0; z < 15; z++) {
				int r = Math.max(Math.abs(x - 7), Math.abs(z - 7));
				s.set(x, 0, z, r == 3 ? p.trim() : r <= 1 ? p.wall() : p.path());
			}
		}
		// the dais and the bell
		s.set(7, 1, 7, p.wall());
		s.set(7, 2, 7, Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR).setValue(BellBlock.FACING, Direction.NORTH));
		for (Direction d : Direction.Plane.HORIZONTAL) {
			s.set(7 + d.getStepX(), 1, 7 + d.getStepZ(), Buildings.Sketch.stair(p.stairs(), d.getOpposite()));
			// a bench on each side, its back away from the bell
			int bx = 7 + d.getStepX() * 5, bz = 7 + d.getStepZ() * 5;
			Direction across = d.getClockWise();
			for (int a = -1; a <= 1; a++) {
				s.set(bx + across.getStepX() * a, 1, bz + across.getStepZ() * a, Buildings.Sketch.stair(k.woodStairs, d));
			}
		}
		// lamp posts at the corners, beds of flowers between
		for (int[] c : new int[][] {{1, 1}, {13, 1}, {1, 13}, {13, 13}}) {
			s.set(c[0], 1, c[1], p.fence());
			s.set(c[0], 2, c[1], p.fence());
			s.set(c[0], 3, c[1], Blocks.LANTERN.defaultBlockState());
		}
		for (int[] c : new int[][] {{3, 1}, {11, 1}, {1, 3}, {13, 3}, {1, 11}, {13, 11}, {3, 13}, {11, 13}}) {
			s.set(c[0], 0, c[1], Blocks.GRASS_BLOCK.defaultBlockState());
			s.set(c[0], 1, c[1], flower(k));
		}
		return s.done();
	}

	/**
	 * The castle garden (15 x 13): a clipped hedge round it with a way in at the north, gravel walks crossing at a fountain
	 * (a basin round a lamp-topped pillar), beds of flowers and flowering bushes in the four quarters, benches by the walks.
	 */
	static Blueprint garden(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch("seat_garden", 15, 13, 6);
		Palette p = k.p;
		BlockState hedge = leaves(p);
		for (int x = 0; x < 15; x++) {
			for (int z = 0; z < 13; z++) {
				boolean edge = x == 0 || x == 14 || z == 0 || z == 12;
				boolean walk = x >= 6 && x <= 8 || z >= 5 && z <= 7;
				s.set(x, 0, z, walk && !edge ? Blocks.GRAVEL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
				if (edge) {
					boolean gate = z == 0 && x >= 6 && x <= 8;
					if (!gate) {
						s.set(x, 1, z, hedge);
						s.set(x, 2, z, hedge);
					}
				} else if (!walk) {
					// the quarters: flowers, a bush at the inner corner of each
					boolean bush = (x == 5 || x == 9) && (z == 4 || z == 8);
					s.set(x, 1, z, bush ? Blocks.FLOWERING_AZALEA.defaultBlockState() : (x + z) % 2 == 0 ? flower(k) : Blocks.SHORT_GRASS.defaultBlockState());
				}
			}
		}
		// the gate's lamps
		s.set(5, 3, 0, Blocks.LANTERN.defaultBlockState());
		s.set(9, 3, 0, Blocks.LANTERN.defaultBlockState());
		// the fountain: a basin of water round a pillar with a lamp on top
		for (int x = 5; x <= 9; x++) {
			for (int z = 4; z <= 8; z++) {
				boolean rim = x == 5 || x == 9 || z == 4 || z == 8;
				s.set(x, 0, z, p.wall());
				s.set(x, 1, z, rim ? p.slab() : Blocks.WATER.defaultBlockState());
			}
		}
		s.set(7, 1, 6, p.wall());
		s.set(7, 2, 6, p.wall());
		s.set(7, 3, 6, Blocks.LANTERN.defaultBlockState());
		// benches along the long walk, facing it
		for (int z : new int[] {2, 10}) {
			s.set(5, 1, z, Buildings.Sketch.stair(k.woodStairs, Direction.WEST));
			s.set(9, 1, z, Buildings.Sketch.stair(k.woodStairs, Direction.EAST));
		}
		return s.done();
	}

	private static final String[] FLOWERS = {"poppy", "dandelion", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip",
		"white_tulip", "pink_tulip", "oxeye_daisy", "cornflower", "lily_of_the_valley"};

	private static BlockState flower(Buildings.Kit k) {
		String name = FLOWERS[k.nextInt(FLOWERS.length)];
		Block b = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name));
		return (b == Blocks.AIR ? Blocks.POPPY : b).defaultBlockState();
	}

	/** Clipped hedge: the land's own leaves (oak where its wood has none), kept from decaying. */
	static BlockState leaves(Palette p) {
		String wood = BuiltInRegistries.BLOCK.getKey(p.planks().getBlock()).getPath().replace("_planks", "");
		Block b = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(wood + "_leaves"));
		BlockState state = (b == Blocks.AIR || !(b instanceof LeavesBlock) ? Blocks.OAK_LEAVES : b).defaultBlockState();
		return state.hasProperty(LeavesBlock.PERSISTENT) ? state.setValue(LeavesBlock.PERSISTENT, true) : state;
	}

}
