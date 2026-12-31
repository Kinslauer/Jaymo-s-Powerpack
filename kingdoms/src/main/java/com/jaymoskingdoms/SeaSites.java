package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.SeaTop;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who is aboard the boats Moog's Ocean Structures floats (LGPL-3.0, by FinnDog; the mod is shipped unchanged and builds
 * them itself; without it nothing here happens). {@link IllagerSites} finds them and moves people in as it does for its
 * own places ({@link IllagerSites#PLANS}, paths under {@link #PREFIX}); this class says where on a deck they stand and
 * who the peaceful ones are:
 * <ul>
 * <li>the <b>long ships</b>: barbarians, who hold their ship and never raid from it (a camp of {@link IllagerSites});</li>
 * <li>the <b>hauling ship</b>: a skipper who trades (a villager with a trade) and his haulers;</li>
 * <li>the <b>small ship</b>: a realm's fishing smack, cast off with its fishermen aboard ({@link #smack});</li>
 * <li>the <b>travel ship</b>: a skipper and passengers;</li>
 * <li>the <b>wanderer raft</b>: one drifter, for hire like any other ({@link Drifters#adrift}), who never moves along.</li>
 * </ul>
 * Every boat with a crew (all but the raft) also gets a ship's helm ({@link #helm}), so whoever skippers her has a wheel
 * to steer by, and a player can take her, sail her, and draw plans of her. Andy (2026-11-26), spawned on a long ship that
 * had none: "all ships should at this point". So she's rigged the moment the last of her chunks is made ({@link #rig}),
 * not when her people move in: the helm, and on a long ship her guns in the rails ({@link #guns}), each with a barrel of
 * powder and round shot behind its breech that her pillagers load it from ({@link DeckGuns}).
 */
public final class SeaSites {
	static final String MOD = "mos", PREFIX = "mos/";
	static final String LONG_SHIP = PREFIX + "long_ship", HAULER_SHIP = PREFIX + "hauling_ship_1", SMALL_SHIP = PREFIX + "ship_small",
		TRAVEL_SHIP = PREFIX + "rare_travel_ship", RAFT = PREFIX + "wanderer_raft";
	/**
	 * Towns and Towers' pillagers' ship, whose people are the long ships' kind (Andy's picks, 2026-12-23: she "acts like
	 * the long ships"). {@link TownsTowersShips} rigs her, helm and guns; everything after is as for a long ship.
	 */
	static final String PILLAGER_SHIP = "tt/pillager_outpost_ocean";
	/** The peaceful folk's roles (MCA villagers of no settlement). */
	static final int SKIPPER = 120, HAULER = 121, FISHER = 122, PASSENGER = 123;
	/** A small ship's site once she's a realm's smack ({@link #smack}): sailed away, or left empty. */
	static final String AWAY = "fishers", MOORED = "moored";
	/** How far each keeps from where they were put (a deck is small). */
	static final int ROAM = 5;
	/** The most deck spots looked for, and how far apart they are kept (blocks). */
	static final int SPOTS = 10, APART = 2;
	/** The same, on the pillagers' ship: her hands and a warlord. */
	static final int PILLAGER_SPOTS = 14;
	/**
	 * A long ship's guns: this many a side, at these shares of the stretch her rails run (the nearest place in them that
	 * takes one, never nearer another than this), and the powder and round shot in the barrel behind each one's breech.
	 */
	static final int GUNS_A_SIDE = 3, GUN_GAP = 4, GUN_POWDER = 8, GUN_SHOT = 8;
	static final float[] GUN_AT = {0.5F, 0.1F, 0.9F};

	/** What one of Moog's boats was rigged with when she was made: her helm (none: no deck for one) and her guns (packed). */
	record Rig(Optional<BlockPos> helm, List<Long> guns) {
		static final Codec<Rig> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.optionalFieldOf("helm").forGetter(Rig::helm),
				Codec.LONG.listOf().optionalFieldOf("guns", List.of()).forGetter(Rig::guns))
			.apply(i, Rig::new));
	}

	/** On the Overworld: every boat rigged so far (her start chunk, packed → what she got). Saved, so none is rigged twice. */
	static final AttachmentType<Map<String, Rig>> RIGGED = AttachmentRegistry.create(JaymosKingdoms.id("sea_sites_rigged"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Rig.CODEC)));
	/**
	 * On the Overworld: the boats (of every kind we rig: "mos:" Moog's, "tt:" Towns and Towers', "tidal:" Tidal Towns',
	 * then the boat's key) whose helm has been set at her stern ({@link #helm}), or moved there from where the old rule
	 * set it ({@link #restern}). Andy's pick: old wrong helms on ships nobody has cast off move the next time they load.
	 */
	static final AttachmentType<List<String>> ASTERN = AttachmentRegistry.create(JaymosKingdoms.id("helms_astern"),
		builder -> builder.persistent(Codec.STRING.listOf()));

	/** Whether the boat {@code key} ({@link #ASTERN}) has had her helm set at her stern. */
	static boolean astern(ServerLevel level, String key) {
		return Factions.level(level.getServer()).getAttachedOrElse(ASTERN, List.of()).contains(key);
	}

	/** The boat {@code key} ({@link #ASTERN}) has had her helm set at her stern. */
	static void setAstern(ServerLevel level, String key) {
		ServerLevel home = Factions.level(level.getServer());
		List<String> all = home.getAttachedOrElse(ASTERN, List.of());
		if (!all.contains(key)) {
			List<String> next = new ArrayList<>(all);
			next.add(key);
			home.setAttached(ASTERN, List.copyOf(next));
		}
	}

	/**
	 * The helm at {@code old} on the boat in {@code box}, set where the old rule put it (near either end, facing the other,
	 * never asking which end was her bow), moved to her stern facing her bow ({@link #helm}): the place it stood is given
	 * back (open air if it stood on her deck; a plank like the deck beside it if it took a plank's place), and the lines
	 * she lies on and the box she casts off within go with it ({@link com.jaymoskingdoms.sailing.Ship#moveHelm}). Where
	 * her helm is now (where it was, if nowhere else will do), or null if there's no helm at {@code old} (she was cast
	 * off and sailed, or someone broke it): nothing done.
	 */
	static @Nullable BlockPos restern(ServerLevel level, BlockPos old, BoundingBox box) {
		return restern(level, old, box, SeaTop.at(level, box));
	}

	/** {@link #restern(ServerLevel, BlockPos, BoundingBox)} with the sea's level beside her known ({@code sea}: the first height above its top). */
	static @Nullable BlockPos restern(ServerLevel level, BlockPos old, BoundingBox box, int sea) {
		BlockState was = level.getBlockState(old);
		if (!was.is(com.jaymoskingdoms.sailing.Sailing.HELM)) {
			return null;
		}
		BlockPos under = old.below();
		BlockState back = Blocks.AIR.defaultBlockState();
		if (level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockState beside = level.getBlockState(old.relative(d));
				if (beside.isCollisionShapeFullBlock(level, old.relative(d)) && level.getBlockEntity(old.relative(d)) == null) {
					back = beside;
					break;
				}
			}
		}
		level.setBlockAndUpdate(old, back);
		BlockPos now = helm(level, box, sea);
		if (now == null) {
			level.setBlockAndUpdate(old, was);
			return old;
		}
		if (!now.equals(old)) {
			com.jaymoskingdoms.sailing.Ship.moveHelm(level, old, now);
		}
		JaymosKingdoms.LOGGER.info("The helm at {} moved to her stern: {}", old.toShortString(), now.toShortString());
		return now;
	}

	/** Boats whose chunks were loaded this tick (start chunk, packed → structure), looked at at the tick's end. */
	private static final Map<Long, Structure> TO_RIG = new HashMap<>();

	/** What a hauling ship's skipper might deal in. */
	private static final List<ResourceKey<VillagerProfession>> GOODS = List.of(VillagerProfession.FARMER, VillagerProfession.MASON,
		VillagerProfession.SHEPHERD, VillagerProfession.LEATHERWORKER, VillagerProfession.TOOLSMITH, VillagerProfession.CARTOGRAPHER);

	private SeaSites() {
	}

	static void register() {
		for (int role : new int[] {SKIPPER, HAULER, FISHER, PASSENGER}) {
			Folk.defineRole(new Folk.Role(role, roleName(role), false, false, null, (folk, faction) -> {
			}));
		}
		// a boat is rigged as soon as all of her is made: each of her chunks, as it loads, has her looked at
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (level != Factions.level(level.getServer())) {
				return;
			}
			var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
			for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
				Identifier id = registry.getKey(e.getKey());
				String path = id == null ? null : path(id);
				if (path != null && rigged(path)) {
					for (long ref : e.getValue()) {
						TO_RIG.put(ref, e.getKey());
					}
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (TO_RIG.isEmpty()) {
				return;
			}
			ServerLevel level = Factions.level(server);
			var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
			Map<Long, Structure> due = Map.copyOf(TO_RIG);
			TO_RIG.clear();
			Map<String, Rig> done = rigs(server);
			for (Map.Entry<Long, Structure> e : due.entrySet()) {
				Rig had = done.get(Long.toString(e.getKey()));
				if (had != null && standing(level, had) && astern(level, "mos:" + e.getKey())) {
					continue;
				}
				net.minecraft.world.level.ChunkPos from = net.minecraft.world.level.ChunkPos.unpack(e.getKey());
				ChunkAccess startChunk = level.getChunkSource().getChunkNow(from.x(), from.z());
				StructureStart start = startChunk == null ? null : startChunk.getStartForStructure(e.getValue());
				Identifier id = registry.getKey(e.getValue());
				String path = id == null ? null : path(id);
				if (start == null || !start.isValid() || path == null) {
					continue;
				}
				BoundingBox box = start.getBoundingBox();
				// (not yet all made: the last of her chunks to load looks again)
				if (Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
					rig(level, e.getKey(), path, box);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TO_RIG.clear());
		// (2026-12-11) an op standing on a Moog's boat: what she is, her rig, and a helm set now if she has none
		net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
			net.minecraft.commands.Commands.literal("kingdom").then(net.minecraft.commands.Commands.literal("boat")
				.requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS))
				.executes(c -> {
					net.minecraft.server.level.ServerPlayer player = c.getSource().getPlayerOrException();
					for (String line : inspect(player)) {
						c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
					}
					return 1;
				}))));
		DeckGuns.register();
	}

	/** Whether the boat at {@code path} is rigged when she's made: one a helm goes on ({@link #sails}). */
	static boolean rigged(String path) {
		return sails(path);
	}

	static Map<String, Rig> rigs(net.minecraft.server.MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(RIGGED, Map.of());
	}

	/** {@code rig} put down as the boat {@code key}'s (a Moog's boat's start chunk, packed; another mod's under its own mark). */
	static void record(ServerLevel level, String key, Rig rig) {
		Map<String, Rig> next = new HashMap<>(rigs(level.getServer()));
		next.put(key, rig);
		Factions.level(level.getServer()).setAttached(RIGGED, Map.copyOf(next));
	}

	/**
	 * The boat at {@code path} in {@code box}, started in the chunk {@code ref}, rigged (once: what she got the first time
	 * after that): her helm ({@link #helm}), and a long ship's guns ({@link #guns}).
	 */
	static Rig rig(ServerLevel level, long ref, String path, BoundingBox box) {
		Map<String, Rig> all = rigs(level.getServer());
		Rig had = all.get(Long.toString(ref));
		String mark = "mos:" + ref;
		if (had != null && had.helm().isPresent() && standing(level, had) && !astern(level, mark)) {
			// (a helm the old rule set, near whichever end had deck, facing the other: at her stern now, facing her bow;
			// the raft's is set by her own rigging, TraderRafts)
			setAstern(level, mark);
			BlockPos now = path.equals(RAFT) ? null : restern(level, had.helm().get(), box);
			if (now == null || now.equals(had.helm().get())) {
				return had;
			}
			Rig moved = new Rig(Optional.of(now), had.guns());
			Map<String, Rig> next = new HashMap<>(all);
			next.put(Long.toString(ref), moved);
			Factions.level(level.getServer()).setAttached(RIGGED, Map.copyOf(next));
			return moved;
		}
		// (2026-12-11, Andy's second clip of the same boat) a helm on record that isn't standing there (never set, broken,
		// built over) counts as none, as long as there's still a boat there to set one on
		if (had != null && (standing(level, had) || !sails(path))) {
			return had;
		}
		if (had != null && !afloat(level, path, box)) {
			JaymosKingdoms.LOGGER.info("The {} at {} has no helm and no deck to stand one on (sea level {}, box y {} to {})", path,
				box.getCenter().toShortString(), SeaTop.at(level, box), box.minY(), box.maxY());
			return had;
		}
		// (2026-12-11, Andy's clip: a crewed boat with no helm) one rigged before with none is looked at again each time
		// she's loaded, with the wider search below, until she has one
		BlockPos helm = sails(path) ? helmFor(level, path, box) : null;
		if (had != null && helm == null) {
			JaymosKingdoms.LOGGER.info("The {} at {} still has no helm: nowhere on her deck takes one (sea level {}, box y {} to {})",
				path, box.getCenter().toShortString(), SeaTop.at(level, box), box.minY(), box.maxY());
			return had;
		}
		List<Long> guns = had != null ? had.guns() : path.equals(LONG_SHIP) ? guns(level, box) : List.of();
		Rig rig = new Rig(Optional.ofNullable(helm), guns);
		if (helm != null) {
			// (Moog's boats are solid below their decks: cast off, she keeps the lines she lies on, Ship#LINES)
			com.jaymoskingdoms.sailing.Ship.laidOn(level, helm, com.jaymoskingdoms.sailing.Ship.AS_SHE_LIES);
			// (and only what's hers: not the sea bed under her keel, nor a boat lying against her)
			com.jaymoskingdoms.sailing.Ship.boundTo(level, helm, box);
		}
		record(level, Long.toString(ref), rig);
		setAstern(level, mark);
		JaymosKingdoms.LOGGER.info("Rigged the {} at {}: helm {}, {} guns", path, box.getCenter().toShortString(),
			helm == null ? "none" : helm.toShortString(), guns.size());
		return rig;
	}

	/**
	 * The Moog's boats whose pieces cover {@code player}'s chunk: for each, her kind, box, sea level, rig on record, whether
	 * that helm stands, whether she has deck, and what rigging her now gives (a helm set if she had none). For /kingdom boat.
	 */
	static List<String> inspect(net.minecraft.server.level.ServerPlayer player) {
		ServerLevel level = Factions.level(player.level().getServer());
		List<String> out = new ArrayList<>();
		if (player.level() != level) {
			out.add("Only boats in the overworld are rigged.");
			return out;
		}
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		ChunkAccess here = level.getChunk(player.blockPosition());
		for (Map.Entry<Structure, LongSet> e : here.getAllReferences().entrySet()) {
			Identifier id = registry.getKey(e.getKey());
			String path = id == null ? null : path(id);
			if (path == null) {
				continue;
			}
			for (long ref : e.getValue()) {
				net.minecraft.world.level.ChunkPos from = net.minecraft.world.level.ChunkPos.unpack(ref);
				StructureStart start = level.getChunk(from.x(), from.z()).getStartForStructure(e.getKey());
				if (start == null || !start.isValid()) {
					out.add(id + ": no valid start at chunk " + from.x() + " " + from.z());
					continue;
				}
				BoundingBox box = start.getBoundingBox();
				Rig had = rigs(level.getServer()).get(Long.toString(ref));
				out.add(id + " box " + box.minX() + " " + box.minY() + " " + box.minZ() + " to " + box.maxX() + " " + box.maxY() + " " + box.maxZ()
					+ ", sea level " + SeaTop.at(level, box) + " (the level's own " + level.getSeaLevel() + "), sails " + sails(path));
				out.add("on record: " + (had == null ? "never rigged" : had.helm().map(h -> "helm at " + h.toShortString()
					+ (standing(level, had) ? " (standing)" : " (not there: " + level.getBlockState(h).getBlock() + ")")).orElse("rigged with no helm"))
					+ ", deck spots " + deck(level, box, level.getRandom()).size() + ", made " + Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()));
				if (sails(path)) {
					Rig now = rig(level, ref, path, box);
					out.add("now: " + now.helm().map(h -> "helm at " + h.toShortString()).orElse("still no helm (see the server log)"));
				}
			}
		}
		if (out.isEmpty()) {
			out.add("No Moog's boat covers this chunk.");
		}
		return out;
	}

	/** Whether {@code rig}'s helm is on record and still stands where it was set (a loaded chunk; unloaded counts as standing). */
	static boolean standing(ServerLevel level, Rig rig) {
		BlockPos at = rig.helm().orElse(null);
		if (at == null) {
			return false;
		}
		return !Loaded.made(level, at) || level.getBlockState(at).is(com.jaymoskingdoms.sailing.Sailing.HELM);
	}

	/** Her helm as rigged, if it still stands there; else one set now ({@link #helm}), or null. */
	static @Nullable BlockPos helmOf(ServerLevel level, long ref, String path, BoundingBox box) {
		if (path.equals(PILLAGER_SHIP)) {
			return TownsTowersShips.helmOf(level, ref);
		}
		BlockPos at = rig(level, ref, path, box).helm().orElse(null);
		if (at != null && level.getBlockState(at).is(com.jaymoskingdoms.sailing.Sailing.HELM)) {
			return at;
		}
		BlockPos helm = helmFor(level, path, box);
		if (helm != null) {
			com.jaymoskingdoms.sailing.Ship.laidOn(level, helm, com.jaymoskingdoms.sailing.Ship.AS_SHE_LIES);
			// (and only what's hers: not the sea bed under her keel, nor a boat lying against her)
			com.jaymoskingdoms.sailing.Ship.boundTo(level, helm, box);
		}
		return helm;
	}

	/**
	 * A long ship's guns, in her rails. Her main deck is the floor most of her middle line stands at ({@link #floor});
	 * every place along her where her rail meets that deck ({@link #railAt}) could take one, and {@link #GUNS_A_SIDE} a
	 * side go in, spread along her waist (at {@link #GUN_AT} of the stretch her rails run, never nearer each other than
	 * {@link #GUN_GAP}): a ship's cannon set in the rail, facing outboard over open water, and a barrel of
	 * {@link #GUN_POWDER} powder and {@link #GUN_SHOT} round shot on the deck behind its breech, which is what she's loaded
	 * from (real powder and shot: when it's spent, she's quiet, and whoever takes her has what's left). Where they went (packed).
	 */
	static List<Long> guns(ServerLevel level, BoundingBox box) {
		boolean alongX = box.getXSpan() >= box.getZSpan();
		int lo = alongX ? box.minX() : box.minZ(), hi = alongX ? box.maxX() : box.maxZ();
		int mid = alongX ? (box.minZ() + box.maxZ()) / 2 : (box.minX() + box.maxX()) / 2;
		int half = (alongX ? box.getZSpan() : box.getXSpan()) / 2;
		int sea = SeaTop.at(level, box);
		int top = Math.min(box.maxY(), sea + 12);
		// her main deck
		Map<Integer, Integer> floors = new HashMap<>();
		for (int along = lo; along <= hi; along++) {
			for (int off = -1; off <= 1; off++) {
				int f = floor(level, alongX ? new BlockPos(along, top, mid + off) : new BlockPos(mid + off, top, along), sea);
				if (f != Integer.MIN_VALUE) {
					floors.merge(f, 1, Integer::sum);
				}
			}
		}
		int deck = floors.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Integer.MIN_VALUE);
		List<Long> out = new ArrayList<>();
		if (deck == Integer.MIN_VALUE) {
			return out;
		}
		for (int side : new int[] {1, -1}) {
			Direction way = alongX ? (side > 0 ? Direction.SOUTH : Direction.NORTH) : (side > 0 ? Direction.EAST : Direction.WEST);
			List<BlockPos[]> rails = new ArrayList<>();
			for (int along = lo; along <= hi; along++) {
				BlockPos[] r = railAt(level, alongX, along, mid, half, side, way, top, deck, sea);
				if (r != null) {
					rails.add(r);
				}
			}
			if (rails.isEmpty()) {
				continue;
			}
			int first = coord(rails.get(0)[0], alongX), last = coord(rails.get(rails.size() - 1)[0], alongX);
			List<BlockPos[]> picked = new ArrayList<>();
			for (float share : GUN_AT) {
				int want = first + Math.round((last - first) * share);
				BlockPos[] best = null;
				for (BlockPos[] r : rails) {
					int at = coord(r[0], alongX);
					boolean near = false;
					for (BlockPos[] p : picked) {
						near |= Math.abs(coord(p[0], alongX) - at) < GUN_GAP;
					}
					if (!near && (best == null || Math.abs(at - want) < Math.abs(coord(best[0], alongX) - want))) {
						best = r;
					}
				}
				if (best != null && picked.size() < GUNS_A_SIDE) {
					picked.add(best);
				}
			}
			for (BlockPos[] r : picked) {
				gun(level, r[0], r[1], way);
				out.add(r[0].asLong());
			}
		}
		return out;
	}

	/** A gun set at {@code at}, facing {@code way}, with a barrel of powder and round shot at {@code store} behind its breech. */
	static void gun(ServerLevel level, BlockPos at, BlockPos store, Direction way) {
		level.setBlockAndUpdate(at, com.jaymoskingdoms.sailing.Sailing.CANNON.defaultBlockState()
			.setValue(com.jaymoskingdoms.sailing.ShipCannonBlock.FACING, way));
		level.setBlockAndUpdate(store, Blocks.BARREL.defaultBlockState());
		if (level.getBlockEntity(store) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel) {
			barrel.setItem(0, new ItemStack(Items.GUNPOWDER, GUN_POWDER));
			barrel.setItem(1, new ItemStack(com.jaymoskingdoms.sailing.Sailing.ROUND_SHOT, GUN_SHOT));
			barrel.setChanged();
		}
	}

	private static int coord(BlockPos at, boolean alongX) {
		return alongX ? at.getX() : at.getZ();
	}

	/**
	 * Her rail across her at {@code along}, on {@code side}: walking out from her middle line over her main deck (the
	 * columns open from above down to a floor at {@code deck}), the first column that isn't. Its block at deck height must
	 * be a rail a gun can take the place of (solid and waist high or more, not a chest, a gate, a door or a hatch), her
	 * side under it, clear air beyond it; the deck just inboard of it takes the barrel. {gun, barrel}, or null.
	 */
	private static BlockPos @Nullable [] railAt(ServerLevel level, boolean alongX, int along, int mid, int half, int side, Direction out, int top,
		int deck, int sea) {
		BlockPos inboard = null;
		for (int off = 0; off <= half + 1; off++) {
			int across = mid + side * off;
			BlockPos column = alongX ? new BlockPos(along, top, across) : new BlockPos(across, top, along);
			int floor = floor(level, column, sea);
			if (inboard == null) {
				if (floor == deck && off <= 3) {
					inboard = column.atY(deck);
				}
				if (off >= 3 && inboard == null) {
					return null;
				}
				continue;
			}
			if (floor == deck) {
				inboard = column.atY(deck);
				continue;
			}
			BlockPos rail = column.atY(deck);
			BlockPos beyond = rail.relative(out);
			BlockState there = level.getBlockState(rail);
			net.minecraft.world.phys.shapes.VoxelShape shape = there.getCollisionShape(level, rail);
			if (shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.45 || there.canBeReplaced() || level.getBlockEntity(rail) instanceof RandomizableContainerBlockEntity
				|| there.is(net.minecraft.tags.BlockTags.FENCE_GATES) || there.is(net.minecraft.tags.BlockTags.DOORS)
				|| there.is(net.minecraft.tags.BlockTags.TRAPDOORS) || there.is(com.jaymoskingdoms.sailing.Sailing.HELM)
				|| there.is(com.jaymoskingdoms.sailing.Sailing.CANNON)
				|| level.getBlockState(rail.below()).getCollisionShape(level, rail.below()).isEmpty()
				|| !clear(level, beyond) || !clear(level, beyond.above())) {
				return null;
			}
			return new BlockPos[] {rail, inboard};
		}
		return null;
	}

	/**
	 * The floor of the column {@code column} (its x and z; its y the top looked from): the height of the first place,
	 * coming down through clear air, with something solid under it, dry, above the sea; MIN_VALUE if there's none.
	 */
	private static int floor(ServerLevel level, BlockPos column, int sea) {
		for (int y = column.getY(); y > sea; y--) {
			BlockPos at = column.atY(y);
			if (!clear(level, at)) {
				return Integer.MIN_VALUE;
			}
			BlockPos under = at.below();
			if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
				return clear(level, at.above()) && level.getFluidState(under).isEmpty() ? y : Integer.MIN_VALUE;
			}
		}
		return Integer.MIN_VALUE;
	}

	static String roleName(int role) {
		return switch (role) {
			case SKIPPER -> "sea_skipper";
			case HAULER -> "sea_hauler";
			case FISHER -> "sea_fisher";
			default -> "sea_passenger";
		};
	}

	static boolean isRole(int role) {
		return role >= SKIPPER && role <= PASSENGER;
	}

	/** The plan path of one of Moog's boats we put people on (null: not one). */
	static @Nullable String path(Identifier id) {
		if (id.toString().equals(TownsTowersShips.PILLAGER_SHIP)) {
			return PILLAGER_SHIP;
		}
		if (!id.getNamespace().equals(MOD)) {
			return null;
		}
		String path = PREFIX + id.getPath();
		return IllagerSites.PLANS.containsKey(path) ? path : null;
	}

	static boolean is(String path) {
		return path.startsWith(PREFIX) || path.equals(PILLAGER_SHIP);
	}

	/** Whether the boat at {@code path} is a sea rover's: a camp of pillagers' who put to sea in her ({@link PillagerShips}). */
	static boolean rover(String path) {
		return path.equals(LONG_SHIP) || path.equals(PILLAGER_SHIP);
	}

	/** The structure {@code path} is, by its own mod's id. */
	static String structure(String path) {
		return path.equals(PILLAGER_SHIP) ? TownsTowersShips.PILLAGER_SHIP : MOD + ":" + path.substring(PREFIX.length());
	}

	/**
	 * Places to stand on the boat in {@code box}: above the waterline, something solid underfoot, two blocks of room, dry;
	 * the highest such spot of each column, spread out, at most {@link #SPOTS}.
	 */
	public static List<BlockPos> deck(ServerLevel level, BoundingBox box, RandomSource random) {
		return deck(level, box, random, SPOTS);
	}

	/** {@link #deck(ServerLevel, BoundingBox, RandomSource)}, at most {@code most} of them. */
	static List<BlockPos> deck(ServerLevel level, BoundingBox box, RandomSource random, int most) {
		List<BlockPos> all = new ArrayList<>();
		int sea = SeaTop.at(level, box);
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = Math.min(box.maxY(), sea + 12); y >= sea; y--) {
					BlockPos at = new BlockPos(x, y, z);
					if (!clear(level, at)) {
						// (a mast, a rail, a cabin wall: nothing under it counts as deck)
						break;
					}
					BlockPos under = at.below();
					if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
						if (clear(level, at.above()) && level.getFluidState(under).isEmpty() && y > sea) {
							all.add(at);
						}
						break;
					}
				}
			}
		}
		List<BlockPos> picked = new ArrayList<>();
		while (!all.isEmpty() && picked.size() < most) {
			BlockPos at = all.remove(random.nextInt(all.size()));
			boolean crowded = false;
			for (BlockPos p : picked) {
				crowded |= p.closerThan(at, APART);
			}
			if (!crowded) {
				picked.add(at);
			}
		}
		return picked;
	}

	/**
	 * Whether the boat at {@code path} is one a helm goes on: every one with a crew (a long ship, the hauling ship, the small
	 * ship, the travel ship). Andy (2026-11-22), meeting a ship's folk at sea: the ship "should spawn with a helm placed, so
	 * the villager i met out there has a realistic reason". (2026-12-11) The wanderer raft too, her trader's ship
	 * ({@link TraderRafts}).
	 */
	static boolean sails(String path) {
		return path.equals(LONG_SHIP) || path.equals(HAULER_SHIP) || path.equals(SMALL_SHIP) || path.equals(TRAVEL_SHIP) || path.equals(RAFT);
	}

	/** A helm set on the boat at {@code path} in {@code box} ({@link #helm}; the raft's, with her sailcloth, {@link TraderRafts#rig}), or null. */
	private static @Nullable BlockPos helmFor(ServerLevel level, String path, BoundingBox box) {
		return path.equals(RAFT) ? TraderRafts.rig(level, box) : helm(level, box);
	}

	/** Whether there's still a boat at {@code path} in {@code box} to set a helm on ({@link #afloat}; the raft's, {@link TraderRafts#afloat}). */
	private static boolean afloat(ServerLevel level, String path, BoundingBox box) {
		return path.equals(RAFT) ? TraderRafts.afloat(level, box) : afloat(level, box);
	}

	/**
	 * Sets a ship's helm ({@link com.jaymoskingdoms.sailing.Sailing#HELM}) on the deck of the boat in {@code box}, so she is
	 * a ship of blocks like any a player builds: cast off from the helm, or draw her with Ship's Plans and build more of
	 * her from the kit. Nothing of hers is copied anywhere; she is the other mod's own boat where it floated her.
	 * <p>
	 * Andy (2026-12-23): the helm goes "toward the rear of the boat ... it's where the captain will be so they need to see
	 * where the boat is headed", never with its back to her heading; his pick, at her stern on the highest open deck with
	 * clear sky, facing her bow. Which end is her stern is read from her shape ({@link #lay}); the helm goes in the
	 * aftmost {@link #STERN_SHARE} of her, at the place {@link #helmSpot} likes best, and faces the other end. If no
	 * place there will do (a cabin over her whole stern), anywhere down her middle line, then any deck spot of hers,
	 * then a plank of her deck, still facing her bow. Where it went, or null if she has no deck at all.
	 */
	static @Nullable BlockPos helm(ServerLevel level, BoundingBox box) {
		return helm(level, box, SeaTop.at(level, box));
	}

	/** {@link #helm(ServerLevel, BoundingBox)} with the sea's level beside her known ({@code sea}: the first height above its top). */
	static @Nullable BlockPos helm(ServerLevel level, BoundingBox box, int sea) {
		Lay lay = lay(level, box, sea);
		boolean alongX = lay.alongX();
		int lo = alongX ? box.minX() : box.minZ(), hi = alongX ? box.maxX() : box.maxZ();
		Direction bow = lay.bow();
		BlockPos at = helmSpot(level, box, sea, lay);
		String where = "her stern";
		if (at == null) {
			// (a cabin over her whole stern, a stern too steep to stand on: down her middle line from her stern forward)
			at = middleLine(level, box, sea, lay);
			where = "her middle line";
		}
		boolean plank = false;
		if (at == null) {
			// (Andy, 2026-12-11: "this boat spawned with no helm") nowhere clear down her middle (a slab or stair deck, water
			// lying on her): any deck spot of hers, nearest her stern; and failing that, a plank of her deck
			at = anyDeck(level, box, alongX, lay.sternHi() ? hi : lo, sea);
			where = "a deck spot off her middle";
		}
		if (at == null) {
			at = deckPlank(level, box, alongX, lo, hi, lay.mid(), sea, lay.sternHi());
			where = "a plank of her deck";
			plank = true;
		}
		if (at == null) {
			return null;
		}
		level.setBlockAndUpdate(at, com.jaymoskingdoms.sailing.Sailing.HELM.defaultBlockState().setValue(com.jaymoskingdoms.sailing.HelmBlock.FACING, bow));
		JaymosKingdoms.LOGGER.info("A helm set on {} at {}, facing her bow ({}; {}){}", where, at.toShortString(), bow.getSerializedName(), lay.why(),
			plank ? ", in place of the plank" : "");
		return at;
	}

	/** The share of her length from her stern the helm is looked for in, and the share it likes best to stand at. */
	static final float STERN_SHARE = 0.45F, HELM_AT_LEAST = 0.06F, HELM_AT_MOST = 0.3F;
	/** The band about the sea's level her hull's breadth is measured in (below, above), and how high above it counts as raised. */
	static final int WATERLINE_BELOW = 3, WATERLINE_ABOVE = 1, RAISED_FROM = 3, RAISED_TO = 7;
	/** How far above the sea a helm's deck is looked for. */
	static final int HELM_REACH = 16;

	/**
	 * How a boat lies in her box: along x or z, her middle line across it, which end is her stern, and why that end
	 * ({@link #lay}'s reasons, for the log).
	 */
	record Lay(boolean alongX, int mid, boolean sternHi, int hullLo, int hullHi, String why) {
		/** The way she heads: from her stern to her bow. */
		Direction bow() {
			return alongX ? (sternHi ? Direction.WEST : Direction.EAST) : (sternHi ? Direction.NORTH : Direction.SOUTH);
		}

		/** The end of her hull her stern is (along her length). */
		int stern() {
			return sternHi ? hullHi : hullLo;
		}

		/** Her hull's length at the waterline. */
		int length() {
			return hullHi - hullLo + 1;
		}
	}

	/**
	 * Which end of the boat in {@code box} is her stern, read from her shape the way a sailor would at a glance. Each sign
	 * that differs enough between her ends gives a vote: her bow is the end that reaches out furthest past her hull at
	 * the waterline (a bowsprit, a figurehead, a prow; two votes), her stern is the end that's broader at the waterline
	 * (one vote), the end with more of her raised over her deck (a stern castle, a poop deck; one vote) and the end a
	 * rudder hangs from (a single plank's width trailing below the waterline; one vote). Nothing to tell them apart: the
	 * far end of her box (as she lies, x or z increasing) is her stern.
	 */
	static Lay lay(ServerLevel level, BoundingBox box, int sea) {
		boolean alongX = box.getXSpan() >= box.getZSpan();
		int lo = alongX ? box.minX() : box.minZ(), hi = alongX ? box.maxX() : box.maxZ();
		int b0 = alongX ? box.minZ() : box.minX(), b1 = alongX ? box.maxZ() : box.maxX();
		int length = hi - lo + 1, beam = b1 - b0 + 1;
		boolean[][] foot = new boolean[length][beam];
		int[] width = new int[length];
		boolean[] any = new boolean[length];
		long beamSum = 0L;
		int footCount = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int a = 0; a < length; a++) {
			for (int b = 0; b < beam; b++) {
				for (int y = box.minY(); y <= box.maxY(); y++) {
					set(at, alongX, lo + a, b0 + b, y);
					if (!hull(level, at)) {
						continue;
					}
					any[a] = true;
					if (y >= sea - WATERLINE_BELOW && y <= sea + WATERLINE_ABOVE && !foot[a][b]) {
						foot[a][b] = true;
						width[a]++;
						beamSum += b;
						footCount++;
					}
				}
			}
		}
		int hullLo = -1, hullHi = -1, extLo = -1, extHi = -1;
		for (int a = 0; a < length; a++) {
			if (width[a] > 0) {
				hullHi = a;
				if (hullLo < 0) {
					hullLo = a;
				}
			}
			if (any[a]) {
				extHi = a;
				if (extLo < 0) {
					extLo = a;
				}
			}
		}
		int mid = alongX ? (box.minZ() + box.maxZ()) / 2 : (box.minX() + box.maxX()) / 2;
		if (hullLo < 0) {
			// (nothing of her at the sea's level: a boat aloft, a raft lying in the water)
			return new Lay(alongX, mid, true, lo, hi, "no hull at the waterline");
		}
		mid = b0 + Math.round((float) beamSum / footCount);
		int quarter = Math.max(2, (hullHi - hullLo + 1) / 4);
		int vote = 0;
		StringBuilder why = new StringBuilder();
		// her bow reaches out past her hull (two votes)
		int reachLo = hullLo - extLo, reachHi = extHi - hullHi;
		if (Math.abs(reachLo - reachHi) >= 3) {
			vote += reachLo > reachHi ? 2 : -2;
			why.append("bow reaches out ").append(Math.max(reachLo, reachHi)).append(" past her hull; ");
		}
		// her stern is broader at the waterline
		int broadLo = 0, broadHi = 0;
		for (int i = 0; i < quarter; i++) {
			broadLo += width[hullLo + i];
			broadHi += width[hullHi - i];
		}
		if (differs(broadLo, broadHi)) {
			vote += broadHi > broadLo ? 1 : -1;
			why.append("broader aft; ");
		}
		// her stern is raised over her deck
		int raisedLo = raised(level, box, alongX, lo, b0, foot, hullLo, 1, quarter, sea), raisedHi = raised(level, box, alongX, lo, b0, foot, hullHi, -1, quarter, sea);
		if (differs(raisedLo, raisedHi)) {
			vote += raisedHi > raisedLo ? 1 : -1;
			why.append("raised aft; ");
		}
		// a rudder trails from her stern
		int tailLo = 0, tailHi = 0;
		while (hullLo + tailLo <= hullHi && width[hullLo + tailLo] <= 1) {
			tailLo++;
		}
		while (hullHi - tailHi >= hullLo && width[hullHi - tailHi] <= 1) {
			tailHi++;
		}
		if (Math.abs(tailLo - tailHi) >= 2) {
			vote += tailHi > tailLo ? 1 : -1;
			why.append("rudder aft; ");
		}
		if (vote == 0) {
			why.append("ends alike, the far one taken; ");
		}
		return new Lay(alongX, mid, vote >= 0, lo + hullLo, lo + hullHi, why.toString().trim());
	}

	/** Whether two of {@link #lay}'s measures of her ends differ enough to tell them apart (a fifth, and more than two). */
	private static boolean differs(int a, int b) {
		return Math.abs(a - b) > Math.max(2.0F, 0.2F * Math.max(a, b));
	}

	/** How many columns of her waterline in the {@code quarter} from {@code end} (stepping {@code step}) have her raised high over it. */
	private static int raised(ServerLevel level, BoundingBox box, boolean alongX, int lo, int b0, boolean[][] foot, int end, int step, int quarter,
		int sea) {
		int n = 0;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < quarter; i++) {
			int a = end + step * i;
			for (int b = 0; b < foot[a].length; b++) {
				if (!foot[a][b]) {
					continue;
				}
				for (int y = sea + RAISED_FROM; y <= Math.min(box.maxY(), sea + RAISED_TO); y++) {
					if (hull(level, set(at, alongX, lo + a, b0 + b, y))) {
						n++;
						break;
					}
				}
			}
		}
		return n;
	}

	/** {@code at} set to the cell {@code along} her length and {@code across} her beam, at height {@code y}. */
	private static BlockPos.MutableBlockPos set(BlockPos.MutableBlockPos at, boolean alongX, int along, int across, int y) {
		return alongX ? at.set(along, y, across) : at.set(across, y, along);
	}

	/** Whether the block at {@code at} is of a boat's hull or works (solid, not the sea, not her sailcloth). */
	private static boolean hull(ServerLevel level, BlockPos at) {
		BlockState state = level.getBlockState(at);
		return !state.isAir() && !state.getCollisionShape(level, at).isEmpty() && state.getFluidState().isEmpty()
			&& !state.is(net.minecraft.tags.BlockTags.WOOL) && !(state.getBlock() instanceof com.jaymoskingdoms.sailing.SailBlock);
	}

	/**
	 * The best place for her helm in the aftmost {@link #STERN_SHARE} of her, within two of her middle line: room to stand
	 * at it, a sturdy deck under it, and deck about it (three or more of the eight places round it stand on deck too; not
	 * a rail, a ridge or a roof's peak). Liked best: open sky over it (her sails don't count), the higher deck, between
	 * {@link #HELM_AT_LEAST} and {@link #HELM_AT_MOST} of her length from her stern, on her middle line, and a clear look
	 * forward. Null if nowhere there will do.
	 */
	private static @Nullable BlockPos helmSpot(ServerLevel level, BoundingBox box, int sea, Lay lay) {
		int length = lay.length(), reach = Math.max(2, (int) (length * STERN_SHARE));
		int fwd = lay.sternHi() ? -1 : 1;
		BlockPos best = null;
		float bestScore = Float.NEGATIVE_INFINITY;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int k = 0; k <= reach; k++) {
			int along = lay.stern() + fwd * k;
			for (int off = -2; off <= 2; off++) {
				int across = lay.mid() + off;
				for (int y = sea + 1; y <= Math.min(box.maxY(), sea + HELM_REACH); y++) {
					set(at, lay.alongX(), along, across, y);
					if (!box.isInside(at) || !standable(level, at)) {
						continue;
					}
					int deck = 0;
					for (int da = -1; da <= 1; da++) {
						for (int db = -1; db <= 1; db++) {
							if ((da != 0 || db != 0) && standable(level, set(new BlockPos.MutableBlockPos(), lay.alongX(), along + da, across + db, y))) {
								deck++;
							}
						}
					}
					if (deck < 3) {
						continue;
					}
					int view = 0;
					for (int d = 1; d <= 3; d++) {
						BlockPos ahead = set(new BlockPos.MutableBlockPos(), lay.alongX(), along + fwd * d, across, y);
						if (clear(level, ahead) && clear(level, ahead.above())) {
							view++;
						}
					}
					float share = (float) k / length;
					float score = (openSky(level, at.immutable(), box) ? 60.0F : 0.0F) + 2.0F * (y - sea) + 2.0F * deck + 4.0F * view - 3.0F * Math.abs(off)
						- 100.0F * Math.max(0.0F, share - HELM_AT_MOST) - 100.0F * Math.max(0.0F, HELM_AT_LEAST - share);
					if (score > bestScore) {
						bestScore = score;
						best = at.immutable();
					}
				}
			}
		}
		return best;
	}

	/** The first place down her middle line from her stern forward a helm can stand (a sturdy deck under it, room to stand), or null. */
	private static @Nullable BlockPos middleLine(ServerLevel level, BoundingBox box, int sea, Lay lay) {
		int fwd = lay.sternHi() ? -1 : 1;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int k = 1; k < lay.length() - 1; k++) {
			for (int off : new int[] {0, 1, -1}) {
				for (int y = Math.min(box.maxY(), sea + HELM_REACH); y > sea; y--) {
					set(at, lay.alongX(), lay.stern() + fwd * k, lay.mid() + off, y);
					if (box.isInside(at) && standable(level, at)) {
						return at.immutable();
					}
				}
			}
		}
		return null;
	}

	/** Whether a helm (or someone at it) can stand at {@code at}: room for them, a sturdy dry deck under it. */
	private static boolean standable(ServerLevel level, BlockPos at) {
		BlockPos under = at.below();
		return clear(level, at) && clear(level, at.above()) && level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)
			&& level.getFluidState(under).isEmpty();
	}

	/** Whether nothing but sailcloth (or a sail of ours) is over {@code at}, to the top of her box and a little above it. */
	private static boolean openSky(ServerLevel level, BlockPos at, BoundingBox box) {
		BlockPos.MutableBlockPos up = at.mutable();
		for (int y = at.getY() + 2; y <= box.maxY() + 4; y++) {
			up.setY(y);
			BlockState state = level.getBlockState(up);
			if (!state.getCollisionShape(level, up).isEmpty() && !state.is(net.minecraft.tags.BlockTags.WOOL)
				&& !(state.getBlock() instanceof com.jaymoskingdoms.sailing.SailBlock)) {
				return false;
			}
		}
		return true;
	}

	/** How high above the sea a deck is looked for by the wider searches ({@link #anyDeck}, {@link #deckPlank}). */
	static final int DECK_REACH = 16;

	/** Whether there's anything of a boat still there to stand on in {@code box} (one cast off and sailed away has none). */
	static boolean afloat(ServerLevel level, BoundingBox box) {
		return !deck(level, box, RandomSource.create(box.getCenter().asLong())).isEmpty();
	}

	/**
	 * Any place on her deck a helm can stand (dry, room to stand at it, something solid under it, whatever its shape: a
	 * slab, a stair), the one nearest her stern ({@code stern}, along her length); null if none.
	 */
	private static @Nullable BlockPos anyDeck(ServerLevel level, BoundingBox box, boolean alongX, int stern, int sea) {
		BlockPos best = null;
		int bestEnd = Integer.MAX_VALUE;
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = Math.min(box.maxY(), sea + DECK_REACH); y > sea; y--) {
					BlockPos at = new BlockPos(x, y, z);
					if (!clear(level, at)) {
						break;
					}
					BlockPos under = at.below();
					if (!level.getBlockState(under).getCollisionShape(level, under).isEmpty()) {
						if (clear(level, at.above()) && level.getFluidState(under).isEmpty()) {
							int end = Math.abs((alongX ? x : z) - stern);
							if (end < bestEnd) {
								best = at;
								bestEnd = end;
							}
						}
						break;
					}
				}
			}
		}
		return best;
	}

	/**
	 * The last resort: a plank of her deck down her middle (from her stern forward) turned into her helm, where the deck
	 * has room above it to stand: a solid block, not a chest, a door, a hatch or her rigging. Null if even that can't be found.
	 */
	private static @Nullable BlockPos deckPlank(ServerLevel level, BoundingBox box, boolean alongX, int lo, int hi, int mid, int sea, boolean sternHi) {
		int length = hi - lo;
		for (int step = 1; step < length; step++) {
			int along = sternHi ? hi - step : lo + step;
			for (int off : new int[] {0, 1, -1, 2, -2}) {
				for (int y = Math.min(box.maxY(), sea + DECK_REACH); y > sea; y--) {
					BlockPos at = alongX ? new BlockPos(along, y, mid + off) : new BlockPos(mid + off, y, along);
					if (clear(level, at)) {
						continue;
					}
					BlockState there = level.getBlockState(at);
					if (level.getFluidState(at).isEmpty() && level.getBlockEntity(at) == null && !there.canBeReplaced()
						&& !there.is(net.minecraft.tags.BlockTags.DOORS) && !there.is(net.minecraft.tags.BlockTags.TRAPDOORS)
						&& !there.is(net.minecraft.tags.BlockTags.FENCE_GATES) && !there.is(net.minecraft.tags.BlockTags.FENCES)
						&& !there.is(net.minecraft.tags.BlockTags.WOOL) && clear(level, at.above()) && clear(level, at.above(2))) {
						return at;
					}
					break;
				}
			}
		}
		return null;
	}

	/**
	 * Andy (2026-11-22), on a small ship met at sea with two jobless villagers aboard: "they should be fishers belonging
	 * to some land and out here to get it and go back. thats it." The small ship is a realm's fishing smack: the nearest
	 * standing realm with a harbour ({@link Fishers#harbourRealm}) owns her, a helm goes on her deck and she is cast off
	 * with its fishermen aboard, found fishing where she floats, and sails home with the catch ({@link Fishers#think}).
	 * {@link #AWAY} if she is; {@link #MOORED} if she has no deck for a helm or won't cast off (left empty, her helm
	 * there for a player to try); null, nothing done, if no realm's harbour is in reach yet or she isn't where things
	 * move (looked at again later).
	 */
	static @Nullable String smack(ServerLevel level, long ref, BoundingBox box) {
		BlockPos center = box.getCenter();
		if (!level.isPositionEntityTicking(center)) {
			return null;
		}
		Faction realm = Fishers.harbourRealm(level.getServer(), center);
		if (realm == null) {
			return null;
		}
		BlockPos helm = helmOf(level, ref, SMALL_SHIP, box);
		return helm != null && Fishers.atSea(level, realm, helm, center) != null ? AWAY : MOORED;
	}

	/** A hauling ship's or travel ship's site once she's sailed off as a realm's ship ({@link #sailAway}). */
	static final String SAILED = "sailed";

	/**
	 * (2026-12-11) Whether the boat at {@code path} puts to sea as a realm's own once a harbour is in reach: the small ship
	 * as its fishing smack ({@link #smack}), the hauling ship as a trader and the travel ship carrying passengers on their
	 * rounds ({@link ShipRounds}). Andy: "all fishing ships and otherwise need a way to move the boat, and they should
	 * switch locations often".
	 */
	static boolean sailsAway(String path) {
		return path.equals(SMALL_SHIP) || path.equals(HAULER_SHIP) || path.equals(TRAVEL_SHIP);
	}

	/**
	 * The boat at {@code path} put to sea as the nearest harbour realm's ({@link #sailsAway}): {@link #AWAY} or
	 * {@link #SAILED} if she went; {@link #MOORED} if she couldn't (no deck for a helm, or she wouldn't cast off); null,
	 * nothing done, if no realm's harbour is in reach or she isn't where things move.
	 */
	static @Nullable String sailAway(ServerLevel level, long ref, String path, BoundingBox box) {
		if (path.equals(SMALL_SHIP)) {
			return smack(level, ref, box);
		}
		BlockPos center = box.getCenter();
		if (!level.isPositionEntityTicking(center)) {
			return null;
		}
		Faction realm = Fishers.harbourRealm(level.getServer(), center);
		if (realm == null) {
			return null;
		}
		BlockPos helm = helmOf(level, ref, path, box);
		return helm != null && ShipRounds.castOff(level, realm, helm, path.equals(HAULER_SHIP) ? ShipRounds.TRADE : ShipRounds.PASSAGE) != null
			? SAILED : MOORED;
	}

	private static boolean clear(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty();
	}

	/** The peaceful people of the boat at {@code path}, at {@code spots} (the first is the skipper's). */
	static void people(ServerLevel level, String path, List<BlockPos> spots) {
		RandomSource random = level.getRandom();
		BlockPos first = spots.get(0);
		switch (path) {
			case RAFT -> McaCompat.adrift(level, first);
			case HAULER_SHIP -> {
				trader(level, first, GOODS.get(random.nextInt(GOODS.size())));
				crew(level, spots, 1, 3, HAULER);
			}
			default -> {
				crew(level, spots, 0, 1, SKIPPER);
				crew(level, spots, 1, 5, PASSENGER);
			}
		}
	}

	private static void crew(ServerLevel level, List<BlockPos> spots, int from, int to, int role) {
		for (int i = from; i < to; i++) {
			BlockPos at = spots.get(i % spots.size());
			PathfinderMob mob = McaCompat.stranger(level, at, level.getRandom().nextFloat() * 360.0F, role, at, ROAM);
			if (mob != null) {
				mob.setPersistenceRequired();
			}
		}
	}

	/** A villager with a trade who lives aboard. */
	private static void trader(ServerLevel level, BlockPos at, ResourceKey<VillagerProfession> job) {
		Holder<VillagerProfession> holder = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(job);
		Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(at), holder.value(), false);
		if (v != null) {
			v.setPersistenceRequired();
			v.setHomeTo(at, ROAM);
		}
	}

	/** The greeting of one of the sea's peaceful folk (lang {@code talk.jaymoskingdoms.sea_sites.<this>.<n>}). */
	static String greeting(int role) {
		return switch (role) {
			case SKIPPER -> "skipper";
			case HAULER -> "hauler";
			case FISHER -> "fisher";
			default -> "passenger";
		};
	}
}
