package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Grand seats (0.7.276): a kingdom built from nothing no longer raises {@link Citadel}'s blocky walls, but one of the
 * real castles the pack's structure mods already ship, picked by the town's land ({@link Palette}): Grim Kingdoms'
 * keeps and citadels, ATi Structures' chateau, castles and temple, Repurposed Structures' jungle fortress. Each is
 * read from its own mod by structure id and placed the way {@code /place structure} does (nothing of theirs is copied
 * into this mod, so their licences hold), only moved onto the flattest site beside the village. It comes empty: its
 * monsters, spawners and loot are taken out, and its largest room becomes the throne room ({@link Seats#keep}: the
 * throne at the back, the panic room under the floor, archers on the roofs). With none of those mods loaded, the
 * kingdom builds its citadel as before.
 */
final class GrandSeats {
	/** A castle: its structure id, and the land it suits. */
	record Choice(String id, Palette... lands) {
		boolean suits(Palette land) {
			for (Palette p : this.lands) {
				// (by identity: two palettes may hold the same blocks)
				if (p == land) {
					return true;
				}
			}
			return false;
		}
	}

	/** In order of preference per land; among those loaded, the first that suits the land is taken for jungle, a random one else. */
	static final List<Choice> CHOICES = List.of(
		// Repurposed Structures (LGPL-3.0): Andy's favourite, the jungle fortress, when the pack carries the mod
		new Choice("repurposed_structures:fortress_jungle", Palette.JUNGLE),
		// ATi Structures, Vanilla Edition (ARR, "feel free to add to any modpack")
		new Choice("ati_structures:marble_chateau", Palette.PLAINS),
		new Choice("ati_structures:woodland_keep", Palette.TAIGA, Palette.SWAMP, Palette.SNOWY),
		new Choice("ati_structures:catalonian_castle", Palette.DESERT, Palette.BADLANDS, Palette.SAVANNA),
		new Choice("ati_structures:granite_fort", Palette.DESERT, Palette.BADLANDS, Palette.SAVANNA),
		new Choice("ati_structures:fortified_temple", Palette.CHERRY, Palette.JUNGLE),
		new Choice("ati_structures:dojo", Palette.CHERRY),
		// Fall Hall by PaleoTech (CC BY, with the author's OK; FALL-HALL-CREDITS.md): its autumn manor, cut from the map and
		// shipped with us, so it's always there; the woods count as plains here
		new Choice("jaymoskingdoms:fall_hall", Palette.PLAINS));
	// (0.7.598) Grim Kingdoms' keeps and citadels (Winterhold, Whitewarden, Snowgrave, Grain Sack, Glimmervault) are no
	// longer kingdom seats. Andy: "this would never pass a kingdom's structure": they are fiefdoms' holds only
	// (GrimSites#HOLDS), and a kingdom raised from nothing gets an Epic town first (EpicTowns).

	/** The site: this much clear land round the castle's middle, at least this far (past its own half) from the bell, and as far again. */
	static final int SITE_MARGIN = 2, SITE_CLEARANCE = 18, SITE_REACH = 48;
	/** Cleared above the floor before it goes up (trees, hillside, snow), at most this high. */
	static final int CLEAR_MAX = 48;
	/** Land cut away round the clearing is banked back this far, a block out for every block up ({@link #bank}). */
	static final int BANK = SiteGround.CUT_MAX;
	/** Under the castle: filled down to the ground at most this deep. */
	static final int FOOTING = 16;
	/** A castle wider than this (either way) is passed over: it wouldn't fit beside a village. */
	static final int MAX_SIDE = 112;
	/**
	 * A castle beside a new capital's town ({@link #beside}): at most this share of the town's widest span across (and
	 * never more than a pattern book's castle may be, {@link #BOOK_SIDE}), at least {@link #BESIDE_MIN} however small the
	 * town; castles {@link #BIGGEST} across or more are tried first where one fits (The Lost Castle for the biggest towns).
	 */
	static final double BESIDE_SHARE = 0.75;
	static final int BESIDE_MIN = 40, BIGGEST = 96;
	/** The widest a pattern book's castle may be (The Lost Castle is 116). */
	static final int BOOK_SIDE = MAX_SIDE + 16;

	private GrandSeats() {
	}

	/** The castles that suit {@code land} and are loaded in this world. */
	static List<Holder.Reference<Structure>> suited(ServerLevel level, Palette land) {
		Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		List<Holder.Reference<Structure>> out = new ArrayList<>();
		for (Choice c : CHOICES) {
			if (c.suits(land)) {
				registry.get(Identifier.parse(c.id())).ifPresent(out::add);
			}
		}
		if (out.isEmpty() && land != Palette.PLAINS) {
			// (a land with nothing of its own takes a plains castle)
			return suited(level, Palette.PLAINS);
		}
		return out;
	}

	/**
	 * Raises a grand seat for {@code kingdom} beside the village at {@code bell}: returns its keep (throne, panic room,
	 * gate, hall, archers' posts), or null if no castle mod is loaded (or none would generate), for the citadel instead.
	 */
	static Castle.@Nullable Keep build(ServerLevel level, Faction kingdom, BlockPos bell) {
		RandomSource random = level.getRandom();
		Palette land = Palette.at(level, bell);
		List<Holder.Reference<Structure>> options = suited(level, land);
		// the masons' pattern books' castles too (Andy, 2026-11-19: library castles only for a kingdom raised from nothing; {@link Library})
		List<Library.Book> books = Library.castles(level.getServer(), land);
		if (options.isEmpty() && books.isEmpty()) {
			return null;
		}
		// the jungle's fortress first; elsewhere any of them
		List<java.util.function.Supplier<Castle.Keep>> order = new ArrayList<>();
		for (Holder.Reference<Structure> holder : options) {
			order.add(() -> raise(level, kingdom, bell, holder, MAX_SIDE, 0));
		}
		for (Library.Book b : books) {
			order.add(() -> Library.raise(level, kingdom, bell, b));
		}
		if (land != Palette.JUNGLE) {
			java.util.Collections.shuffle(order, new java.util.Random(random.nextLong()));
		}
		for (java.util.function.Supplier<Castle.Keep> next : order) {
			Castle.Keep keep = next.get();
			if (keep != null) {
				return keep;
			}
		}
		return null;
	}

	/**
	 * A castle raised beside a new capital's town (Andy's castle picks, 2026-12-19: "a real castle is raised beside every
	 * new capital ... picked by land and sized to fit; the town's church stays a church"): one of {@link #CHOICES} or the
	 * pattern books' castles for the land, at most {@link #BESIDE_SHARE} of {@code town}'s widest span across, its site
	 * looked for out past the town's edge if the land nearer is built on. The biggest that fit are tried first in a big
	 * town; the rest in a random order. Returns its keep (its throne set, as {@link #build}'s), or null if none would
	 * stand, for the town's largest building instead ({@link KingdomEvents#foundIn}).
	 */
	static Castle.@Nullable Keep beside(ServerLevel level, Faction kingdom, BlockPos bell, BoundingBox town) {
		RandomSource random = level.getRandom();
		Palette land = Palette.at(level, bell);
		int span = Math.max(town.getXSpan(), town.getZSpan());
		int maxSide = Math.min(BOOK_SIDE, Math.max(BESIDE_MIN, (int)(span * BESIDE_SHARE)));
		int reach = span / 2;
		record Try(int side, java.util.function.Supplier<Castle.@Nullable Keep> raise) {
		}
		List<Try> order = new ArrayList<>();
		for (Holder.Reference<Structure> holder : suited(level, land)) {
			// (a mod's castle's size is known only once laid out: tried among the rest)
			order.add(new Try(0, () -> raise(level, kingdom, bell, holder, Math.min(MAX_SIDE, maxSide), reach)));
		}
		for (Library.Book b : Library.castles(level.getServer(), land)) {
			Blueprint bp = Library.whole(level.getServer(), b);
			if (bp != null && bp.width() <= maxSide && bp.depth() <= maxSide) {
				order.add(new Try(Math.max(bp.width(), bp.depth()), () -> Library.raise(level, kingdom, bell, b, maxSide, reach)));
			}
		}
		if (land != Palette.JUNGLE) {
			java.util.Collections.shuffle(order, new java.util.Random(random.nextLong()));
		}
		// (stable: the biggest that fit first, each kept in its shuffled place among its own)
		order.sort(java.util.Comparator.comparing((Try t) -> t.side() < BIGGEST));
		for (Try t : order) {
			Castle.Keep keep = t.raise().get();
			if (keep != null) {
				return keep;
			}
		}
		JaymosKingdoms.LOGGER.info("No castle of the {} land up to {} across would stand beside the town at {}", land, maxSide, bell);
		return null;
	}

	/**
	 * Raises structure {@code holder} as {@code kingdom}'s seat beside {@code bell}, if at most {@code maxSide} across, its
	 * site looked for out to at least {@code reach} from the bell; null if it won't generate or is too big.
	 */
	private static Castle.@Nullable Keep raise(ServerLevel level, Faction kingdom, BlockPos bell, Holder.Reference<Structure> holder, int maxSide,
		int reach) {
		String id = holder.key().identifier().toString();
		StructureStart start = generate(level, holder, ChunkPos.containing(bell));
		if (start == null && Stacked.overworldGround(level).generator() != level.getChunkSource().getGenerator()) {
			// (a One Dimension world) the Overworld band's generator refused it: the level's own may not, and its heights
			// don't matter here, since the castle is moved onto the site's floor below anyway
			start = generate(level, holder, ChunkPos.containing(bell), new Stacked.Ground(level.getChunkSource().getGenerator(),
				level.getChunkSource().randomState(), level, 0, level.getChunkSource().getGeneratorState()));
			JaymosKingdoms.LOGGER.info("The {} wouldn't generate on the Overworld's own ground by {}; by the stacked world's: {}", id, bell,
				start != null ? "yes" : "no");
		}
		if (start == null) {
			JaymosKingdoms.LOGGER.info("The {} wouldn't generate by {}", id, bell);
			return null;
		}
		// the castle and what stands on it or under it; not the streets and houses a few of them grow round themselves
		List<StructurePiece> pieces = new ArrayList<>();
		for (StructurePiece piece : start.getPieces()) {
			if (pieces.isEmpty() || !outlying(Seats.name(piece))) {
				pieces.add(piece);
			}
		}
		List<StructurePiece> built = pieces.stream().filter(piece -> !terrain(Seats.name(piece))).toList();
		BoundingBox core = StructurePiece.createBoundingBox(built.stream());
		if (core.getXSpan() > maxSide || core.getZSpan() > maxSide) {
			JaymosKingdoms.LOGGER.info("The {} is too big for this seat ({} by {}, {} at most)", id, core.getXSpan(), core.getZSpan(), maxSide);
			return null;
		}
		// the flattest land beside the village big enough for it; then the castle is moved there, its first piece's foot on the floor
		int half = Math.max(core.getXSpan(), core.getZSpan()) / 2 + SITE_MARGIN;
		int min = half + SITE_CLEARANCE;
		// (beside a capital's town, only made land is looked at: Castle#site; none there, and it isn't raised)
		Castle.Site site = Castle.site(level, bell, half, min, Math.max(min + SITE_REACH, reach + half + SITE_CLEARANCE), 0.0, reach > 0);
		if (site == null) {
			JaymosKingdoms.LOGGER.info("The {} found no made land beside {}", id, bell);
			return null;
		}
		BlockPos mid = core.getCenter();
		int dx = site.center().getX() - mid.getX(), dz = site.center().getZ() - mid.getZ();
		int dy = site.floor() - pieces.getFirst().getBoundingBox().minY();
		for (StructurePiece piece : pieces) {
			piece.move(dx, dy, dz);
		}
		BoundingBox box = StructurePiece.createBoundingBox(pieces.stream());
		core = StructurePiece.createBoundingBox(built.stream());
		List<BoundingBox> buildings = built.stream().map(StructurePiece::getBoundingBox).toList();
		// (water a block is laid in goes, not pushed up into the castle: StillWater)
		BoundingBox whole = box, under = core;
		StillWater.hold(() -> {
			clear(level, buildings, site.floor(), under.maxY());
			place(level, pieces, whole);
			empty(level, whole);
			footing(level, under, site.floor());
		});
		for (BoundingBox b : buildings) {
			Holds.guard(level.getServer(), kingdom.id(), b);
		}
		// the throne in its largest room (as a village seat's): the throne at the back, the panic room, archers' posts
		List<Seats.Building> rooms = Seats.buildings(start).stream().filter(r -> buildings.contains(r.box())).toList();
		Seats.Pick pick = Seats.pick(level, rooms, bell, false);
		Castle.Keep keep;
		if (pick != null) {
			keep = Seats.keep(level, kingdom, pick.seat(), bell, true, true);
		} else {
			BlockPos hall = Construction.standable(level, core.getCenter().atY(site.floor()), 12);
			BlockPos gate = Construction.standable(level, site.center().relative(site.facing(), half + 2).atY(site.floor()), 8);
			keep = new Castle.Keep(hall, hall, gate, hall, List.of());
		}
		JaymosKingdoms.LOGGER.info("{} takes the {} for its seat at {} ({} by {}); throne at {}", kingdom.name(), id, core.getCenter(), core.getXSpan(),
			core.getZSpan(), keep.throne());
		return keep;
	}

	/** The structure as {@code /place structure} would start it at {@code chunk} (in any biome), or null if it won't. */
	static @Nullable StructureStart generate(ServerLevel level, Holder.Reference<Structure> holder, ChunkPos chunk) {
		// (in a One Dimension world, by the Overworld band's own generator and moved into the level's heights: the level's
		// generator would set it on the Cloud Sea's overcast, hundreds of blocks over the land it was raised for)
		return generate(level, holder, chunk, Stacked.overworldGround(level));
	}

	/** {@link #generate(ServerLevel, Holder.Reference, ChunkPos)} by {@code ground}'s generator. */
	static @Nullable StructureStart generate(ServerLevel level, Holder.Reference<Structure> holder, ChunkPos chunk, Stacked.Ground ground) {
		return generate(level.dimension(), level.registryAccess(), level.getStructureTemplateManager(), level.getSeed(), holder, chunk, ground);
	}

	/**
	 * {@link #generate(ServerLevel, Holder.Reference, ChunkPos, Stacked.Ground)} from what was read of the level beforehand: it
	 * touches no level, so it may run on a background thread, as world generation lays its structures out (its climate
	 * sampler is made for each call, so no thread shares one).
	 */
	static @Nullable StructureStart generate(ResourceKey<Level> dimension, RegistryAccess registries, StructureTemplateManager templates, long seed,
		Holder.Reference<Structure> holder, ChunkPos chunk, Stacked.Ground ground) {
		ChunkGenerator generator = ground.generator();
		var randomState = ground.randomState();
		try {
			StructureStart start = holder.value().generate(holder, dimension, registries, generator, generator.getBiomeSource(),
				randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED), randomState, templates, seed, chunk,
				0, ground.heights(), biome -> true);
			if (!start.isValid() || start.getPieces().isEmpty()) {
				return null;
			}
			if (ground.shift() != 0) {
				for (StructurePiece piece : start.getPieces()) {
					piece.move(0, ground.shift(), 0);
				}
			}
			return start;
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("The {} failed to generate", holder.key().identifier(), e);
			return null;
		}
	}

	/** A piece that stands out round the castle (a street, a cottage, a village's golem): left out. */
	static boolean outlying(String piece) {
		return piece.contains("/streets") || piece.contains("street") || piece.contains("houses") || piece.contains("minecraft:village/");
	}

	/** A piece of ground the castle stands on (its rock and earth, not a building). */
	static boolean terrain(String piece) {
		return piece.contains("terrain");
	}

	/**
	 * Clears the land where its buildings go, from the floor up: hillside, trees and snow (the castle brings its own air only
	 * in places); the land cut away round it is banked back ({@link #bank}). Its site cuts no building ({@link SiteGround}).
	 */
	static void clear(ServerLevel level, List<BoundingBox> boxes, int floor, int top) {
		clear(level, boxes, floor, top, BANK);
	}

	/** {@link #clear(ServerLevel, List, int, int)}, the cut land banked back {@code bank} round it. */
	static void clear(ServerLevel level, List<BoundingBox> boxes, int floor, int top, int bank) {
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int roof = Math.min(top, floor + CLEAR_MAX);
		for (BoundingBox b : boxes) {
			for (int x = b.minX(); x <= b.maxX(); x++) {
				for (int z = b.minZ(); z <= b.maxZ(); z++) {
					for (int y = Math.max(floor, b.minY()); y <= roof; y++) {
						at.set(x, y, z);
						if (!level.getBlockState(at).isAir()) {
							level.setBlock(at, air, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
						}
					}
				}
			}
		}
		bank(level, boxes, floor, roof, bank);
	}

	/**
	 * The land round {@code boxes} (cleared from {@code floor} up to {@code roof}) cut back to a slope, a block out for every
	 * block up, out to {@code reach} ({@link #BANK} for a seat): a hill beside a castle runs down to it, never stands over
	 * it as a sheer wall of earth (Andy woke in such a trench beside Selcrest, 2026-12-23). Only the land's own ground, what
	 * grows on it and snow are taken; a column stops at anything built.
	 */
	static void bank(ServerLevel level, List<BoundingBox> boxes, int floor, int roof, int reach) {
		if (boxes.isEmpty()) {
			return;
		}
		int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
		for (BoundingBox b : boxes) {
			x0 = Math.min(x0, b.minX());
			z0 = Math.min(z0, b.minZ());
			x1 = Math.max(x1, b.maxX());
			z1 = Math.max(z1, b.maxZ());
		}
		x0 -= reach;
		z0 -= reach;
		x1 += reach;
		z1 += reach;
		int w = x1 - x0 + 1, d = z1 - z0 + 1;
		int[] out = new int[w * d];
		java.util.Arrays.fill(out, Integer.MAX_VALUE);
		java.util.ArrayDeque<Integer> next = new java.util.ArrayDeque<>();
		for (BoundingBox b : boxes) {
			for (int x = b.minX(); x <= b.maxX(); x++) {
				for (int z = b.minZ(); z <= b.maxZ(); z++) {
					int i = (x - x0) * d + (z - z0);
					if (out[i] != 0) {
						out[i] = 0;
						next.add(i);
					}
				}
			}
		}
		// how far each column lies from the clearing (a step either way or across counts one)
		while (!next.isEmpty()) {
			int i = next.poll(), x = i / d, z = i % d, far = out[i] + 1;
			if (far > reach) {
				continue;
			}
			for (int ox = -1; ox <= 1; ox++) {
				for (int oz = -1; oz <= 1; oz++) {
					int nx = x + ox, nz = z + oz;
					if (nx >= 0 && nx < w && nz >= 0 && nz < d && out[nx * d + nz] > far) {
						out[nx * d + nz] = far;
						next.add(nx * d + nz);
					}
				}
			}
		}
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < out.length; i++) {
			int far = out[i];
			if (far == 0 || far > reach) {
				continue;
			}
			int x = x0 + i / d, z = z0 + i % d;
			int top = Math.min(roof, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1);
			for (int y = top; y >= floor + far; y--) {
				at.set(x, y, z);
				BlockState state = level.getBlockState(at);
				if (state.isAir()) {
					continue;
				}
				if (!level.getFluidState(at).isEmpty() || !(Castle.natural(state) || state.canBeReplaced() || growing(level, at, state))) {
					// (something built, or water: left, and what is under it)
					break;
				}
				level.setBlock(at, air, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
			}
		}
	}

	/** A plant on the ground (nothing to stand on, no block entity): taken with the ground it grows on. */
	private static boolean growing(ServerLevel level, BlockPos at, BlockState state) {
		return !state.hasBlockEntity() && state.getCollisionShape(level, at).isEmpty() && !state.is(BlockTags.ALL_SIGNS) && !state.is(Blocks.TORCH)
			&& !state.is(Blocks.WALL_TORCH) && !state.is(BlockTags.RAILS);
	}

	/** Places every piece, chunk by chunk, as world generation would ({@code StructureStart#placeInChunk}, for these pieces only). */
	private static void place(ServerLevel level, List<StructurePiece> pieces, BoundingBox box) {
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		RandomSource random = level.getRandom();
		BoundingBox first = pieces.getFirst().getBoundingBox();
		BlockPos pivot = new BlockPos(first.getCenter().getX(), first.minY(), first.getCenter().getZ());
		for (int cx = SectionPos.blockToSectionCoord(box.minX()); cx <= SectionPos.blockToSectionCoord(box.maxX()); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(box.minZ()); cz <= SectionPos.blockToSectionCoord(box.maxZ()); cz++) {
				ChunkPos chunk = new ChunkPos(cx, cz);
				BoundingBox slice = new BoundingBox(chunk.getMinBlockX(), level.getMinY(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxY(),
					chunk.getMaxBlockZ());
				for (StructurePiece piece : pieces) {
					if (piece.getBoundingBox().intersects(slice)) {
						piece.postProcess(level, level.structureManager(), generator, random, slice, chunk, pivot);
					}
				}
			}
		}
	}

	/** A seat, not a dungeon: its monsters, loose items and spawners go, and its chests stand empty (the treasury is the panic room's). */
	static void empty(ServerLevel level, BoundingBox box) {
		for (Entity e : level.getEntitiesOfClass(Entity.class, AABB.of(box).inflate(2.0), e -> e instanceof Enemy || e instanceof ItemEntity)) {
			e.discard();
		}
		List<BlockPos> spawners = new ArrayList<>();
		for (int cx = SectionPos.blockToSectionCoord(box.minX()); cx <= SectionPos.blockToSectionCoord(box.maxX()); cx++) {
			for (int cz = SectionPos.blockToSectionCoord(box.minZ()); cz <= SectionPos.blockToSectionCoord(box.maxZ()); cz++) {
				for (BlockEntity be : List.copyOf(level.getChunk(cx, cz).getBlockEntities().values())) {
					if (!box.isInside(be.getBlockPos())) {
						continue;
					}
					if (be instanceof SpawnerBlockEntity) {
						spawners.add(be.getBlockPos());
					} else if (be instanceof RandomizableContainerBlockEntity chest && chest.getLootTable() != null) {
						chest.setLootTable(null);
						chest.setChanged();
					}
				}
			}
		}
		for (BlockPos s : spawners) {
			level.setBlock(s, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	/** Under every column it stands on, solid ground down to the land (no floating corners on a slope). */
	static void footing(ServerLevel level, BoundingBox box, int floor) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				at.set(x, floor, z);
				if (!level.getBlockState(at).isSolid()) {
					continue;
				}
				for (int d = 1; d <= FOOTING; d++) {
					at.set(x, floor - d, z);
					BlockState state = level.getBlockState(at);
					if (state.isSolid() && !state.is(BlockTags.LEAVES)) {
						break;
					}
					level.setBlock(at, d == 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}
}
