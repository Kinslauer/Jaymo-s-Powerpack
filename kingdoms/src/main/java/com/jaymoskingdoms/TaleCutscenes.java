package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * A tale's cutscene ({@code "do": "cutscene"}): an acted scene ({@link Staging}) played as a step of it, with the tale's own
 * people in it. {@code play} names the scene ({@code story_scenes/<play>.json}); {@code at} the place it happens at (left
 * out: where the player stands), begun once they come within {@code near} blocks of it; {@code cast} which of the tale's
 * roles ({@code giver}, one of its cast) plays which of the scene's. Whoever shares the tale and is close by is in it too.
 * How it came out (the scene's {@code result}) is kept as {@code cut} ({@code "?cut=told"}), and the tale goes on. A scene
 * broken off (they left the game in the middle) is met again.
 * <p>
 * Also (the guided first hour's scenes, Andy's picks 2026-12-30): {@code after}, seconds from when the step opened before it
 * may begin (so it doesn't cut into a waking shot); {@code toward}, another of the tale's places, which then sets the stage's
 * "ahead" (from {@code at} toward it), so its marks stand at the same spots of a written start however it was turned and
 * wherever the player stands. It waits a little for the tale's people it casts to be set out, before a stand-in plays them;
 * and never begins while a place's entrance film is on.
 */
public final class TaleCutscenes {
	/** How near the place it begins (blocks), if the step doesn't say; how near another of the party must be to be in it. */
	static final int NEAR = 8;
	static final double TOGETHER = 32.0;
	/** Tried again after this long when it couldn't begin, or was broken off (ticks). */
	static final int AGAIN = 100;

	/** Run → when it may next be tried (game time). */
	private static final Map<String, Long> WAIT = new HashMap<>();
	/** What's kept on the run while the step's open: seconds it's been open, and seconds it's waited on its people. */
	private static final String OPEN = "cut_open", WAITED = "cut_waited";
	/** Where a scene is played and which way it faces. */
	public record Stage(Vec3 middle, float yaw) {
	}

	/**
	 * Where {@code step}'s scene is played (its {@code "at"}, or just ahead of the player), and which way the stage faces: from
	 * {@code at} to {@code "toward"}, or along {@code "toward": [from, to]} (two of the tale's places: a stage away from the
	 * line they make still faces as the build does), or else from the player. Null while they're further than {@code "near"}.
	 */
	public static @org.jspecify.annotations.Nullable Stage stage(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		String at = Tale.pickString(step, "at", Tales.facts(player, run), "");
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot()), middle = player.position().add(ahead.scale(2.0));
		float yaw = player.getYRot();
		if (!at.isEmpty()) {
			BlockPos place = Tales.place(level, run, tale, at);
			middle = Vec3.atBottomCenterOf(place);
			double x = middle.x - player.getX(), z = middle.z - player.getZ();
			if (Math.sqrt(x * x + z * z) > Tale.number(step, "near", NEAR)) {
				return null;
			}
			List<String> toward = Tale.strings(step.get("toward"));
			if (!toward.isEmpty()) {
				// (the stage faces from one of the tale's places to another, as the build stands)
				Vec3 from = toward.size() > 1 ? Vec3.atBottomCenterOf(Tales.place(level, run, tale, toward.get(0))) : middle;
				Vec3 to = Vec3.atBottomCenterOf(Tales.place(level, run, tale, toward.get(toward.size() - 1)));
				x = to.x - from.x;
				z = to.z - from.z;
			}
			if (x * x + z * z > 1.0) {
				yaw = (float)(Mth.atan2(z, x) * Mth.RAD_TO_DEG) - 90.0F;
			}
		}
		return new Stage(middle, yaw);
	}

	/** How long it waits for the tale's people it casts to be set out before stand-ins play them (seconds). */
	static final int CAST_WAIT = 10;

	private TaleCutscenes() {
	}

	static void watch(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		long now = level.getGameTime();
		Long wait = WAIT.get(run.instance);
		// (counted once a second, as the tale is watched)
		int open = Tales.parse(run.scratch.getOrDefault(OPEN, "0"), 0) + 1;
		run.scratch.put(OPEN, Integer.toString(open));
		if (open <= Tale.number(step, "after", 0)) {
			return;
		}
		if (wait != null && now < wait && wait - now <= AGAIN || !StoryScenes.fit(player) || Crowd.fighting(player) || Menus.asking(player)
			|| com.jaymoskingdoms.films.PlaceIntros.watching(player)) {
			return;
		}
		Stage stage = stage(level, player, run, tale, step);
		if (stage == null) {
			return;
		}
		Vec3 middle = stage.middle();
		float yaw = stage.yaw();
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		JsonObject roles = Tale.object(step, "cast");
		boolean missing = false;
		for (String role : roles.keySet()) {
			if (TaleScenes.who(level, player, run, Tale.string(roles, role, "")) instanceof LivingEntity who && who.isAlive()) {
				cast.put(role, who);
			} else {
				missing = true;
			}
		}
		if (missing) {
			// (one of the tale's people isn't set out yet: they're given a moment before a stand-in plays them)
			int waited = Tales.parse(run.scratch.getOrDefault(WAITED, "0"), 0) + 1;
			run.scratch.put(WAITED, Integer.toString(waited));
			if (waited <= CAST_WAIT) {
				return;
			}
		}
		List<ServerPlayer> watching = new ArrayList<>();
		for (ServerPlayer p : Tales.sharers(player, run)) {
			if (p == player || p.level() == level && p.distanceTo(player) < TOGETHER && StoryScenes.fit(p)) {
				watching.add(p);
			}
		}
		WAIT.put(run.instance, now + AGAIN);
		StoryScenes.play(watching, Tale.pickString(step, "play", Tales.facts(player, run), ""), middle, yaw, cast, (who, result, finished) -> {
			if (!finished) {
				WAIT.put(run.instance, level.getGameTime() + AGAIN);
				return;
			}
			WAIT.remove(run.instance);
			// (the run as it is now: it may have moved on, or been read afresh, while the scene played)
			Tales.Run live = Tales.run(who, run.instance);
			if (live != null && live.step.equals(run.step)) {
				Tales.each(who, live, r -> r.vars.put("cut", result));
				ride(level, who, live, tale, step);
				Tales.go(who, live, step.get("then"), null);
			}
		});
	}

	/** How far short of a {@code "ride_to"} place the ride sets you down (blocks): the edge of a town, not its square. */
	static final int RIDE_SHORT = 40;

	/**
	 * (Andy's pick for the guided first hour's road, 2026-12-30: the carter "gives you a ride the rest of the way") A scene
	 * with {@code "ride_to": "<place>"} ends with the player, and {@code "ride_with"} (one of the tale's people), set down on the
	 * ground {@link #RIDE_SHORT} blocks short of that place, on the side they came from. The scene ends in the dark, so the
	 * ride is the time it was dark.
	 */
	private static void ride(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		String to = Tale.string(step, "ride_to", "");
		if (to.isEmpty()) {
			return;
		}
		BlockPos place = Tales.place(level, run, tale, to);
		if (place == null) {
			return;
		}
		Vec3 from = player.position(), there = Vec3.atBottomCenterOf(place);
		Vec3 back = new Vec3(from.x - there.x, 0.0, from.z - there.z);
		double far = back.length();
		Vec3 stop = far <= RIDE_SHORT ? from : there.add(back.scale(RIDE_SHORT / far));
		BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(stop));
		ground = Construction.standable(level, ground, 4);
		float yaw = (float)(Mth.atan2(there.z - stop.z, there.x - stop.x) * Mth.RAD_TO_DEG) - 90.0F;
		player.teleportTo(level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, java.util.Set.of(), yaw, 0.0F, false);
		if (TaleScenes.who(level, player, run, Tale.string(step, "ride_with", "")) instanceof net.minecraft.world.entity.Mob with) {
			BlockPos by = Construction.standable(level, ground.offset(1, 0, 1), 3);
			with.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, java.util.Set.of(), yaw, 0.0F, false);
		}
	}
}
