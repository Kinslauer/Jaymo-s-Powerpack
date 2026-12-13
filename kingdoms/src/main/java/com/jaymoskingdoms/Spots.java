package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

/**
 * Spots: places in a building kept for someone (Dege, 2026-12-13: "can i designate spots for this in each asset? ... the
 * buildings serve more cosmetic than function right now"). A spot is where one person stands or sits, what for
 * ({@link #ROLES}), and which way they face. One person to a spot ({@link #take}), so a town's people spread through its
 * rooms instead of all making for the same block.
 * <p>
 * Where spots come from, in this order:
 * <ul>
 * <li><b>Marked in a template file</b> (.nbt, a mason's pattern book, a library building): a structure block in DATA mode
 * whose metadata is {@code spot:<role>} or {@code spot:<role>:<facing>} (e.g. {@code spot:cook:north}), at the block the
 * person's feet go in. Read with the template ({@link Blueprint#fromTemplate}, {@link CtovHalls}) and never placed.</li>
 * <li><b>Drawn in code</b>: {@code Sketch.spot} beside the blocks ({@link Buildings}, {@link JobHalls}); every table's two
 * stools are seats.</li>
 * <li><b>Found</b> in a building with none marked (a generated village's houses, a building from another mod): a stool by a
 * table is a seat, a fire indoors gives places to sit by it ({@link #found}).</li>
 * </ul>
 * A finished building's marked spots are read again from its blueprint (the same variant always draws the same building),
 * so nothing new is saved with the world.
 */
final class Spots {
	/**
	 * The roles: work (a cook at the stove, a barkeep behind the bar, a butcher at the block, a baker, a smith, a scribe at the
	 * desk, a priest at the altar, a bard on the tavern's floor), the court (courtiers along the hall, the jester's floor), and
	 * leisure (a seat, a place by the hearth).
	 */
	static final Set<String> ROLES = Set.of("cook", "barkeep", "butcher", "baker", "smith", "scribe", "priest", "bard", "courtier", "jester",
		"seat", "hearth");
	/** The roles anyone at leisure may take. */
	static final Set<String> LEISURE = Set.of("seat", "hearth");
	/** A building bigger than this (blocks) isn't looked through for spots; this many are looked through a tick at most. */
	static final long MAX_SCAN = 40L * 40L * 24L;
	static final int SCANS_PER_TICK = 1, DRAWS_PER_TICK = 2;
	/** How long what was found in a building holds (ticks); how long a spot taken stays someone's without being seen to. */
	static final long FOUND_FOR = 6000L, HELD_FOR = 400L;
	/** Places by one fire indoors. */
	static final int BY_FIRE = 3;

	/** A spot where it stands in the world. */
	record Placed(BlockPos pos, String role, @Nullable Direction facing) {
	}

	private record Found(List<Placed> spots, long until) {
	}

	private record Held(UUID who, long until) {
	}

	/** A finished building's marked spots, by faction, corner and variant. */
	private static final Map<String, List<Placed>> MARKED = new HashMap<>();
	/** What was found in a building, by its box. */
	private static final Map<BoundingBox, Found> FOUND = new HashMap<>();
	private static final Map<BlockPos, Held> HELD = new HashMap<>();
	/** The tick the budgets below were last reset, and what's left of them. */
	private static long budgetTick = -1L;
	private static int scansLeft, drawsLeft;

