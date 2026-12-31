package com.jaymoskingdoms.client;

import com.jaymoskingdoms.QuestMarks;
import com.jaymoskingdoms.client.hud.HudStyle;
import dev.tysontheember.embersatlas.api.AtlasClientApi;
import dev.tysontheember.embersatlas.client.AtlasClient;
import dev.tysontheember.embersatlas.marker.Marker;
import dev.tysontheember.embersatlas.marker.MarkerStore;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The player's quests on Ember's Atlas (Andy, 2026-12-31, and his picks): each mark the server sends ({@link QuestMarks}: only
 * what's been found, but for a guided tale) is a gold marker on the maps, in a group of its own ({@link #GROUP}). The one the
 * goal box shows ({@link QuestClient#goal}) is a waypoint too: Ember's Atlas draws it in the world, with its name and how far.
 * <p>
 * Andy: "the beam should only be visible for 3s after quest obtainment or selection". So a quest marker's light beam is kept
 * back ({@link #noBeam}, asked by a mixin where Ember's Atlas draws its beams) but for {@link #BEAM_MS} once its quest is taken
 * or picked in the journal, counted from when no screen is in the way.
 * <p>
 * Loaded only when Ember's Atlas is ({@link QuestMarksClient}). The markers are Ember's Atlas's own, so it saves them with
 * the rest: any left from an earlier visit is known by its id and goes when the marks don't have it.
 */
public final class EmbersQuests {
	/** The markers' group in Ember's Atlas's list. */
	static final String GROUP = "Quests";
	/** How long a beam shows (ms), and how long one waits for its marker to be there before it's let go (ticks). */
	static final long BEAM_MS = 3000L;
	static final int BEAM_WAIT = 100;

	/** The markers put up, by id. */
	private static final Map<UUID, Marker> UP = new HashMap<>();
	/** The quest whose beam is still to show, and how many ticks it has waited. */
	private static @Nullable String pending;
	private static int waited;
	/** The marker whose beam shows now, and until when (ms). */
	private static @Nullable UUID beaming;
	private static long beamUntil;

	private EmbersQuests() {
	}

	private static UUID id(String quest) {
		return UUID.nameUUIDFromBytes(("jaymoskingdoms:quest:" + quest).getBytes(StandardCharsets.UTF_8));
	}

	static void left() {
		UP.clear();
		pending = null;
		beaming = null;
	}

	/** The markers as {@code marks} has them: what's new put up, what moved moved, what's gone taken down. */
	static void refresh(List<QuestMarks.Mark> marks, String goal) {
		if (!AtlasClientApi.available()) {
			return;
		}
		MarkerStore store = AtlasClient.markers();
		Map<UUID, QuestMarks.Mark> wanted = new HashMap<>();
		for (QuestMarks.Mark mark : marks) {
			wanted.put(id(mark.quest()), mark);
		}
		boolean changed = false;
		for (Marker m : List.copyOf(store.all())) {
			// (ours: put up now, or left from an earlier visit; a player's own markers have random ids)
			boolean ours = UP.containsKey(m.id) || m.id.version() == 3 && m.group.equals(GROUP);
			if (ours && !wanted.containsKey(m.id)) {
				changed |= store.remove(m.id);
			}
		}
		UP.clear();
		for (Map.Entry<UUID, QuestMarks.Mark> e : wanted.entrySet()) {
			QuestMarks.Mark mark = e.getValue();
			Marker shown = store.find(e.getKey());
			boolean fresh = shown == null;
			if (fresh) {
				shown = new Marker();
				shown.id = e.getKey();
				shown.group = GROUP;
				shown.color = HudStyle.GOLD;
			}
			String name = mark.name().getString();
			name = name.length() > 64 ? name.substring(0, 64) : name;
			boolean tracked = mark.quest().equals(goal);
			if (fresh || shown.x != mark.pos().getX() || shown.y != mark.pos().getY() || shown.z != mark.pos().getZ() || shown.tracked != tracked
				|| !shown.name.equals(name) || !shown.dimension.equals(mark.dimension())) {
				shown.x = mark.pos().getX();
				shown.y = mark.pos().getY();
				shown.z = mark.pos().getZ();
				shown.name = name;
				shown.dimension = mark.dimension();
				shown.tracked = tracked;
				changed = true;
			}
			if (fresh) {
				store.add(shown);
			}
			UP.put(shown.id, shown);
		}
		if (changed) {
			store.changed();
		}
	}

	/** Quest {@code quest}'s beam is to show, as soon as its marker is up and nothing's in the way. */
	static void beam(String quest) {
		pending = quest;
		waited = 0;
	}

	static void tick(Minecraft minecraft, String goal) {
		if (pending == null || minecraft.gui.screen() != null) {
			return;
		}
		Marker m = UP.get(id(pending));
		if (m != null && m.tracked && pending.equals(goal)) {
			beaming = m.id;
			beamUntil = Util.getMillis() + BEAM_MS;
			pending = null;
		} else if (++waited > BEAM_WAIT) {
			// (nowhere to show: not found yet, or not the one the goal box is on)
			pending = null;
		}
	}

	/** Whether {@code marker} is a quest's, and its beam isn't to be seen now. */
	public static boolean noBeam(Marker marker) {
		return UP.containsKey(marker.id) && !(marker.id.equals(beaming) && Util.getMillis() < beamUntil);
	}
}
