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
 */
final class TaleCutscenes {
	/** How near the place it begins (blocks), if the step doesn't say; how near another of the party must be to be in it. */
	static final int NEAR = 8;
	static final double TOGETHER = 32.0;
	/** Tried again after this long when it couldn't begin, or was broken off (ticks). */
	static final int AGAIN = 100;

	/** Run → when it may next be tried (game time). */
	private static final Map<String, Long> WAIT = new HashMap<>();

	private TaleCutscenes() {
	}

	static void watch(ServerLevel level, ServerPlayer player, Tales.Run run, Tale tale, JsonObject step) {
		long now = level.getGameTime();
		Long wait = WAIT.get(run.instance);
		if (wait != null && now < wait && wait - now <= AGAIN || !StoryScenes.fit(player) || Crowd.fighting(player) || Menus.asking(player)) {
			return;
		}
		String at = Tale.pickString(step, "at", Tales.facts(player, run), "");
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot()), middle = player.position().add(ahead.scale(2.0));
		float yaw = player.getYRot();
		if (!at.isEmpty()) {
			BlockPos place = Tales.place(level, run, tale, at);
			middle = Vec3.atBottomCenterOf(place);
			double x = middle.x - player.getX(), z = middle.z - player.getZ();
			if (Math.sqrt(x * x + z * z) > Tale.number(step, "near", NEAR)) {
				return;
			}
			if (x * x + z * z > 1.0) {
				yaw = (float)(Mth.atan2(z, x) * Mth.RAD_TO_DEG) - 90.0F;
			}
		}
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		JsonObject roles = Tale.object(step, "cast");
		for (String role : roles.keySet()) {
			if (TaleScenes.who(level, player, run, Tale.string(roles, role, "")) instanceof LivingEntity who) {
				cast.put(role, who);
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
				Tales.go(who, live, step.get("then"), null);
			}
		});
	}
}
