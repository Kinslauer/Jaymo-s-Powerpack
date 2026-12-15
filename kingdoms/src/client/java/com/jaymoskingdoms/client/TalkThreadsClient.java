package com.jaymoskingdoms.client;

import com.jaymoskingdoms.TalkThreads;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * The client half of {@link TalkThreads}: who has a conversation with you left unfinished (Andy's pick b1, 2026-12-15:
 * "it starts in Reply, and an unfinished one can be reopened from its own tree later"). The talk wheel and the hail wheel
 * show them a "Matter" slice of its own ({@link TalkFirst}, {@link HailsClient}) while nothing of theirs waits on you;
 * picking it takes the conversation up where it was.
 */
public final class TalkThreadsClient {
	private static final Set<Integer> PENDING = new HashSet<>();

	private TalkThreadsClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TalkThreads.Pending.TYPE, (payload, context) -> {
			if (payload.on()) {
				PENDING.add(payload.entityId());
			} else {
				PENDING.remove(payload.entityId());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PENDING.clear());
	}

	/** {@code entityId} has something unfinished with you, and nothing of theirs is waiting on your answer just now. */
	static boolean pending(int entityId) {
		return PENDING.contains(entityId) && AskHails.of(entityId) == null;
	}

	/** Take it up: they put where it had got to to you again. */
	static void resume(int entityId) {
		PENDING.remove(entityId);
		if (ClientPlayNetworking.canSend(TalkThreads.Resume.TYPE)) {
			ClientPlayNetworking.send(new TalkThreads.Resume(entityId));
		}
	}
}
