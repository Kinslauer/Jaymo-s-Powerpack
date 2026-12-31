package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.QuestMarks;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The client half of {@link QuestMarks}: keeps the marks the server sends and hands them to {@link EmbersQuests} when Ember's
 * Atlas is loaded. Without it there's no map of the player's own to mark (the journal's map has its marks in the journal's
 * own packet). If Ember's Atlas ever throws, its quest markers are left alone for the rest of the session.
 */
final class QuestMarksClient {
	/** How often (ticks) the markers are checked against the marks. */
	static final int REFRESH_TICKS = 5;
	private static final boolean EMBERS = FabricLoader.getInstance().isModLoaded("embersatlas");
	private static List<QuestMarks.Mark> marks = List.of();
	private static boolean broken;

	private QuestMarksClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(QuestMarks.Marks.TYPE, (payload, context) -> marks = List.copyOf(payload.marks()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			marks = List.of();
			if (EMBERS) {
				EmbersQuests.left();
			}
		});
		if (!EMBERS) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (broken || minecraft.player == null || minecraft.level == null) {
				return;
			}
			try {
				if (minecraft.player.tickCount % REFRESH_TICKS == 0) {
					EmbersQuests.refresh(marks, QuestClient.goal());
				}
				EmbersQuests.tick(minecraft, QuestClient.goal());
			} catch (Throwable t) {
				broken = true;
				JaymosKingdoms.LOGGER.warn("Ember's Atlas quest markers turned off", t);
			}
		});
	}

	/** Quest {@code id} was just taken, or picked to be tracked: its marker's light beam shows for a moment. */
	static void beam(String id) {
		if (EMBERS) {
			EmbersQuests.beam(id);
		}
	}
}
