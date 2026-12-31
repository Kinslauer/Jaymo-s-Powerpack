package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Someone of a tale who keeps an eye on the player through it (a tale's {@code "tending"}), so a linear tale stays on its
 * road. Andy's pick for the guided first hour (2026-12-30): "She calls you back by name, then walks over to you; after a
 * minute idle she repeats the one thing to do, in a line over her head (no chat text)."
 * <ul>
 * <li><b>Wandering off</b>: a player further than {@code far} blocks from them for {@link #CALL} seconds is called back by
 * their character's name; still away {@link #FETCH} seconds on, they walk over to the player ({@link TaleCast#fetch}).</li>
 * <li><b>Standing idle</b>: a step that's been open {@code idle} seconds without being done has its {@code "nudge"} line said
 * again by them, and again every {@code idle} seconds after.</li>
 * </ul>
 * {@code "tending": {"who": "keeper", "far": 14, "idle": 60, "until": "road"}}: {@code until} is the step from which they no
 * longer tend (the player's on their own way). Fights, cutscenes and those of the tale's steps that are about somebody else
 * ({@code who} another role) aren't tended; a step's {@code "nudge"} is said whoever it's about. Nothing is said while the
 * player is in a talk or a scene.
 */
final class TaleTending {
	/** Seconds away before they're called, and before they're fetched. */
	static final int CALL = 4, FETCH = 12;
	/** How long the one tending walks after them before giving up (ticks). */
	static final int FETCH_TICKS = 20 * 30;
	/** They only call or nudge from this near (blocks): further off, they can't be heard. */
	static final double HEARD = 40.0;
	/** What's kept on the run while a step's open: seconds away, seconds since the last nudge. */
	private static final String AWAY = "tend_away", IDLE = "tend_idle";
	/** The ways of calling someone back ({@code tale.jaymoskingdoms.tend.call.<n>}). */
	private static final int CALLS = 4;

	private TaleTending() {
	}

	/** Once a second, for an open step of {@code run} that didn't move on this second. */
	static void tend(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step, String kind) {
		JsonObject tending = Tale.object(tale.json, "tending");
		String role = Tale.string(tending, "who", "");
		if (role.isEmpty() || reached(run, Tale.string(tending, "until", ""))) {
			return;
		}
		if (StoryScenes.playing(player) || Menus.asking(player) || kind.equals("foe") || kind.equals("cutscene") || Crowd.fighting(player)) {
			run.scratch.remove(AWAY);
			return;
		}
		LivingEntity who = Tales.entity(level, Tales.uuid(run.cast.get(role)));
		if (!(who instanceof Mob keeper) || !keeper.isAlive() || Downed.isDowned(keeper) || keeper.level() != player.level()
			|| keeper.distanceTo(player) > HEARD) {
			return;
		}
		String about = Tale.string(step, "who", role);
		double far = Tale.decimal(tending, "far", 14.0);
		if (about.equals(role) && keeper.distanceTo(player) > far) {
			int away = Tales.parse(run.scratch.getOrDefault(AWAY, "0"), 0) + 1;
			run.scratch.put(AWAY, Integer.toString(away));
			if (away == CALL) {
				int n = 1 + player.getRandom().nextInt(CALLS);
				Speech.tell(level, keeper, player, Component.translatable("tale.jaymoskingdoms.tend.call." + n, CharacterNames.nameOf(player)), Speech.WHITE);
			} else if (away == FETCH) {
				TaleCast.fetch(keeper, player, FETCH_TICKS);
			}
		} else {
			run.scratch.remove(AWAY);
		}
		Component nudge = nudge(player, run, step);
		int idle = Tale.number(tending, "idle", 60);
		if (nudge != null && idle > 0) {
			int since = Tales.parse(run.scratch.getOrDefault(IDLE, "0"), 0) + 1;
			run.scratch.put(IDLE, Integer.toString(since));
			if (since >= idle) {
				run.scratch.put(IDLE, "0");
				Speech.tell(level, keeper, player, nudge, Speech.WHITE);
			}
		}
	}

	/** The step's line said again to one who's stood idle at it (one of several, at random), or null. */
	private static @Nullable Component nudge(ServerPlayer player, Tales.Run run, JsonObject step) {
		List<String> lines = Tale.strings(step.get("nudge"));
		if (lines.isEmpty()) {
			return null;
		}
		return Tales.text(player, run, lines.get(player.getRandom().nextInt(lines.size())));
	}

	/** Whether {@code run} has come to {@code until}, or past it (a step it's been through). */
	private static boolean reached(Tales.Run run, String until) {
		return !until.isEmpty() && (run.step.equals(until) || run.vars.containsKey(PASSED + until));
	}

	/** Kept on the run when the step a tending ends at opens ({@link #passed}). */
	static final String PASSED = "tend_passed:";

	/** {@code run} has just moved on to {@code step}: if it's the one tending ends at, that's kept. */
	static void passed(Tale tale, Tales.Run run, String step) {
		JsonObject tending = Tale.object(tale.json, "tending");
		if (step.equals(Tale.string(tending, "until", ""))) {
			run.vars.put(PASSED + step, "1");
		}
	}
}
