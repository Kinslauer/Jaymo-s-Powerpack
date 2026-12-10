package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A farmstead worker's round (Andy's Homesteads picks b1, b2, p1, p2, f1, f2): out to a list of spots in turn, something
 * done at each ({@link Act}), then home with what they got, into the farmstead's chests. The beekeeper's walk round the
 * hives, the prospector's riverbed digging and rock tapping and the forager's basket round are rounds
 * ({@link Beekeepers}, {@link Prospectors}, {@link Foragers}); each trade says when to go and what's done where.
 */
final class SteadingRounds {
	static final int EVERY = 5;
	/** Close enough to work a spot; how long to try for one spot, and for the whole round, before giving it up. */
	static final double REACH = 2.5, WALK = 0.6;
	static final long SPOT_TICKS = 600L, ROUND_TICKS = 7200L;
	static final int LINES = 3;

	/** What's done at one spot of a round. */
	interface Act {
		void at(ServerLevel level, Villager v, Round round, BlockPos at);
	}

	static final class Round {
		final Villager walker;
		final String kind;
		final List<BlockPos> todo;
		final List<ItemStack> bag = new ArrayList<>();
		final BlockPos home;
		final int steading;
		final double reach;
		final Act act;
		final long started;
		long spotFrom;
		boolean homeward;

		Round(Villager walker, String kind, List<BlockPos> todo, BlockPos home, int steading, double reach, Act act, long now) {
			this.walker = walker;
			this.kind = kind;
			this.todo = new ArrayList<>(todo);
			this.home = home.immutable();
			this.steading = steading;
			this.reach = reach;
			this.act = act;
			this.started = now;
			this.spotFrom = now;
		}
	}

	private static final Map<UUID, Round> ROUNDS = new HashMap<>();

	private SteadingRounds() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SteadingRounds::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ROUNDS.clear());
	}

	/** {@code v} is out on a round. */
	static boolean busy(Villager v) {
		return ROUNDS.containsKey(v.getUUID());
	}

	/** The kind of round {@code v} is on ("hives", "gravel", "survey", "basket", ...), or null. */
	static @Nullable String kind(Villager v) {
		Round r = ROUNDS.get(v.getUUID());
		return r == null ? null : r.kind;
	}

	/** (Hails) What {@code v} says on their round, else null. */
	static @Nullable Component line(ServerLevel level, Villager v) {
		String kind = kind(v);
		return kind == null ? null : Component.translatable("hail.jaymoskingdoms.doing.round." + kind + "." + level.getRandom().nextInt(LINES));
	}

	/**
	 * Sends {@code v} out on a round of {@code todo}, holding {@code hold}, doing {@code act} at each and coming back to
	 * {@code home}. False (and nothing starts) if there's nowhere to go or they're out already.
	 */
	static boolean start(ServerLevel level, Villager v, Steadings.Steading s, String kind, List<BlockPos> todo, BlockPos home, double reach,
		@Nullable Item hold, Act act) {
		if (todo.isEmpty() || busy(v)) {
			return false;
		}
		Round r = new Round(v, kind, todo, home, s.faction().id(), reach, act, level.getGameTime());
		ROUNDS.put(v.getUUID(), r);
		if (hold != null) {
			ErrandWork.hold(v, hold);
		}
		walk(v, r.todo.getFirst());
		return true;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (ROUNDS.isEmpty() || now % EVERY != 0) {
			return;
		}
		for (Iterator<Round> it = ROUNDS.values().iterator(); it.hasNext(); ) {
			Round r = it.next();
			if (!step(level, r, now)) {
				it.remove();
				end(level, r);
			}
		}
	}

	/** One think on the round: false once it's over. */
	private static boolean step(ServerLevel level, Round r, long now) {
		Villager v = r.walker;
		if (!v.isAlive() || v.isRemoved() || v.level() != level || Downed.isDowned(v) || v.isSleeping() || SteadingTrips.away(v)
			|| now - r.started > ROUND_TICKS) {
			return false;
		}
		if (r.homeward || r.todo.isEmpty()) {
			r.homeward = true;
			if (v.position().distanceToSqr(Vec3.atBottomCenterOf(r.home)) <= 9.0 || now - r.spotFrom > SPOT_TICKS * 2) {
				return false;
			}
			if (now % 20 == 0 || v.getNavigation().isDone()) {
				walk(v, r.home);
			}
			return true;
		}
		BlockPos at = r.todo.getFirst();
		if (v.getEyePosition().distanceToSqr(Vec3.atCenterOf(at)) > r.reach * r.reach) {
			if (now - r.spotFrom > SPOT_TICKS) {
				next(r, now);
			} else if (now % 20 == 0 || v.getNavigation().isDone()) {
				walk(v, at);
			}
			return true;
		}
		v.getNavigation().stop();
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		r.act.at(level, v, r, at);
		next(r, now);
		return true;
	}

	private static void next(Round r, long now) {
		if (!r.todo.isEmpty()) {
			r.todo.removeFirst();
		}
		r.spotFrom = now;
		if (r.todo.isEmpty()) {
			r.homeward = true;
			walk(r.walker, r.home);
		} else {
			walk(r.walker, r.todo.getFirst());
		}
	}

	/** Home (or given up): what they got into the chests, else their pockets. */
	private static void end(ServerLevel level, Round r) {
		Steadings.Steading s = Steadings.get(r.steading);
		for (ItemStack stack : r.bag) {
			ItemStack left = s != null && Storage.loaded(level, s.faction()) ? Storage.put(level, s.faction(), stack.copy()) : stack.copy();
			if (!left.isEmpty()) {
				NpcPockets.give(level, r.walker, left);
			}
		}
		r.bag.clear();
		ErrandWork.letGo(r.walker);
	}

	/** {@code v} is free to go out: not at a routine, a meal, market, a hunt or another round, not asleep or down. */
	static boolean free(Villager v) {
		return !busy(v) && Routines.idle(v) && !Routines.busy(v) && !Meals.eating(v) && !SteadingTrips.away(v) && !v.isSleeping()
			&& !Downed.isDowned(v) && !Hunters.busy(v) && !v.isBaby();
	}

	/** {@code v}'s home: their MCA home, else the farmstead's middle. */
	static BlockPos home(ServerLevel level, Steadings.Steading s, Villager v) {
		return McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(net.minecraft.core.GlobalPos::pos).orElse(s.faction().seat());
	}

	/** {@code v}'s bench (their job site), else null. */
	static @Nullable BlockPos bench(ServerLevel level, Villager v) {
		return v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE).filter(g -> g.dimension() == level.dimension())
			.map(net.minecraft.core.GlobalPos::pos).orElse(null);
	}

	/** Neither a realm's law land nor a player's homestead. */
	static boolean wild(ServerLevel level, BlockPos at) {
		return Theft.lawAt(level, at) == null && Homesteads.ownerAt(level, at) == null;
	}

	static void walk(Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, (float) WALK, 1);
	}
}
