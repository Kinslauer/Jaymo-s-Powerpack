package com.jaymospowers.core.within;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-17): "you should be able to call off spars and stop shadowboxing in the within by crouching and kneeling".
 * Crouched (a plain sneak or the low crouch) on the ground and standing still for {@link #HOLD_TICKS} counts as kneeling to
 * end the bout (not with the attack key down, using something or in an execution: Shift and a click is the launcher, or
 * the kill and spare holds): the Within's opponents and your shadow go ({@link WithinFoes}). Kingdoms' training partners keep their own
 * count of the same rule ({@code TrainingPartners}), so a spar with a guard ends the same way.
 */
public final class KneelOff {
	/** Crouched and still this long (ticks) ends the bout. The low crouch's knee comes down at 8 ({@code core.Kneel}). */
	public static final int HOLD_TICKS = 20;
	/** Moving less than this a tick (blocks, across the ground) counts as still. */
	static final double STILL = 0.03;

	private static final Map<UUID, Long> SINCE = new HashMap<>();
	private static final Map<UUID, Vec3> LAST = new HashMap<>();

	private KneelOff() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(KneelOff::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SINCE.remove(handler.player.getUUID());
			LAST.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SINCE.clear();
			LAST.clear();
		});
	}

	/** Whether {@code player} has been crouched and still on the ground for {@link #HOLD_TICKS} just now. */
	public static boolean held(ServerPlayer player) {
		Long since = SINCE.get(player.getUUID());
		return since != null && player.level().getGameTime() - since >= HOLD_TICKS;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			Vec3 here = player.position();
			Vec3 last = LAST.put(id, here);
			boolean still = last != null && here.subtract(last).horizontalDistanceSqr() < STILL * STILL;
			// (Shift with a click is something else: the launcher, or the kill and spare holds on a beaten foe)
			if (still && player.isShiftKeyDown() && player.onGround() && !player.isPassenger() && !player.isSpectator()
				&& !player.isUsingItem() && !com.jaymospowers.combat.Fighting.attackDown(player)
				&& !com.jaymospowers.core.finisher.Finishers.busy(player)) {
				SINCE.putIfAbsent(id, player.level().getGameTime());
			} else {
				SINCE.remove(id);
			}
		}
	}
}
