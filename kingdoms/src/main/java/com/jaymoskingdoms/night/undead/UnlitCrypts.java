package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Havens;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Locks;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.RoadWord;
import com.jaymoskingdoms.Scraps;
import com.jaymoskingdoms.StoryHard;
import com.jaymoskingdoms.TownTroubles;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.graveyard.entities.CorruptedIllager;
import com.jaymoskingdoms.graveyard.init.TGBlocks;
import com.jaymoskingdoms.graveyard.init.TGEntities;
import com.jaymoskingdoms.graveyard.init.TGItems;
import com.jaymoskingdoms.night.changelings.TakersCellar;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where the {@link Unlit} are (Andy's picks d3-d5, b4, 2026-12-18): The Graveyard's crypts ({@code graveyard:crypt}) and,
 * in the Dread tier, its altars ({@code graveyard:altar}), each held by a garrison.
 * <ul>
 * <li><b>Held, not a mob farm</b> (d4): the first time a player comes near a crypt it is manned, once: ranks by that
 * player's world tier ({@link #garrison}) and a few thralls, each at a post in it. Its spawners of the sect's thralls are
 * taken out and its structure no longer refills them ({@code crypt.json}'s spawn overrides are empty), so nobody comes
 * back. A crypt whose garrison is all down is cleared ({@link Held#cleared}); after {@link #RETAKE_DAYS} days it is taken
 * back only if another of their crypts that still stands is within {@link #RETAKE_RANGE}. An altar is manned (the
 * Hierophant, a Deacon and a few) once a player in the Dread comes near.</li>
 * <li><b>The cells</b> (d5): a few cells cut into a crypt's walls, two deep behind a locked spruce door ({@link Locks}); the
 * one who holds the crypt (a Deacon first) carries the key and drops it when they fall. Some hold people taken from the
 * nearest settlement, a scholar or a priest more often than not (d1), freed and taken home like any captive
 * ({@link Captives}). The lone downed the sect find are carried to a free one ({@link #take}): a player shackled there,
 * their writings taken to the rite room's chest (d1), a villager held as a captive.</li>
 * <li><b>Where they live</b> (b4): the crypt's build kept, with bed rolls in its side rooms, a lit candle by each post, and
 * a rite room (its greatest hall) ringed with lit candles round bones laid out, a chest of what they've taken.</li>
 * </ul>
 */
public final class UnlitCrypts {
	// ---- tuning ----
	/** How often (ticks) the land round each player is looked at, and how far (chunks). */
	static final int LOOK_EVERY = 100, LOOK_CHUNKS = 4;
	/** A cleared crypt is taken back after this many days, if another crypt of theirs still standing is within this many blocks. */
	static final long RETAKE_DAYS = 3, DAY = 24000L;
	static final double RETAKE_RANGE = 1200.0;
	/** Cells cut into a crypt (and one more from the Wildlands), and how many hold someone when it's manned (one more from the Wildlands). */
	static final int CELLS = 2, CAPTIVES = 1;
	/** Cells keep this far apart (blocks). */
	static final int CELL_APART = 5;
	/** The chance a captive taken for the cells is a scholar or a priest (d1). */
	static final float LEARNED_CAPTIVE = 0.6F;
	/** Candles round the rite and bed rolls at most. */
	static final int RITE_CANDLES = 10, BEDROLLS = 4;
	/** The share of a place's pieces that must be loaded before it's manned. */
	static final float MADE_SHARE = 0.75F;
	/** How far round a piece must be loaded too: a cell is cut up to four blocks into the rock beside it. */
	static final int EDGE = 5;
	/** Health a carried-off body is left with. */
	static final float CARRIED_HEALTH = 6.0F;

	static final Identifier CRYPT = Identifier.fromNamespaceAndPath("graveyard", "crypt");
	static final Identifier ALTAR = Identifier.fromNamespaceAndPath("graveyard", "altar");

	/**
	 * One held place: its start chunk, whether it's an altar, its rite room's heart, the chest of what they've taken (or
	 * the origin: none), the cells' lock (0: none), where a prisoner stands in each cell, who holds it, who of them has
	 * fallen, when it was cleared (-1: it stands), how often it has been manned, and how many of the dead have been brought
	 * in to it (dug up by a procession, {@link UnlitProcessions}, or sold them, {@link UnlitTalk}).
	 */
	public record Held(long key, boolean altar, BlockPos rite, BlockPos chest, long lock, List<BlockPos> cells, List<String> people,
		List<String> fallen, long cleared, int times, int bodies) {
		static final Codec<Held> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.LONG.fieldOf("key").forGetter(Held::key),
				Codec.BOOL.fieldOf("altar").forGetter(Held::altar),
				BlockPos.CODEC.fieldOf("rite").forGetter(Held::rite),
				BlockPos.CODEC.fieldOf("chest").forGetter(Held::chest),
				Codec.LONG.fieldOf("lock").forGetter(Held::lock),
				BlockPos.CODEC.listOf().fieldOf("cells").forGetter(Held::cells),
				Codec.STRING.listOf().fieldOf("people").forGetter(Held::people),
				Codec.STRING.listOf().fieldOf("fallen").forGetter(Held::fallen),
				Codec.LONG.fieldOf("cleared").forGetter(Held::cleared),
				Codec.INT.fieldOf("times").forGetter(Held::times),
				Codec.INT.optionalFieldOf("bodies", 0).forGetter(Held::bodies))
			.apply(i, Held::new));

		boolean standing() {
			return this.cleared < 0L;
		}
	}

	static final AttachmentType<List<Held>> HELD = AttachmentRegistry.create(JaymosKingdoms.id("unlit_held"), b -> b.persistent(Held.CODEC.listOf()));

	private UnlitCrypts() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.dimension() == Level.OVERWORLD && level.getGameTime() % LOOK_EVERY == 0L && level.getDifficulty() != Difficulty.PEACEFUL) {
				look(level);
			}
		});
	}

	// ---- the record -------------------------------------------------------------------------------------------------------

	private static List<Held> all(ServerLevel level) {
		return level.getAttachedOrElse(HELD, List.<Held>of());
	}

	private static @Nullable Held get(ServerLevel level, long key) {
		for (Held h : all(level)) {
			if (h.key() == key) {
				return h;
			}
		}
		return null;
	}

	private static void put(ServerLevel level, Held held) {
		List<Held> next = new ArrayList<>();
		for (Held h : all(level)) {
			if (h.key() != held.key()) {
				next.add(h);
			}
		}
		next.add(held);
		level.setAttached(HELD, List.copyOf(next));
	}

	/** (Unlit) One of {@code key}'s garrison has gone down or died; once all have, it is cleared. */
	static void fell(ServerLevel level, long key, UUID who) {
		ServerLevel world = Factions.level(level.getServer());
		Held h = get(world, key);
		if (h == null || h.fallen().contains(who.toString())) {
			return;
		}
		List<String> fallen = new ArrayList<>(h.fallen());
		fallen.add(who.toString());
		long cleared = h.cleared();
		if (h.standing() && fallen.containsAll(h.people())) {
			cleared = world.getGameTime();
			JaymosKingdoms.LOGGER.info("The Unlit's hold at {} is cleared", h.rite().toShortString());
		}
		put(world, new Held(h.key(), h.altar(), h.rite(), h.chest(), h.lock(), h.cells(), h.people(), List.copyOf(fallen), cleared, h.times(), h.bodies()));
	}

	/** The crypts that stand (not altars, not cleared), on the Overworld. */
	static List<Held> standing(ServerLevel level) {
		List<Held> out = new ArrayList<>();
		for (Held h : all(Factions.level(level.getServer()))) {
			if (!h.altar() && h.standing() && h.times() > 0) {
				out.add(h);
			}
		}
		return out;
	}

	/** Every place they hold or held, altars too, on the Overworld. */
	static List<Held> held(ServerLevel level) {
		return all(Factions.level(level.getServer()));
	}

	/** (the rite done, {@link UnlitRite}) The dead brought in to every crypt are spent. */
	static void spend(ServerLevel level) {
		ServerLevel world = Factions.level(level.getServer());
		for (Held h : all(world)) {
			if (h.bodies() > 0) {
				put(world, new Held(h.key(), h.altar(), h.rite(), h.chest(), h.lock(), h.cells(), h.people(), h.fallen(), h.cleared(), h.times(), 0));
			}
		}
	}

	/** {@code n} more of the dead brought in to {@code key}'s crypt. */
	static void brought(ServerLevel level, long key, int n) {
		ServerLevel world = Factions.level(level.getServer());
		Held h = get(world, key);
		if (h != null && n > 0) {
			put(world, new Held(h.key(), h.altar(), h.rite(), h.chest(), h.lock(), h.cells(), h.people(), h.fallen(), h.cleared(), h.times(),
				h.bodies() + n));
		}
	}

	// ---- finding them ------------------------------------------------------------------------------------------------------

	private static void look(ServerLevel level) {
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Set<Long> seen = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			int px = player.blockPosition().getX() >> 4, pz = player.blockPosition().getZ() >> 4;
			for (int cx = px - LOOK_CHUNKS; cx <= px + LOOK_CHUNKS; cx++) {
				for (int cz = pz - LOOK_CHUNKS; cz <= pz + LOOK_CHUNKS; cz++) {
					for (StructureStart start : Loaded.startsForStructure(level, cx, cz, (Structure s) -> {
						Identifier id = structures.getKey(s);
						return CRYPT.equals(id) || ALTAR.equals(id);
					})) {
						long key = start.getChunkPos().pack();
						if (!seen.add(key)) {
							continue;
						}
						boolean altar = ALTAR.equals(structures.getKey(start.getStructure()));
						if (visit(level, start, key, altar, player)) {
							// (one a look: it is a lot of blocks)
							return;
						}
					}
				}
			}
		}
	}

	/** {@code player} is near the place {@code start}: it is manned if it never was, or taken back if it may be; true if anything was done. */
	private static boolean visit(ServerLevel level, StructureStart start, long key, boolean altar, ServerPlayer player) {
		Held h = get(level, key);
		int tier = WorldTiers.of(player).ordinal();
		if (h == null) {
			if (altar && tier < Unlit.Rank.HIEROPHANT.tier) {
				return false;
			}
			if (!mostlyMade(level, start)) {
				return false;
			}
			man(level, start, key, altar, tier);
			return true;
		}
		if (h.altar() || h.standing() || h.times() == 0 || level.getGameTime() - h.cleared() < RETAKE_DAYS * DAY || !anotherNear(level, h)) {
			return false;
		}
		if (!mostlyMade(level, start)) {
			return false;
		}
		retake(level, start, h, tier);
		return true;
	}

	/**
	 * Whether most of {@code start}'s pieces ({@link #MADE_SHARE}) are made and loaded: a crypt reaches 80 blocks from its
	 * middle, more than a short view distance holds at once; the pieces not loaded yet are left as they are.
	 */
	private static boolean mostlyMade(ServerLevel level, StructureStart start) {
		int all = start.getPieces().size(), made = 0;
		for (StructurePiece piece : start.getPieces()) {
			if (made(level, piece.getBoundingBox())) {
				made++;
			}
		}
		return all > 0 && made >= all * MADE_SHARE;
	}

	private static boolean made(ServerLevel level, BoundingBox box) {
		return Loaded.made(level, box.minX() - EDGE, box.minZ() - EDGE, box.maxX() + EDGE, box.maxZ() + EDGE);
	}

	/** Another of their crypts, still held, within {@link #RETAKE_RANGE} of {@code h}. */
	private static boolean anotherNear(ServerLevel level, Held h) {
		for (Held o : all(level)) {
			if (o.key() != h.key() && !o.altar() && o.standing() && o.rite().distSqr(h.rite()) <= RETAKE_RANGE * RETAKE_RANGE) {
				return true;
			}
		}
		return false;
	}

	// ---- the place's parts --------------------------------------------------------------------------------------------------

	/** One piece of the place: what it is, and the floor in it (spots two high over solid ground). */
	private record Part(String name, BoundingBox box, List<BlockPos> floor) {
		boolean named(String... words) {
			for (String w : words) {
				if (this.name.contains(w)) {
					return true;
				}
			}
			return false;
		}
	}

	private static List<Part> parts(ServerLevel level, StructureStart start) {
		List<Part> out = new ArrayList<>();
		for (StructurePiece piece : start.getPieces()) {
			String name = piece instanceof PoolElementStructurePiece pool ? pool.getElement().toString() : "";
			BoundingBox box = piece.getBoundingBox();
			if (name.contains("/trap_") || !made(level, box)) {
				// (nobody keeps a post, a bed or a cell in the trapped halls: lava, tripwires)
				continue;
			}
			List<BlockPos> floor = new ArrayList<>();
			for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY() + 1, box.minZ(), box.maxX(), box.maxY() - 1, box.maxZ())) {
				if (floor(level, p)) {
					floor.add(p.immutable());
				}
			}
			if (!floor.isEmpty()) {
				out.add(new Part(name, box, floor));
			}
		}
		return out;
	}

	/** Someone can stand at {@code p}: air two high over a solid top, no water. */
	private static boolean floor(ServerLevel level, BlockPos p) {
		BlockState here = level.getBlockState(p);
		return here.isAir() && level.getBlockState(p.above()).isAir() && here.getFluidState().isEmpty()
			&& level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP);
	}

	/** The rite room: the crypt's great hall (room_02, room_04), else its library, else its entry, else its widest floor. */
	private static Part rite(List<Part> parts) {
		Part best = null;
		int bestScore = -1;
		for (Part p : parts) {
			int score = p.named("room_02", "room_04") ? 3_000_000 : p.named("library") ? 2_000_000 : p.named("start_room") ? 1_000_000 : 0;
			score += p.floor().size();
			if (score > bestScore) {
				best = p;
				bestScore = score;
			}
		}
		return best;
	}

	/** The floor spot nearest the middle of {@code part}. */
	private static BlockPos heart(Part part) {
		BlockPos mid = part.box().getCenter();
		BlockPos best = part.floor().getFirst();
		for (BlockPos p : part.floor()) {
			if (p.distSqr(mid) < best.distSqr(mid)) {
				best = p;
			}
		}
		return best;
	}

	// ---- manning ------------------------------------------------------------------------------------------------------------

	private static void man(ServerLevel level, StructureStart start, long key, boolean altar, int tier) {
		RandomSource random = level.getRandom();
		List<Part> parts = parts(level, start);
		if (parts.isEmpty()) {
			put(level, new Held(key, altar, start.getBoundingBox().getCenter(), BlockPos.ZERO, 0L, List.of(), List.of(), List.of(), 0L, 0, 0));
			return;
		}
		Part rite = rite(parts);
		BlockPos heart = heart(rite);
		Set<BlockPos> used = new HashSet<>();
		if (!altar) {
			unspawn(level, start.getBoundingBox());
		}
		// the rite: bones laid out at its heart, a ring of lit candles round them, a chest of what they've taken
		dressRite(level, rite, heart, used, random);
		BlockPos chest = altar ? BlockPos.ZERO : riteChest(level, rite, heart, used, random);
		// the cells and who is in them
		long lock = 0L;
		List<BlockPos> cells = List.of();
		if (!altar) {
			lock = random.nextLong() | 1L;
			cells = cells(level, parts, rite, lock, CELLS + (tier >= 2 ? 1 : 0), used, random);
			if (cells.isEmpty()) {
				lock = 0L;
			}
			int captives = CAPTIVES + (tier >= 2 ? 1 : 0);
			for (int i = 0; i < captives; i++) {
				BlockPos at = i < cells.size() ? cells.get(i) : spot(rite, used, random);
				if (at != null) {
					captive(level, at, random);
				}
			}
			bedrolls(level, parts, rite, used, random);
		}
		List<String> people = garrison(level, parts, rite, heart, key, altar, tier, lock, used, random);
		put(level, new Held(key, altar, heart, chest, lock, cells, people, List.of(), -1L, 1, 0));
		JaymosKingdoms.LOGGER.info("The Unlit hold the {} at {}: {} of them, {} cells", altar ? "altar" : "crypt", heart.toShortString(), people.size(), cells.size());
	}

	/** A cleared crypt taken back: a new garrison, and the empty cells filled. */
	private static void retake(ServerLevel level, StructureStart start, Held h, int tier) {
		RandomSource random = level.getRandom();
		List<Part> parts = parts(level, start);
		if (parts.isEmpty()) {
			return;
		}
		Part rite = rite(parts);
		Set<BlockPos> used = new HashSet<>();
		int captives = CAPTIVES + (tier >= 2 ? 1 : 0);
		for (BlockPos cell : h.cells()) {
			if (captives > 0 && free(level, cell)) {
				captive(level, cell, random);
				captives--;
			}
		}
		List<String> people = garrison(level, parts, rite, h.rite(), h.key(), false, tier, h.lock(), used, random);
		put(level, new Held(h.key(), false, h.rite(), h.chest(), h.lock(), h.cells(), people, List.of(), -1L, h.times() + 1, h.bodies()));
		JaymosKingdoms.LOGGER.info("The Unlit take back the crypt at {}", h.rite().toShortString());
	}

	/** (r2, r3) Who holds it by {@code tier}: the ranks the tier allows, at posts, and thralls; their ids. */
	private static List<String> garrison(ServerLevel level, List<Part> parts, Part rite, BlockPos heart, long key, boolean altar, int tier, long lock,
		Set<BlockPos> used, RandomSource random) {
		List<Unlit.Rank> ranks = new ArrayList<>();
		if (altar) {
			ranks.add(Unlit.Rank.HIEROPHANT);
			ranks.add(Unlit.Rank.DEACON);
			ranks.add(Unlit.Rank.ACOLYTE);
			ranks.add(Unlit.Rank.ACOLYTE);
		} else {
			if (tier >= Unlit.Rank.DEACON.tier) {
				ranks.add(Unlit.Rank.DEACON);
			}
			if (tier >= Unlit.Rank.GRAVEWRIGHT.tier) {
				ranks.add(Unlit.Rank.GRAVEWRIGHT);
			}
			if (tier >= Unlit.Rank.BONEREADER.tier) {
				ranks.add(Unlit.Rank.BONEREADER);
				if (tier >= 2) {
					ranks.add(Unlit.Rank.BONEREADER);
				}
			}
			int acolytes = 3 + random.nextInt(2);
			for (int i = 0; i < acolytes; i++) {
				ranks.add(Unlit.Rank.ACOLYTE);
			}
		}
		List<Part> elsewhere = new ArrayList<>(parts);
		elsewhere.remove(rite);
		if (elsewhere.isEmpty()) {
			elsewhere.add(rite);
		}
		Collections.shuffle(elsewhere, new java.util.Random(random.nextLong()));
		List<String> people = new ArrayList<>();
		Mob keeper = null;
		int keeperRank = -1;
		for (int i = 0; i < ranks.size(); i++) {
			Unlit.Rank rank = ranks.get(i);
			// the head of them and one more keep the rite room; the rest spread through the place
			Part part = i < 2 ? rite : elsewhere.get(i % elsewhere.size());
			BlockPos post = i == 0 ? heart.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random), 2) : spot(part, used, random);
			if (post == null || !floor(level, post)) {
				post = spot(part, used, random);
			}
			if (post == null) {
				continue;
			}
			Villager v = Unlit.make(level, rank, post, key);
			if (v == null) {
				continue;
			}
			people.add(v.getUUID().toString());
			candleBy(level, post, used, random);
			int keeps = rank == Unlit.Rank.DEACON ? 3 : rank == Unlit.Rank.BONEREADER ? 2 : rank == Unlit.Rank.GRAVEWRIGHT ? 1 : 0;
			if (rank != Unlit.Rank.HIEROPHANT && keeps > keeperRank) {
				keeper = v;
				keeperRank = keeps;
			}
		}
		if (keeper != null && lock != 0L) {
			keeper.setAttached(Unlit.KEY, lock);
		}
		// thralls: The Graveyard's corrupted illagers, the taken made theirs
		int thralls = 2 + random.nextInt(2);
		for (int i = 0; i < thralls; i++) {
			Part part = elsewhere.get(random.nextInt(elsewhere.size()));
			BlockPos at = spot(part, used, random);
			if (at == null) {
				continue;
			}
			EntityType<? extends Mob> type = tier >= 2 && i == 0 ? TGEntities.CORRUPTED_EVOKER.get()
				: random.nextBoolean() ? TGEntities.CORRUPTED_VINDICATOR.get() : TGEntities.CORRUPTED_PILLAGER.get();
			Mob m = Unlit.thrall(level, type, at, key);
			if (m != null) {
				people.add(m.getUUID().toString());
			}
		}
		return List.copyOf(people);
	}

	/** A free floor spot of {@code part}, kept apart from those used; null if none is left. */
	private static @Nullable BlockPos spot(Part part, Set<BlockPos> used, RandomSource random) {
		List<BlockPos> floor = part.floor();
		for (int tries = 0; tries < 24; tries++) {
			BlockPos p = floor.get(random.nextInt(floor.size()));
			boolean near = false;
			for (BlockPos u : used) {
				if (u.distManhattan(p) < 2) {
					near = true;
					break;
				}
			}
			if (!near) {
				used.add(p);
				return p;
			}
		}
		return null;
	}

	/** (d4) The place's spawners of the sect's thralls (acolytes, corrupted illagers) are taken out: nobody comes back. */
	private static void unspawn(ServerLevel level, BoundingBox box) {
		List<BlockPos> gone = new ArrayList<>();
		for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
			for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
				var chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (be instanceof SpawnerBlockEntity spawner && box.isInside(be.getBlockPos())
						&& spawner.getSpawner().getOrCreateDisplayEntity(level, be.getBlockPos()) instanceof CorruptedIllager) {
						gone.add(be.getBlockPos());
					}
				}
			}
		}
		for (BlockPos p : gone) {
			level.setBlock(p, Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	// ---- dressing (b4) --------------------------------------------------------------------------------------------------------

	private static BlockState candle(RandomSource random, int most) {
		Block colour = switch (random.nextInt(3)) {
			case 0 -> Blocks.DYED_CANDLE.pick(DyeColor.BLACK);
			case 1 -> Blocks.DYED_CANDLE.pick(DyeColor.GRAY);
			default -> Blocks.DYED_CANDLE.pick(DyeColor.WHITE);
		};
		return colour.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + random.nextInt(most)).setValue(AbstractCandleBlock.LIT, true);
	}

	private static void dressRite(ServerLevel level, Part rite, BlockPos heart, Set<BlockPos> used, RandomSource random) {
		level.setBlock(heart, TGBlocks.SKULL_WITH_RIB_CAGE.get().defaultBlockState(), Block.UPDATE_ALL);
		used.add(heart);
		List<BlockPos> ring = new ArrayList<>();
		for (BlockPos p : rite.floor()) {
			double d = Math.sqrt(p.distSqr(heart));
			if (p.getY() == heart.getY() && d >= 2.5 && d <= 4.5) {
				ring.add(p);
			}
		}
		Collections.shuffle(ring, new java.util.Random(random.nextLong()));
		int lit = 0;
		for (BlockPos p : ring) {
			if (lit >= RITE_CANDLES) {
				break;
			}
			boolean crowded = false;
			for (BlockPos u : used) {
				if (u.distManhattan(p) < 2) {
					crowded = true;
					break;
				}
			}
			if (!crowded) {
				level.setBlock(p, candle(random, 4), Block.UPDATE_ALL);
				used.add(p);
				lit++;
			}
		}
	}

	/** The rite room's chest, against a wall: a scholar's stolen notes and a blank book; null-safe (origin when none fits). */
	private static BlockPos riteChest(ServerLevel level, Part rite, BlockPos heart, Set<BlockPos> used, RandomSource random) {
		for (BlockPos p : rite.floor()) {
			Direction wall = wall(level, p);
			if (wall == null || used.contains(p) || p.distSqr(heart) < 9.0) {
				continue;
			}
			level.setBlock(p, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, wall.getOpposite()), Block.UPDATE_ALL);
			if (level.getBlockEntity(p) instanceof Container box) {
				box.setItem(random.nextInt(9), Unlit.notes(random.nextInt(Unlit.NOTES)));
				box.setItem(13 + random.nextInt(9), new ItemStack(Items.WRITABLE_BOOK));
			}
			used.add(p);
			return p;
		}
		return BlockPos.ZERO;
	}

	/** A solid wall beside {@code p}, or null. */
	private static @Nullable Direction wall(ServerLevel level, BlockPos p) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (solid(level, p.relative(d)) && solid(level, p.relative(d).above())) {
				return d;
			}
		}
		return null;
	}

	/** A lit candle by a post, against a wall if one is near. */
	private static void candleBy(ServerLevel level, BlockPos post, Set<BlockPos> used, RandomSource random) {
		for (BlockPos p : BlockPos.betweenClosed(post.offset(-2, 0, -2), post.offset(2, 0, 2))) {
			if (!p.equals(post) && floor(level, p) && wall(level, p) != null && !used.contains(p)) {
				BlockPos at = p.immutable();
				level.setBlock(at, candle(random, 2), Block.UPDATE_ALL);
				used.add(at);
				return;
			}
		}
	}

	/** Bed rolls (two carpets end to end) in the side rooms, a candle by each. */
	private static void bedrolls(ServerLevel level, List<Part> parts, Part rite, Set<BlockPos> used, RandomSource random) {
		List<Part> side = new ArrayList<>();
		for (Part p : parts) {
			if (p != rite && p.named("/end_", "corner")) {
				side.add(p);
			}
		}
		if (side.isEmpty()) {
			for (Part p : parts) {
				if (p != rite) {
					side.add(p);
				}
			}
			side.sort((a, b) -> Integer.compare(a.floor().size(), b.floor().size()));
		}
		int made = 0;
		for (Part part : side) {
			if (made >= BEDROLLS) {
				break;
			}
			for (BlockPos p : part.floor()) {
				Direction along = wall(level, p) == null ? null : wall(level, p).getClockWise();
				if (along == null || used.contains(p) || used.contains(p.relative(along)) || !floor(level, p.relative(along))) {
					continue;
				}
				BlockState carpet = Blocks.CARPET.pick(random.nextBoolean() ? DyeColor.GRAY : DyeColor.BROWN).defaultBlockState();
				level.setBlock(p, carpet, Block.UPDATE_ALL);
				level.setBlock(p.relative(along), carpet, Block.UPDATE_ALL);
				used.add(p);
				used.add(p.relative(along));
				candleBy(level, p, used, random);
				made++;
				break;
			}
		}
	}

	// ---- the cells (d5) -------------------------------------------------------------------------------------------------------

	/** A plain full block: no air, no water, nothing kept in it. */
	private static boolean solid(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		return !s.isAir() && !s.hasBlockEntity() && s.getFluidState().isEmpty() && s.isCollisionShapeFullBlock(level, p);
	}

	/**
	 * Up to {@code most} cells cut into the walls (not the rite room's): from a floor spot by a wall, a door in the wall and
	 * two blocks of room behind it, where the rock round it is whole. Where a prisoner stands in each.
	 */
	private static List<BlockPos> cells(ServerLevel level, List<Part> parts, Part rite, long lock, int most, Set<BlockPos> used, RandomSource random) {
		List<BlockPos> spots = new ArrayList<>();
		for (Part p : parts) {
			if (p != rite) {
				spots.addAll(p.floor());
			}
		}
		Collections.shuffle(spots, new java.util.Random(random.nextLong()));
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos s : spots) {
			if (out.size() >= most) {
				break;
			}
			boolean near = false;
			for (BlockPos c : out) {
				if (c.distManhattan(s) < CELL_APART * 2) {
					near = true;
					break;
				}
			}
			if (near || used.contains(s)) {
				continue;
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (cuttable(level, s, d)) {
					out.add(cut(level, s, d, lock));
					used.add(s);
					break;
				}
			}
		}
		return List.copyOf(out);
	}

	/** Whether a cell fits behind the wall {@code d} of floor spot {@code s}: all whole rock round a door and two blocks behind it. */
	private static boolean cuttable(ServerLevel level, BlockPos s, Direction d) {
		Direction side = d.getClockWise();
		for (int i = 1; i <= 4; i++) {
			BlockPos c = s.relative(d, i);
			for (int y = -1; y <= 2; y++) {
				if (!solid(level, c.above(y))) {
					return false;
				}
			}
			if (i >= 2 && i <= 3) {
				for (int y = 0; y <= 1; y++) {
					if (!solid(level, c.relative(side).above(y)) || !solid(level, c.relative(side.getOpposite()).above(y))) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** The cell cut: room behind, a locked spruce door in the wall; where a prisoner stands (at its back). */
	private static BlockPos cut(ServerLevel level, BlockPos s, Direction d, long lock) {
		for (int i = 2; i <= 3; i++) {
			BlockPos c = s.relative(d, i);
			level.setBlock(c, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(c.above(), Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		BlockPos door = s.relative(d);
		BlockState lower = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, d).setValue(DoorBlock.HINGE, DoorHingeSide.LEFT)
			.setValue(DoorBlock.OPEN, false).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
		level.setBlock(door, lower, Block.UPDATE_CLIENTS);
		level.setBlock(door.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
		Locks.put(level, door, new Locks.Fitted(lock, Locks.kind(lock), Locks.FORGED_LEVEL, -1, true, false));
		// (an old chain hung from the roof inside, to be held by)
		level.setBlock(s.relative(d, 2).above(), Blocks.IRON_CHAIN.defaultBlockState(), Block.UPDATE_ALL);
		return s.relative(d, 3).immutable();
	}

	/** No one stands in the cell at {@code cell}. */
	private static boolean free(ServerLevel level, BlockPos cell) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(cell).inflate(0.4, 0.5, 0.4), e -> e.isAlive()).isEmpty();
	}

	/** A cell of {@code key}'s left to put someone in. */
	static boolean hasCell(ServerLevel level, long key) {
		Held h = get(Factions.level(level.getServer()), key);
		return h != null && level == Factions.level(level.getServer()) && freeCell(level, h) != null;
	}

	private static @Nullable BlockPos freeCell(ServerLevel level, Held h) {
		for (BlockPos c : h.cells()) {
			if (free(level, c)) {
				return c;
			}
		}
		return null;
	}

	/** Someone taken from the nearest settlement held at {@code at}: a scholar or priest more often than not (d1). */
	private static void captive(ServerLevel level, BlockPos at, RandomSource random) {
		Faction home = Captives.nearestSettlement(level.getServer(), at);
		// (their town is told, but not where: d6)
		Villager v = Captives.take(level, at, home, false);
		if (v == null) {
			return;
		}
		if (random.nextFloat() < LEARNED_CAPTIVE) {
			v.setVillagerData(v.getVillagerData().withProfession(level.registryAccess(),
				random.nextBoolean() ? VillagerProfession.LIBRARIAN : VillagerProfession.CLERIC));
		}
		missed(level, home, v);
	}

	/**
	 * (d6) {@code v} is missed at {@code home}: the town's trouble (a rescue on its board, from the wilds) and word that goes
	 * round ("{@code unlit_missing}": who, and that it was at night), told from the town itself, never from where they're
	 * held.
	 */
	static void missed(ServerLevel level, @Nullable Faction home, Villager v) {
		if (home == null || Havens.is(level.getServer(), home)) {
			return;
		}
		TownTroubles.missing(level, home, v, home.seat(), false);
		RoadWord.word(level, "unlit_missing", "@" + v.getName().getString(), home.name(), "", "", home.seat(), 0);
	}

	/**
	 * (d3, from {@link Unlit}) {@code body}, down and alone, carried to a free cell of {@code key}'s: a player got up and
	 * shackled there, their writings taken to the rite room's chest; a villager held as a captive of the settlement nearest.
	 * False when there's no cell, or no home for a villager.
	 */
	static boolean take(ServerLevel level, long key, LivingEntity body) {
		Held h = get(Factions.level(level.getServer()), key);
		if (h == null || level != Factions.level(level.getServer())) {
			return false;
		}
		BlockPos cell = freeCell(level, h);
		if (cell == null) {
			return false;
		}
		Faction home = null;
		if (body instanceof Villager v) {
			// (their own town, where it can be told; else the nearest)
			home = Scraps.homeOf(level, v);
			if (home == null) {
				home = Captives.nearestSettlement(level.getServer(), cell);
			}
			if (home == null) {
				return false;
			}
		} else if (!(body instanceof ServerPlayer)) {
			return false;
		}
		Vec3 at = Vec3.atBottomCenterOf(cell);
		PowersCompat.getUp(level, body);
		body.setHealth(Math.max(body.getHealth(), Math.min(CARRIED_HEALTH, body.getMaxHealth())));
		if (body instanceof ServerPlayer player) {
			player.stopSleeping();
			player.teleportTo(level, at.x, at.y, at.z, Set.<net.minecraft.world.entity.Relative>of(), player.getYRot(), 0.0F, false);
			StoryHard.shackle(player, cell, TakersCellar.NO_CAMP);
			writings(level, h, player);
		} else if (body instanceof Villager v) {
			v.stopSleeping();
			v.teleportTo(at.x, at.y, at.z);
			Captives.hold(level, v, home);
			missed(level, home, v);
		}
		shut(level, h, cell);
		level.playSound(null, cell, net.minecraft.sounds.SoundEvents.CHAIN_PLACE, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.7F);
		return true;
	}

	/** (d7, {@link UnlitTalk}) The crypt whose cell {@code player} stands in, or null. */
	static @Nullable Held cellOf(ServerLevel level, LivingEntity who) {
		if (level != Factions.level(level.getServer())) {
			return null;
		}
		for (Held h : all(level)) {
			for (BlockPos c : h.cells()) {
				if (Vec3.atBottomCenterOf(c).distanceToSqr(who.position()) <= 2.5 * 2.5) {
					return h;
				}
			}
		}
		return null;
	}

	/**
	 * (d7) {@code player}'s cell of {@code h} is opened: its lock off, its door swung back. The lock is put back on the cell
	 * when the next one is put in it ({@link #take}).
	 */
	static void open(ServerLevel level, Held h, LivingEntity who) {
		for (BlockPos c : h.cells()) {
			if (Vec3.atBottomCenterOf(c).distanceToSqr(who.position()) > 2.5 * 2.5) {
				continue;
			}
			BlockPos door = doorOf(level, c);
			if (door == null) {
				return;
			}
			Locks.Fitted f = Locks.raw(level, door);
			if (f != null) {
				Locks.put(level, door, new Locks.Fitted(f.key(), f.kind(), f.level(), f.faction(), false, f.night()));
			}
			BlockState state = level.getBlockState(door);
			if (state.getBlock() instanceof DoorBlock) {
				level.setBlock(door, state.setValue(DoorBlock.OPEN, true), Block.UPDATE_CLIENTS);
				swing(level, door.above(), true);
				level.playSound(null, door, net.minecraft.sounds.SoundEvents.WOODEN_DOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 0.8F);
			}
			return;
		}
	}

	private static void swing(ServerLevel level, BlockPos upper, boolean open) {
		BlockState state = level.getBlockState(upper);
		if (state.getBlock() instanceof DoorBlock) {
			level.setBlock(upper, state.setValue(DoorBlock.OPEN, open), Block.UPDATE_CLIENTS);
		}
	}

	/** The lower half of the door of the cell whose back is {@code cell}, or null if it's gone. */
	private static @Nullable BlockPos doorOf(ServerLevel level, BlockPos cell) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos door = cell.relative(d, 2);
			if (level.getBlockState(door).getBlock() instanceof DoorBlock && level.getBlockState(door).getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				return door;
			}
		}
		return null;
	}

	/** The cell's door, shut and locked again (someone put in it). */
	private static void shut(ServerLevel level, Held h, BlockPos cell) {
		BlockPos door = doorOf(level, cell);
		if (door == null || h.lock() == 0L) {
			return;
		}
		Locks.Fitted f = Locks.raw(level, door);
		if (f != null && !f.locked()) {
			Locks.put(level, door, new Locks.Fitted(f.key(), f.kind(), f.level(), f.faction(), true, f.night()));
		}
		BlockState state = level.getBlockState(door);
		if (state.getValue(DoorBlock.OPEN)) {
			level.setBlock(door, state.setValue(DoorBlock.OPEN, false), Block.UPDATE_CLIENTS);
			swing(level, door.above(), false);
		}
	}

	/** (d1) What {@code player} carried that's written (books, Chronicle pages, notes) goes to the rite room's chest. */
	private static void writings(ServerLevel level, Held h, ServerPlayer player) {
		Container chest = h.chest().equals(BlockPos.ZERO) ? null : level.getBlockEntity(h.chest()) instanceof Container c ? c : null;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.isEmpty() || !written(stack)) {
				continue;
			}
			inventory.setItem(i, ItemStack.EMPTY);
			if (chest == null || !into(chest, stack)) {
				Entity drop = new net.minecraft.world.entity.item.ItemEntity(level, h.rite().getX() + 0.5, h.rite().getY() + 0.5, h.rite().getZ() + 0.5, stack);
				level.addFreshEntity(drop);
			}
		}
	}

	private static boolean written(ItemStack stack) {
		if (stack.is(Items.WRITTEN_BOOK) || stack.is(Items.WRITABLE_BOOK) || stack.is(TGItems.DIARY_PAGE.get())) {
			return true;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return JaymosKingdoms.MOD_ID.equals(id.getNamespace()) && (id.getPath().endsWith("_notes") || id.getPath().endsWith("journal"));
	}

	private static boolean into(Container chest, ItemStack stack) {
		for (int i = 0; i < chest.getContainerSize(); i++) {
			if (chest.getItem(i).isEmpty()) {
				chest.setItem(i, stack);
				return true;
			}
		}
		return false;
	}

	/** The key to a crypt's cells ({@code lock}). */
	static ItemStack key(long lock) {
		ItemStack key = new ItemStack(Locks.KEY);
		key.set(Locks.LOCK_ID, lock);
		key.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.unlit_cell_key").withStyle(ChatFormatting.WHITE));
		return key;
	}
}
