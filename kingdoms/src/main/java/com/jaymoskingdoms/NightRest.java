package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The night at a realm's seat (Andy's picks n2 and n6, 2026-12-22, after his clip of a king at court late at night: "they
 * should all go to bed and the guards rotate watch").
 * <ul>
 * <li>The ruler sleeps in the royal bedchamber's grandest bed ({@link Rooms}), in their nightwear ({@link RoyalDress}). A seat
 * with no bed in it at all gets one in the realm's colour, in its quietest room (two side by side if the ruler has a
 * spouse).</li>
 * <li>One guard of the watch stands at the bedchamber's door ({@link Plan#door}, {@link HallWatch}).</li>
 * <li>A guard off watch sleeps in a barracks bed in the seat, or at home if it has none.</li>
 * </ul>
 * Each is walked to their bed and laid in it ({@link #toBed}), and kept asleep until their time to get up
 * ({@link #keptAsleep}): dawn, or midnight for a guard of the second watch.
 */
public final class NightRest {
	/** How near the bed one lies down; how long a walk to it may take before they give up on it for the night (ticks). */
	static final double REACH = 2.5;
	static final long GIVE_UP = 1200L;
	/** How often a seat's rooms are read again for its night (ticks). */
	static final long PLAN_EVERY = 24000L;
	/** How fast they go to bed. */
	static final double SPEED = 0.55;

	/** A seat's night: the ruler's bed (its head), the post at the bedchamber's door, and the barracks' beds; any may be missing. */
	record Plan(@Nullable BlockPos royalBed, @Nullable BlockPos door, List<BlockPos> barracks, long at) {
		static final Plan NONE = new Plan(null, null, List.of(), Long.MIN_VALUE);
	}

	private static final Map<Integer, Plan> PLANS = new HashMap<>();
	/** Who's been laid in bed here, and until when (game time). */
	private static final Map<UUID, Long> ABED = new HashMap<>();
	/** When each started for their bed this night (game time), to give up on one they can't reach. */
	private static final Map<UUID, Long> GOING = new HashMap<>();
	/** Who gave up on their bed this night, until when. */
	private static final Map<UUID, Long> NO_BED = new HashMap<>();

	private NightRest() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLANS.clear();
			ABED.clear();
			GOING.clear();
			NO_BED.clear();
		});
	}

	// ---- the seat's night --------------------------------------------------------------------------------------------------

	/** {@code f}'s night at its seat, read from its rooms (once a day, or when its keep moves). */
	static Plan plan(ServerLevel level, Faction f) {
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep == null) {
			return Plan.NONE;
		}
		long now = level.getGameTime();
		Plan old = PLANS.get(f.id());
		if (old != null && now - old.at() < PLAN_EVERY) {
			return old;
		}
		BoundingBox box = Reseats.building(level.getServer(), f.id(), keep);
		if (box == null || !Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ())) {
			// (not loaded: asked again in a while)
			Plan none = new Plan(null, null, List.of(), now - PLAN_EVERY + 600L);
			PLANS.put(f.id(), none);
			return none;
		}
		List<Rooms.Room> rooms = Rooms.read(level, box, keep.gate());
		Rooms.Room royal = Rooms.find(rooms, Rooms.Kind.ROYAL_BEDCHAMBER);
		BlockPos bed = royal != null ? royal.bed() : null;
		if (bed == null && rooms.stream().noneMatch(r -> r.bed() != null)) {
			// (no bed in the seat at all: one in the realm's colour, in its quietest room)
			Rooms.Room quiet = quietest(rooms, keep);
			if (quiet != null) {
				bed = lay(level, f, quiet);
				if (bed != null) {
					royal = quiet;
				}
			}
		}
		BlockPos door = royal == null ? null : door(level, royal);
		List<BlockPos> barracks = new ArrayList<>();
		for (Rooms.Room r : rooms) {
			if (r.kind() == Rooms.Kind.BARRACKS) {
				barracks.addAll(beds(level, r));
			}
		}
		barracks.sort(Comparator.comparingLong(BlockPos::asLong));
		Plan plan = new Plan(bed, door, List.copyOf(barracks), now);
		PLANS.put(f.id(), plan);
		return plan;
	}

	/** {@code f}'s rooms are to be read again (its keep moved). */
	static void forget(int faction) {
		PLANS.remove(faction);
	}

	/** Every seat's rooms are to be read again (a room was marked). */
	static void forgetAll() {
		PLANS.clear();
	}

	/** The room furthest from the court and the door that isn't for anything else (a plain room, a bedroom). */
	private static Rooms.@Nullable Room quietest(List<Rooms.Room> rooms, Castle.Keep keep) {
		Rooms.Room best = null;
		double far = -1.0;
		for (Rooms.Room r : rooms) {
			if (r.kind() != Rooms.Kind.ROOM && r.kind() != Rooms.Kind.BEDROOM || r.narrow() || r.cells().size() < Rooms.LEAST * 2) {
				continue;
			}
			double d = r.cells().stream().mapToDouble(c -> Math.min(c.distSqr(keep.throne()), c.distSqr(keep.gate()))).min().orElse(0.0);
			if (d > far) {
				far = d;
				best = r;
			}
		}
		return best;
	}

	/** Lays a bed (two, for a married ruler) in the realm's colour against a wall of {@code room}; the head of the first, or null. */
	private static @Nullable BlockPos lay(ServerLevel level, Faction f, Rooms.Room room) {
		DyeColor colour = f.styleColor(level.getServer());
		BlockState bed = Castle.byName(colour.getName() + "_bed", Blocks.AIR);
		if (!(bed.getBlock() instanceof BedBlock)) {
			return null;
		}
		boolean two = f.leader().map(id -> McaCompat.spouseOf(level, id) != null).orElse(false);
		Set<BlockPos> in = new HashSet<>(room.cells());
		BlockPos first = null;
		for (BlockPos head : room.cells()) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				// (the head against the wall, the foot in the room)
				BlockPos foot = head.relative(d.getOpposite());
				if (!Seats.wall(level, head.relative(d)) || !fits(level, in, head, foot)) {
					continue;
				}
				BlockPos head2 = head.relative(d.getClockWise()), foot2 = foot.relative(d.getClockWise());
				if (two && !(Seats.wall(level, head2.relative(d)) && fits(level, in, head2, foot2))) {
					continue;
				}
				put(level, bed, head, foot, d);
				if (two) {
					put(level, bed, head2, foot2, d);
				}
				first = head;
				break;
			}
			if (first != null) {
				break;
			}
		}
		if (first != null) {
			JaymosKingdoms.LOGGER.info("{} had no bed in its seat: a {} bed for its ruler at {}", f.name(), colour.getName(), first);
		}
		return first;
	}

	private static boolean fits(ServerLevel level, Set<BlockPos> in, BlockPos head, BlockPos foot) {
		return in.contains(head) && in.contains(foot) && level.getBlockState(head).isAir() && level.getBlockState(foot).isAir()
			&& level.getBlockState(head.above()).isAir() && level.getBlockState(foot.above()).isAir();
	}

	private static void put(ServerLevel level, BlockState bed, BlockPos head, BlockPos foot, Direction facing) {
		BlockState b = bed.setValue(BedBlock.FACING, facing);
		level.setBlock(foot, b.setValue(BedBlock.PART, BedPart.FOOT), Block.UPDATE_ALL);
		level.setBlock(head, b.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_ALL);
	}

	/** Where the bedchamber's door guard stands: the floor outside its door (or just inside, if outside isn't floor); null with no door. */
	private static @Nullable BlockPos door(ServerLevel level, Rooms.Room room) {
		Set<BlockPos> in = new HashSet<>(room.cells());
		for (BlockPos c : room.cells()) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos door = c.relative(d);
				if (!level.getBlockState(door).is(BlockTags.DOORS)) {
					continue;
				}
				BlockPos out = door.relative(d);
				return !in.contains(out) && Rooms.cell(level, out) ? out.immutable() : c.immutable();
			}
		}
		return null;
	}

	/** The heads of the beds in {@code room}. */
	private static List<BlockPos> beds(ServerLevel level, Rooms.Room room) {
		Set<BlockPos> out = new HashSet<>();
		for (BlockPos c : room.cells()) {
			for (BlockPos p : new BlockPos[] {c, c.relative(Direction.NORTH), c.relative(Direction.SOUTH), c.relative(Direction.EAST), c.relative(Direction.WEST)}) {
				BlockState s = level.getBlockState(p);
				if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) {
					out.add(p.immutable());
				}
			}
		}
		return new ArrayList<>(out);
	}

	// ---- to bed ------------------------------------------------------------------------------------------------------------

	/**
	 * One step of {@code mob} going to bed at {@code bed} (the head) until {@code until} (game time): walked there, and laid in
	 * it. True while it has them (on the way, or abed); false if there's no lying there tonight (the bed gone, or taken, or
	 * not reached in time), and they're left to their own day.
	 */
	static boolean toBed(ServerLevel level, PathfinderMob mob, BlockPos bed, long until) {
		long now = level.getGameTime();
		UUID id = mob.getUUID();
		if (NO_BED.getOrDefault(id, Long.MIN_VALUE) > now) {
			return false;
		}
		if (mob.isSleeping()) {
			ABED.put(id, until);
			return true;
		}
		BlockState state = level.getBlockState(bed);
		if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.OCCUPIED)) {
			giveUp(id, until);
			return false;
		}
		long since = GOING.computeIfAbsent(id, k -> now);
		if (now - since > GIVE_UP) {
			giveUp(id, until);
			return false;
		}
		if (mob.distanceToSqr(Vec3.atBottomCenterOf(bed)) <= REACH * REACH) {
			mob.getNavigation().stop();
			GroundSeats.standUp(mob);
			mob.startSleeping(bed);
			ABED.put(id, until);
			GOING.remove(id);
			return true;
		}
		if (mob.tickCount % 20 == 0 || mob.getNavigation().isDone()) {
			mob.getNavigation().moveTo(bed.getX() + 0.5, bed.getY(), bed.getZ() + 0.5, SPEED);
		}
		return true;
	}

	private static void giveUp(UUID id, long until) {
		NO_BED.put(id, until);
		GOING.remove(id);
		ABED.remove(id);
	}

	/** {@code who} was laid in bed here and it isn't their time to get up (the brain's wake-up skips them). */
	public static boolean keptAsleep(LivingEntity who) {
		Long until = ABED.get(who.getUUID());
		if (until == null) {
			return false;
		}
		if (!who.isSleeping() || who.level().getGameTime() >= until) {
			ABED.remove(who.getUUID());
			return false;
		}
		return true;
	}

	/** {@code who} is on their way to bed here. */
	static boolean going(LivingEntity who) {
		Long since = GOING.get(who.getUUID());
		return since != null && !who.isSleeping() && who.level().getGameTime() - since <= GIVE_UP;
	}

	/** {@code who} is got up (their watch, or a call): no longer kept abed, nor on their way. */
	static void up(LivingEntity who) {
		ABED.remove(who.getUUID());
		GOING.remove(who.getUUID());
	}

	/** The game time of the next {@code timeOfDay} after now. */
	static long next(ServerLevel level, long timeOfDay) {
		long wait = Math.floorMod(timeOfDay - Royals.timeOfDay(level), Production.DAY_TICKS);
		return level.getGameTime() + (wait == 0 ? Production.DAY_TICKS : wait);
	}
}
