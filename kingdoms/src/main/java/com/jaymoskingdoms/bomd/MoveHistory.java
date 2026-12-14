package com.jaymoskingdoms.bomd;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Where each player has been these last ten ticks, so a boss can cast at where they're running to. After Bosses of Mass
 * Destruction's {@code PlayerMoveHistory} (LGPL-3.0, miyo6032), kept in a map instead of a Cardinal Components component;
 * a jump of more than about two blocks in a tick (a teleport) starts it over.
 */
public final class MoveHistory {
	static final int KEEP = 10;
	static final double JUMP_SQR = 5.0;
	private static final Map<UUID, Deque<Vec3>> PAST = new HashMap<>();

	private MoveHistory() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Deque<Vec3> past = PAST.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
				Vec3 now = player.position();
				if (!past.isEmpty() && past.peekLast().distanceToSqr(now) > JUMP_SQR) {
					past.clear();
				}
				past.addLast(now);
				while (past.size() > KEEP) {
					past.removeFirst();
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PAST.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PAST.clear());
	}

	public static List<Vec3> of(ServerPlayer player) {
		Deque<Vec3> past = PAST.get(player.getUUID());
		return past == null ? List.of() : new ArrayList<>(past);
	}

	/** Where {@code player} is running to. */
	public static Vec3 ahead(ServerPlayer player) {
		return BomdMath.predict(of(player), player.position());
	}
}
