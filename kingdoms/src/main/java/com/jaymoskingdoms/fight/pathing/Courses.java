package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Bakers;
import com.jaymoskingdoms.Chats;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.Construction;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.EveningRoutines;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.Hunters;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Meals;
import com.jaymoskingdoms.MillHands;
import com.jaymoskingdoms.MillHorses;
import com.jaymoskingdoms.Neighbours;
import com.jaymoskingdoms.Outings;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.SeatLife;
import com.jaymoskingdoms.SharedPot;
import com.jaymoskingdoms.SitDownTalks;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.SquareSeats;
import com.jaymoskingdoms.Storefronts;
import com.jaymoskingdoms.TownFiresides;
import com.jaymoskingdoms.WaterChores;
import com.jaymoskingdoms.WorkScenes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Getting there. Andy (2026-12-09): "a lot of them still get stuck or cancel their task before they get there". His picks
 * (g1 to g6, all on the suggestion), for the whole of a townsperson's day (pastimes and day-plan steps, meals, outings, water
 * carrying, neighbours' calls, hunters, children's games):
 * <ul>
 * <li><b>Aim</b> (g1, {@link #aim}): an errand aims at the nearest spot by its thing that a path really reaches (the bank, not
 * the water inside a stone rim). {@link #there}: a walk that still gives out short counts as there within {@link #REACH} blocks
 * of the thing, in sight of it; they reach or lean over to it.</li>
 * <li><b>No way</b> (g2, {@link #noWay}, {@link #gaveUp}): stood still with no path that reaches, they scratch their head and say
 * why, and the errand tries the next place for the same thing before giving it up.</li>
 * <li><b>Held course</b> (g3, {@link #holding}): while they're on an errand the game's own idle wandering, play and strolls
 * ({@code BrainMixin}) can't set them a walk of their own, nor clear theirs when a path gives out
 * ({@code MoveToTargetSinkMixin}). A fight, a fright, a fire or a talk breaks in as ever.</li>
 * <li><b>Kept course</b> (g4, {@link #keep}): every think an errand checks they're really headed its way, and turns them back if
 * a stray path took them off.</li>
 * <li><b>Time to get there</b> (g5, {@link #travel}): 20 seconds and 3 more every 10 blocks, never under 45.</li>
 * </ul>
 * And {@link #line} for where they're off to, said when a talk or a hail stops them (b3).
 */
public final class Courses {
	/** (g1) A walk that gives out this near its thing (blocks), in sight of it, is there. */
	static final double REACH = 4.0;
	/** (g1) Spots by a thing tried for a path that reaches it, at most; things further than this aren't tried (blocks: the path's range). */
	static final int AIM_TRIES = 6;
	static final double AIM_RANGE = 40.0;
	/** (g5) Ticks to get somewhere: at least, to start with, and more for every 10 blocks. */
	static final int TRAVEL_LEAST = 900, TRAVEL_BASE = 400, TRAVEL_PER_TEN = 60;
	/** No headway (less than {@link #HEADWAY} blocks across) for this long (ticks) is stalled; a path's reach is checked again this often. */
	static final int STALL_TICKS = 50, RECHECK_TICKS = 100;
	static final double HEADWAY = 0.6;
	/** (g4) A path whose end is this far (blocks) from the errand's spot, and leads away from it, is a stray. */
	static final double STRAY = 3.0;
	/** Lines each "no way" has (lang {@code errand.jaymoskingdoms.no_way.<kind>.N}). */
	static final int LINES = 4;
	static final double SPEECH_RANGE = 12.0;

	/** One walker's headway, and whether its errand's spot was last found reachable. */
	private static final class Progress {
		Vec3 mark;
		long markAt, seen;
		@Nullable BlockPos checked;
		long checkedAt;
		boolean reachable = true;

		Progress(Vec3 mark, long now) {
			this.mark = mark;
			this.markAt = now;
		}
	}

	private static final Map<UUID, Progress> PROGRESS = new HashMap<>();
	/** (g3) The villager whose brain is ticking just now ({@code BrainMixin}), or null. */
	private static @Nullable Villager ticking;

	private Courses() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 200 == 0) {
				long now = Factions.level(server).getGameTime();
				PROGRESS.values().removeIf(p -> now - p.seen > 400L);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PROGRESS.clear();
			ticking = null;
		});
	}

	// ---- g1: aim ----------------------------------------------------------------------------------------------------

	/**
	 * Where to stand to be about {@code thing}: the nearest open spot within {@code radius} of it that a path from {@code v}
	 * reaches; failing that, the spot whose path ends nearest the thing; failing that, the old guess ({@link Construction#standable}).
	 * A thing out of the path's range isn't tried (the old guess, which a walk closes on as it goes).
	 */
	public static BlockPos aim(ServerLevel level, PathfinderMob v, BlockPos thing, int radius) {
		BlockPos guess = Construction.standable(level, thing.above(), radius);
		if (v.position().distanceToSqr(Vec3.atCenterOf(thing)) > AIM_RANGE * AIM_RANGE) {
			return guess;
		}
		List<BlockPos> spots = new ArrayList<>();
		for (int r = 0; r <= radius + 1 && spots.size() < 24; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					for (int dy : new int[] {1, 0, 2, -1}) {
						BlockPos at = thing.offset(dx, dy, dz);
						if (open(level, at)) {
							spots.add(at);
							break;
						}
					}
				}
			}
		}
		spots.sort((a, b) -> Double.compare(a.distSqr(thing), b.distSqr(thing)));
		BlockPos best = null;
		double bestEnd = Double.MAX_VALUE;
		int tries = 0;
		for (BlockPos at : spots) {
			if (tries++ >= AIM_TRIES) {
				break;
			}
			Path path = v.getNavigation().createPath(at, 0);
			if (path == null) {
				continue;
			}
			if (path.canReach()) {
				return at;
			}
			BlockPos end = path.getEndNode() == null ? null : path.getEndNode().asBlockPos();
			double d = end == null ? Double.MAX_VALUE : end.distSqr(thing);
			if (d < bestEnd) {
				bestEnd = d;
				best = end;
			}
		}
		// (no spot round it reached: where the nearest path gives out, if that's within reach of it; else the old guess)
		return best != null && bestEnd <= REACH * REACH ? best : guess;
	}

	/** Room to stand at {@code at}: two blocks of air on something solid, no water. */
	private static boolean open(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty() && level.getFluidState(at).isEmpty();
	}

	/**
	 * (g1) {@code v} is there: within {@code arrive} of {@code to}; or its walk has given out (done, or stalled) within
	 * {@link #REACH} of {@code thing} (or of {@code to}), in sight of it.
	 */
	public static boolean there(Mob v, BlockPos to, @Nullable BlockPos thing, double arrive) {
		if (v.position().distanceToSqr(Vec3.atBottomCenterOf(to)) <= arrive * arrive) {
			return true;
		}
		BlockPos about = thing != null ? thing : to;
		if (v.position().distanceToSqr(Vec3.atCenterOf(about)) > REACH * REACH) {
			return false;
		}
		return (v.getNavigation().isDone() || stalled(v)) && sees(v, about);
	}

	/** {@code v} can see {@code at} from its eyes (the block itself, or nothing in the way). */
	static boolean sees(Mob v, BlockPos at) {
		Vec3 eye = v.getEyePosition();
		BlockHitResult hit = v.level().clip(new ClipContext(eye, Vec3.atCenterOf(at), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, v));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(at) || hit.getBlockPos().distSqr(at) <= 1;
	}

	// ---- stalls, g2: no way -----------------------------------------------------------------------------------------

	/** {@code v} has made no headway for {@link #STALL_TICKS}. Each call notes where it is. */
	static boolean stalled(Mob v) {
		long now = v.level().getGameTime();
		Progress p = PROGRESS.computeIfAbsent(v.getUUID(), id -> new Progress(v.position(), now));
		p.seen = now;
		Vec3 here = v.position();
		double dx = here.x - p.mark.x, dz = here.z - p.mark.z;
		if (dx * dx + dz * dz > HEADWAY * HEADWAY || Math.abs(here.y - p.mark.y) > 1.0) {
			p.mark = here;
			p.markAt = now;
			return false;
		}
		return now - p.markAt >= STALL_TICKS;
	}

	/**
	 * (g2) {@code v} can't get to {@code to}: stood still (its walk done, or stalled) and not there, and no path from where it
	 * stands reaches it (looked for again every {@link #RECHECK_TICKS} at most).
	 */
	public static boolean noWay(Mob v, BlockPos to, @Nullable BlockPos thing, double arrive) {
		if (!(v instanceof PathfinderMob walker) || there(v, to, thing, arrive)
			|| v.position().distanceToSqr(Vec3.atCenterOf(to)) > AIM_RANGE * AIM_RANGE) {
			// (further than a path looks, it can't be told from here: the walk closes on it first)
			return false;
		}
		// (stood still a while: a walk that's only just done gets a moment to start again before asking)
		if (!stalled(v)) {
			return false;
		}
		long now = v.level().getGameTime();
		Progress p = PROGRESS.get(v.getUUID());
		if (p.checked == null || !p.checked.equals(to) || now - p.checkedAt >= RECHECK_TICKS) {
			Path path = walker.getNavigation().createPath(to, 1);
			p.reachable = path != null && path.canReach();
			p.checked = to.immutable();
			p.checkedAt = now;
		}
		return !p.reachable;
	}

	/** Forget {@code v}'s headway (a new errand, a new leg). */
	public static void fresh(Mob v) {
		PROGRESS.remove(v.getUUID());
	}

	/** (g2) Given up on a place: a scratch of the head and a word on why ({@code kind}: water, place, person). */
	public static void gaveUp(ServerLevel level, Mob v, String kind) {
		RandomSource random = level.getRandom();
		v.getNavigation().stop();
		Chats.emote(level, v, Chats.Emote.RUB_HEAD);
		Speech.say(level, v, Component.translatable("errand.jaymoskingdoms.no_way." + kind + "." + random.nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		fresh(v);
	}

	// ---- g5: time to get there ----------------------------------------------------------------------------------------

	/** (g5) Ticks {@code v} has to get to {@code to}: 20 s and 3 s every 10 blocks, never under 45 s. */
	public static int travel(Mob v, BlockPos to) {
		double d = Math.sqrt(v.position().distanceToSqr(Vec3.atBottomCenterOf(to)));
		return Math.max(TRAVEL_LEAST, TRAVEL_BASE + (int) (d / 10.0 * TRAVEL_PER_TEN));
	}

	// ---- g4: kept course --------------------------------------------------------------------------------------------

	/**
	 * (g4) Each think on the way: a villager's walk set for {@code to} if it has none or another; and if its legs follow a
	 * stray path (one ending well off {@code to} and further from it than they are), that's stopped so its walk paths afresh.
	 * Other walkers are sent there when their walk is done.
	 */
	public static void keep(Mob v, BlockPos to, float speed, int close) {
		if (!(v instanceof Villager villager)) {
			if (v.getNavigation().isDone()) {
				v.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed / 0.5F);
			}
			return;
		}
		Optional<WalkTarget> walk = villager.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET);
		boolean ours = walk != null && walk.isPresent() && walk.get().getTarget().currentBlockPosition().closerThan(to, 1.5);
		if (straying(villager, to)) {
			villager.getNavigation().stop();
			ours = false;
		}
		if (!ours) {
			BehaviorUtils.setWalkAndLookTargetMemories(villager, to, speed, close);
		}
	}

	/** (g4) {@code v}'s legs follow a path that ends well off {@code to} and further from it than {@code v} is. */
	public static boolean straying(Mob v, BlockPos to) {
		BlockPos heading = v.getNavigation().isDone() ? null : v.getNavigation().getTargetPos();
		return heading != null && heading.distSqr(to) > STRAY * STRAY && heading.distSqr(to) > v.blockPosition().distSqr(to);
	}

	// ---- g3: held course ------------------------------------------------------------------------------------------------

	/**
	 * (g3) {@code v} is on an errand, out of danger, and in the part of its day when the game would wander it about (idle, play,
	 * work, a meeting): its own walk isn't to be taken over or cleared by its brain's idle behaviours.
	 */
	public static boolean holding(Villager v) {
		if (v.hurtTime > 0 || v.isSleeping() || v.isPassenger() || Comrades.target(v) != null || McaCompat.panicking(v) || Frights.afraid(v.getUUID())
			|| Downed.isDowned(v)) {
			return false;
		}
		if (Storefronts.late(v)) {
			// (up out of bed to open the shop for a friend)
			return true;
		}
		Optional<Activity> now = v.getBrain().getActiveNonCoreActivity();
		if (now.isEmpty() || now.get() != Activity.IDLE && now.get() != Activity.PLAY && now.get() != Activity.WORK && now.get() != Activity.MEET) {
			return false;
		}
		return Routines.busy(v) || Meals.eating(v) || Outings.busy(v) || WaterChores.busy(v) || Hunters.busy(v) || Neighbours.meeting(v)
			|| MillHands.busy(v) || MillHorses.leading(v) || Bakers.busy(v) || Storefronts.busy(v)
			// ((t2) at work going between the spots of their trade's place, and (w2) at the bell: not MCA's stroll round it)
			|| WorkScenes.working(v) || SitDownTalks.busy(v)
			// (off to a seat, to the fire, to the evening's place, or at the shared pot)
			|| SeatLife.busy(v) || TownFiresides.sitting(v) || SharedPot.busy(v) || SquareSeats.busy(v) || EveningRoutines.underway(v);
	}

	/** ({@code BrainMixin}) {@code body}'s brain begins (or ends, null) its tick. */
	public static void brainTicking(@Nullable LivingEntity body) {
		ticking = body instanceof Villager v ? v : null;
	}

	/** ({@code BrainMixin}) The brain ticking now belongs to a villager holding its course: its walk is left as it is. */
	public static boolean heldNow() {
		Villager v = ticking;
		return v != null && holding(v);
	}

	// ---- b3: where they're off to --------------------------------------------------------------------------------------

	/** (b3) Where {@code v} is off to just now, in its own words, or null if it isn't on an errand. */
	public static @Nullable Component line(Mob v) {
		if (!(v instanceof Villager villager)) {
			return null;
		}
		String routine = Routines.errand(villager);
		if (routine != null) {
			return Component.translatable("errand.jaymoskingdoms.where." + routine);
		}
		if (Meals.eating(villager)) {
			return Component.translatable("errand.jaymoskingdoms.where.meal");
		}
		String water = WaterChores.doing(villager);
		if (water != null) {
			return Component.translatable("errand.jaymoskingdoms.where.water_chore");
		}
		if (Outings.busy(villager)) {
			return Component.translatable("errand.jaymoskingdoms.where.outing");
		}
		return null;
	}
}