	private Spots() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MARKED.clear();
			FOUND.clear();
			HELD.clear();
		});
	}

	/** The spot a template's structure block marks ({@code nbt} is the block's own), or null if it marks none. */
	static Blueprint.@Nullable Spot mark(BlockPos at, CompoundTag nbt) {
		if (!nbt.getStringOr("mode", "").equalsIgnoreCase("DATA")) {
			return null;
		}
		String mark = nbt.getStringOr("metadata", "").trim().toLowerCase(Locale.ROOT);
		if (!mark.startsWith("spot:")) {
			return null;
		}
		String[] parts = mark.substring(5).split(":");
		if (!ROLES.contains(parts[0])) {
			JaymosKingdoms.LOGGER.warn("Spot mark '{}' at {} names no role ({})", mark, at, ROLES);
			return null;
		}
		Direction facing = parts.length > 1 ? Direction.byName(parts[1]) : null;
		return new Blueprint.Spot(at, parts[0], facing == null || facing.getAxis() == Direction.Axis.Y ? null : facing);
	}

	// ---- where they are ---------------------------------------------------------------------------------------------------

	/** Every spot within {@code reach} of {@code at}: in its realm's finished buildings, and in the village round it. */
	static List<Placed> near(ServerLevel level, BlockPos at, double reach) {
		List<Placed> out = new ArrayList<>();
		long now = level.getGameTime();
		Faction f = TownWork.realm(level, at);
		if (f != null) {
			for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
				BoundingBox box = BoundingBox.fromCorners(b.min(), b.max());
				if (b.ruined() != 0 || !close(box, at, reach)) {
					continue;
				}
				List<Placed> marked = marked(level, f, b);
				add(out, marked != null && !marked.isEmpty() ? marked : found(level, box, now), at, reach);
			}
		}
		Seats.Found village = Seats.structureAt(level, at, Seats::village);
		if (village.status() == Seats.Status.FOUND && village.start() != null) {
			for (Seats.Building b : Seats.buildings(village.start())) {
				if (close(b.box(), at, reach)) {
					add(out, found(level, b.box(), now), at, reach);
				}
			}
		}
		return out;
	}

	/** The spots of the building {@code b} of {@code f} marked when it was drawn; null if they can't be read just now. */
	static @Nullable List<Placed> marked(ServerLevel level, Faction f, Works.Built b) {
		String key = f.id() + "|" + b.entry() + "|" + b.min().asLong() + "|" + b.variant();
		List<Placed> had = MARKED.get(key);
		if (had != null) {
			return had;
		}
		if (!budget(level, false)) {
			return null;
		}
		Blueprint.Entry entry = Planner.entry(f, b.entry());
		List<Placed> out = new ArrayList<>();
		if (entry != null) {
			Blueprint bp = entry.maker().make(level, f, b.variant());
			Rotation turn = b.rotation().orElse(Rotation.NONE);
			for (Blueprint.Spot s : bp.spots()) {
				out.add(new Placed(b.min().offset(Planner.turn(bp, s.offset(), turn)), s.role(), s.facing() == null ? null : turn.rotate(s.facing())));
			}
		}
		List<Placed> done = List.copyOf(out);
		MARKED.put(key, done);
		return done;
	}

	/** What's found in {@code box} that someone could use: stools by tables, places by a fire indoors (kept a while). */
	static List<Placed> found(ServerLevel level, BoundingBox box, long now) {
		Found had = FOUND.get(box);
		if (had != null && now < had.until()) {
			return had.spots();
		}
		long volume = (long)box.getXSpan() * box.getYSpan() * box.getZSpan();
		if (volume > MAX_SCAN || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !budget(level, true)) {
			return had != null ? had.spots() : List.of();
		}
		List<Placed> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			Direction table = Cushions.stool(level, p);
			if (table != null) {
				out.add(new Placed(p.immutable(), "seat", table));
				continue;
			}
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(state) && !level.canSeeSky(p.above())) {
				int by = 0;
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos side = p.relative(d);
					if (by < BY_FIRE && CourtLife.standable(level, side)) {
						out.add(new Placed(side.immutable(), "hearth", d.getOpposite()));
						by++;
					}
				}
			}
		}
		List<Placed> done = List.copyOf(out);
		FOUND.put(box, new Found(done, now + FOUND_FOR));
		if (FOUND.size() > 4096) {
			FOUND.entrySet().removeIf(e -> now >= e.getValue().until());
		}
		return done;
	}

	private static boolean budget(ServerLevel level, boolean scan) {
		long tick = level.getGameTime();
		if (tick != budgetTick) {
			budgetTick = tick;
			scansLeft = SCANS_PER_TICK;
			drawsLeft = DRAWS_PER_TICK;
		}
		if (scan) {
			return scansLeft-- > 0;
		}
		return drawsLeft-- > 0;
	}

	private static boolean close(BoundingBox box, BlockPos at, double reach) {
		int r = (int)Math.ceil(reach);
		return at.getX() >= box.minX() - r && at.getX() <= box.maxX() + r && at.getZ() >= box.minZ() - r && at.getZ() <= box.maxZ() + r
			&& at.getY() >= box.minY() - r && at.getY() <= box.maxY() + r;
	}

	private static void add(List<Placed> out, List<Placed> spots, BlockPos at, double reach) {
		for (Placed s : spots) {
			if (s.pos().closerThan(at, reach)) {
				out.add(s);
			}
		}
	}

	// ---- work --------------------------------------------------------------------------------------------------------------

	/** The work role {@code v}'s trade takes ({@link #ROLES}), or null if it has none. */
	static @Nullable String workRole(Villager v) {
		VillagerProfession trade = v.getVillagerData().profession().value();
		if (trade == Professions.COOK) {
			return "cook";
		}
		if (Professions.BAKER != null && trade == Professions.BAKER) {
			return "baker";
		}
		String job = String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(trade));
		String path = job.substring(job.indexOf(':') + 1);
		return switch (path) {
			case "butcher" -> "butcher";
			case "cleric" -> "priest";
			case "armorer", "toolsmith", "weaponsmith" -> "smith";
			case "librarian", "cartographer" -> "scribe";
			// (another mod's priests and bards: by name)
			default -> path.contains("priest") ? "priest" : path.contains("bard") ? "bard" : null;
		};
	}

	/**
	 * A free spot marked for {@code v}'s trade within {@code reach} of {@code site} (their job site, their kitchen), now held
	 * for them; null if their trade has no role or none is free there.
	 */
	static @Nullable BlockPos workSpot(ServerLevel level, Villager v, BlockPos site, double reach) {
		String role = workRole(v);
		if (role == null) {
			return null;
		}
		Placed p = take(level, v.getUUID(), site, near(level, site, reach), role::equals);
		return p == null ? null : p.pos();
	}

	// ---- one to a spot ----------------------------------------------------------------------------------------------------

	/**
	 * The nearest free spot to {@code at} for {@code who}, among {@code spots}, of a role {@code roles} takes, now held for them;
	 * null if none is free.
	 */
	static @Nullable Placed take(ServerLevel level, UUID who, BlockPos at, List<Placed> spots, Predicate<String> roles) {
		long now = level.getGameTime();
		Placed best = null;
		double bestD = Double.MAX_VALUE;
		for (Placed s : spots) {
			double d = s.pos().distSqr(at);
			if (d < bestD && roles.test(s.role()) && free(s.pos(), who, now)) {
				best = s;
				bestD = d;
			}
		}
		if (best != null) {
			hold(best.pos(), who, now);
		}
		return best;
	}

	/** Nobody but {@code who} holds the spot at {@code pos}. */
	static boolean free(BlockPos pos, UUID who, long now) {
		Held h = HELD.get(pos);
		return h == null || h.who().equals(who) || now >= h.until();
	}

	/** {@code who} keeps the spot at {@code pos} a while longer (call it while they're at it or on their way). */
	static void hold(BlockPos pos, UUID who, long now) {
		HELD.put(pos.immutable(), new Held(who, now + HELD_FOR));
		if (HELD.size() > 4096) {
			HELD.values().removeIf(h -> now >= h.until());
		}
	}

	/** {@code who} lets go of the spot at {@code pos}. */
	static void let(BlockPos pos, UUID who) {
		Held h = HELD.get(pos);
		if (h != null && h.who().equals(who)) {
			HELD.remove(pos);
		}
	}
}
