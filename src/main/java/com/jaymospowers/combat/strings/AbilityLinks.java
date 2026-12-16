package com.jaymospowers.combat.strings;

import com.jaymospowers.api.PowerKey;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Abilities worked into Reason's strings (Andy's picks for the Within, 2026-12-16): how a press of an ability's key meets
 * the blow under way ({@link StringEngine#window}).
 * <ul>
 * <li><b>In the wind-up</b> (a5): the blow is taken back unthrown and the ability goes; the string keeps its place.</li>
 * <li><b>While the blow comes out</b>: nothing cuts it. The press waits the few ticks until it's through, then is met as
 * below.</li>
 * <li><b>In the recovery</b> (a1 to a3): the ability links off the blow, hit or miss, at a quarter less cost (a4,
 * {@link #LINKED_COST}); if it went, the recovery is cut and the string keeps its place for the next click
 * ({@link StringEngine#keep}).</li>
 * <li><b>The abilities that never link</b> (r1, Andy's "none" ones: ultimates, beams, big moves): they can't start while a
 * blow is out. Pressed then, they wait until it's done ({@link #WAIT_MOST} at most) and go then. Which presses those are
 * comes from {@link AbilityStarts}: the C and X keys, the Rig's and the Nanite suit's actives, the blood moves and the
 * moves with their own keys always; a power key when its press is one of them.</li>
 * </ul>
 * Each ability's input goes through here ({@link #key}, {@link #waits}, {@link #links}) before it reaches its power. A
 * press that waits keeps its order with the presses and let-gos after it, so a held key is let go only after it went.
 * <p>
 * Whether an ability went is told by what it paid: the powers' costs and cooldowns call {@link #cost} and {@link #went}
 * as they're spent, and only inside a link do they cost less.
 */
public final class AbilityLinks {
	/** A linked ability's cost, as a share of its own (a4: "a quarter cheaper"). */
	public static final float LINKED_COST = 0.75F;
	/** The most a press waits for a blow to be done (ticks): past it, it's dropped. */
	static final int WAIT_MOST = 40;

	/** A press (or let-go) waiting its turn: whether it's one that never links, its key's way down or up, and when it came. */
	private record Held(boolean never, boolean down, Runnable run, long at) {
	}

	private static final Map<UUID, ArrayDeque<Held>> WAITING = new HashMap<>();

	/** Whose ability input is being met just now, in a link or a string's place; whether it paid; what its cost is multiplied by. */
	private static @Nullable ServerPlayer scoped;
	private static boolean went;
	private static float costFactor = 1.0F;

	private AbilityLinks() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(AbilityLinks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> WAITING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> WAITING.clear());
	}

	// ---- the inputs -------------------------------------------------------------------------------------------------

	/** A power key (R G V B) went down or up: {@code run} gives it to the power, now or when the blow allows. */
	public static void key(ServerPlayer player, PowerKey key, boolean down, Runnable run) {
		press(player, down, () -> AbilityStarts.never(player, key), run);
	}

	/** An input whose every move never links (r1): the C key, an X key's move, the Rig's and the suit's actives, a blood move. */
	public static void waits(ServerPlayer player, boolean down, Runnable run) {
		press(player, down, () -> true, run);
	}

	/** An input whose moves link off a blow as the power keys' do (Kingdoms' combat arts, from Kingdoms by reflection). */
	public static void links(ServerPlayer player, boolean down, Runnable run) {
		press(player, down, () -> false, run);
	}

	/** The gate with its own "can't link, waits for the blow" test. */
	public static void press(ServerPlayer player, boolean down, BooleanSupplier never, Runnable run) {
		ArrayDeque<Held> waiting = WAITING.get(player.getUUID());
		boolean isNever = down && never.getAsBoolean();
		if (waiting != null && !waiting.isEmpty()) {
			// (behind one already waiting: in order, so a let-go never comes before its press)
			waiting.add(new Held(isNever, down, run, player.level().getGameTime()));
			return;
		}
		if (!meet(player, down, isNever, run)) {
			WAITING.computeIfAbsent(player.getUUID(), id -> new ArrayDeque<>()).add(new Held(isNever, down, run, player.level().getGameTime()));
		}
	}

	/** Meets a press with the blow under way: true if it was dealt with (gone, or linked), false if it must wait. */
	private static boolean meet(ServerPlayer player, boolean down, boolean never, Runnable run) {
		if (!down || !StringEngine.on() || !com.jaymospowers.combat.CombatStance.on(player)) {
			run.run();
			return true;
		}
		switch (StringEngine.window(player)) {
			case NONE -> {
				run.run();
				return true;
			}
			case WIND_UP -> {
				// a5: the blow is taken back unthrown, and the ability goes; the string keeps its place
				StringEngine.cancelInto(player);
				StringEngine.keep(player);
				run.run();
				return true;
			}
			case ACTIVE -> {
				// nothing cuts a blow coming out: the press waits till it's through
				return false;
			}
			default -> {
				if (never) {
					// r1: not while a blow is out; it goes when it's done
					return false;
				}
				// a1 to a4: linked off the blow, hit or miss, for less; if it went, the recovery is cut and the place kept
				if (inScope(player, LINKED_COST, run)) {
					StringEngine.cancelInto(player);
					StringEngine.keep(player);
				}
				return true;
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (WAITING.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, ArrayDeque<Held>>> it = WAITING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, ArrayDeque<Held>> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			ArrayDeque<Held> waiting = entry.getValue();
			if (player == null || !player.isAlive()) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			while (!waiting.isEmpty()) {
				Held held = waiting.peek();
				if (held.down() && now - held.at() > WAIT_MOST) {
					// waited too long: the press is dropped (its let-go still goes, below, harmlessly)
					waiting.poll();
					continue;
				}
				if (!meet(player, held.down(), held.never(), held.run())) {
					break;
				}
				waiting.poll();
			}
			if (waiting.isEmpty()) {
				it.remove();
			}
		}
	}

	/** Whether {@code player} has an ability press waiting for their blow to be done. */
	public static boolean waiting(ServerPlayer player) {
		ArrayDeque<Held> waiting = WAITING.get(player.getUUID());
		return waiting != null && !waiting.isEmpty();
	}

	// ---- what a move pays -------------------------------------------------------------------------------------------

	/**
	 * Runs {@code run} as {@code player}'s ability input, its costs multiplied by {@code factor}: true if anything was paid
	 * in it (a cost or a cooldown), so the ability went.
	 */
	static boolean inScope(ServerPlayer player, float factor, Runnable run) {
		ServerPlayer wasScoped = scoped;
		boolean wasWent = went;
		float wasFactor = costFactor;
		scoped = player;
		went = false;
		costFactor = factor;
		try {
			run.run();
			return went;
		} finally {
			boolean paid = went;
			scoped = wasScoped;
			went = wasWent || paid && wasScoped == player;
			costFactor = wasFactor;
		}
	}

	/** A power's cost {@code cost}, as it's spent by {@code player}: less inside a link. Tells that the ability went. */
	public static float cost(ServerPlayer player, float cost) {
		if (scoped != player) {
			return cost;
		}
		went = true;
		return cost * costFactor;
	}

	/** {@link #cost(ServerPlayer, float)} for a whole-number cost (never less than 1 for a cost of 1 or more). */
	public static int cost(ServerPlayer player, int cost) {
		if (scoped != player) {
			return cost;
		}
		went = true;
		return cost <= 0 ? cost : Math.max(1, Math.round(cost * costFactor));
	}

	/** A power started a cooldown, or otherwise went, for {@code player}: the ability went. */
	public static void went(ServerPlayer player) {
		if (scoped == player) {
			went = true;
		}
	}

	/** {@link #went} for a cooldown being set: hands {@code ticks} back as they are. */
	public static int cooldown(ServerPlayer player, int ticks) {
		went(player);
		return ticks;
	}
}
