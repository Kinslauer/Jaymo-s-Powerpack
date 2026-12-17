package com.jaymoskingdoms.forms;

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
 * call a spar off: a training partner's ({@code TrainingPartners}), a veteran's drill spar ({@link GuardDrills}) and a Valor
 * teacher's ({@code ValorFolk}). Not while swinging or using anything: Shift and a click is a blow of its own (Powers'
 * launcher). Jaymo's Powers ends its Within bouts by the same rule ({@code core.within.KneelOff}).
 */
public final class KneelCall {
	/** Crouched and still this long (ticks) calls the spar off. */
	public static final int HOLD_TICKS = 20;
	/** Moving less than this a tick (blocks, across the ground) counts as still. */
	static final double STILL = 0.03;

	private static final Map<UUID, Long> SINCE = new HashMap<>();
	private static final Map<UUID, Vec3> LAST = new HashMap<>();

	private KneelCall() {
	}

	public static void register() {
		ServerTickEvents.START_SERVER_TICK.register(KneelCall::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SINCE.remove(handler.getPlayer().getUUID());
			LAST.remove(handler.getPlayer().getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SINCE.clear();
			LAST.clear();
		});
	}

	/** Whether {@code player} has knelt (crouched and still on the ground) for {@link #HOLD_TICKS} just now. */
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
			if (still && player.isShiftKeyDown() && player.onGround() && !player.isPassenger() && !player.isSpectator()
				&& !player.isUsingItem() && !player.isSwinging()) {
				SINCE.putIfAbsent(id, player.level().getGameTime());
			} else {
				SINCE.remove(id);
			}
		}
	}
}
