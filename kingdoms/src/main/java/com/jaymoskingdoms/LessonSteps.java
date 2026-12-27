package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Kingdoms' part of Jaymo's Powers' small lessons (Andy's picks, 2026-12-27: greeting people and learning names among what's
 * taught first): talking to someone, greeting them and hearing their name each tick a line. Told through Fabric Loader's
 * object share, so without Powers it's nothing.
 *
 * <p>And a tale's step that is a lesson ({@code "do": "lesson"}, the guided first hour's: "Id also like a guided first hour
 * start as another option in the second thought window"): {@code "lesson"} names the thing to do ({@code fight.parry}),
 * {@code "count"} how many times, {@code "who"} someone of the tale's who drills you in it meanwhile
 * ({@link TrainingPartners#teach}). It goes on when that's done, or once {@code "wait"} seconds have gone by, so nobody is
 * stuck in a lesson they can't do.
 */
final class LessonSteps {
	private static final String SHARE = "jaymos:lesson", HEARD = "jaymos:lesson_heard";
	/** What's kept on the run while a lesson's open: how many times it's been done, and for how long it's been open (seconds). */
	private static final String DONE = "learned", OPEN = "lesson_open";
	/** How long a lesson waits for you unless it says (seconds). */
	static final int WAIT = 180;
	/** Nobody eats on a full stomach: the eating lesson leaves you at most this full (of 20). */
	private static final int PECKISH = 14;
	/** The one teaching begins the drill with you this near (blocks), and with this share of your health left. */
	private static final double NEAR = 7.0;
	private static final float FIT = 0.5F;

	private LessonSteps() {
	}

	@SuppressWarnings("unchecked")
	static void init() {
		FabricLoader.getInstance().getObjectShare().whenAvailable(HEARD, (key, value) -> {
			if (value instanceof List<?> listeners) {
				((List<BiConsumer<ServerPlayer, String>>)listeners).add(LessonSteps::heard);
			}
		});
	}

	/** {@code player} did {@code step}, or ran into what a lesson is about (its name alone). */
	@SuppressWarnings("unchecked")
	static void did(ServerPlayer player, String step) {
		if (FabricLoader.getInstance().getObjectShare().get(SHARE) instanceof BiConsumer<?, ?> lessons) {
			((BiConsumer<ServerPlayer, String>)lessons).accept(player, step);
		}
	}

	/** Whether what {@code lesson} asks for can be done at all with the mods there are. */
	private static boolean known(String lesson) {
		FabricLoader mods = FabricLoader.getInstance();
		return mods.isModLoaded("jaymospowers") && (!lesson.startsWith("live.") || mods.isModLoaded("jaymoskitchen"));
	}

	/** Powers says {@code player} did {@code step}: counted for a tale's lesson that asks for it (the tale goes on in its own time). */
	private static void heard(ServerPlayer player, String step) {
		for (Tales.Run run : Tales.state(player).runs) {
			Tale tale = Tale.get(run.tale);
			JsonObject open = tale == null ? null : tale.step(run.step);
			if (open != null && run.taken && "lesson".equals(Tale.string(open, "do", "")) && step.equals(Tale.string(open, "lesson", ""))) {
				run.scratch.merge(DONE, "1", (had, one) -> Integer.toString(Tales.parse(had, 0) + 1));
			}
		}
	}

	/** A tale's lesson, watched once a second. */
	static void watch(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject step) {
		String lesson = Tale.string(step, "lesson", "");
		int seconds = Tales.parse(run.scratch.getOrDefault(OPEN, "0"), 0);
		if (seconds == 0) {
			// (the lesson's own box comes up beside the goal, with the keys to press)
			did(player, lesson.contains(".") ? lesson.substring(0, lesson.indexOf('.')) : lesson);
			if (lesson.equals("live.eat") && player.getFoodData().getFoodLevel() > PECKISH) {
				player.getFoodData().setFoodLevel(PECKISH);
			}
		}
		run.scratch.put(OPEN, Integer.toString(seconds + 1));
		LivingEntity who = step.has("who") ? Tales.entity(level, Tales.uuid(run.cast.get(Tale.string(step, "who", "")))) : null;
		boolean done = Tales.parse(run.scratch.getOrDefault(DONE, "0"), 0) >= Tale.number(step, "count", 1);
		if (done || !known(lesson) || seconds >= Tale.number(step, "wait", WAIT)) {
			if (who instanceof Mob mob && !drills(run, step)) {
				TrainingPartners.taught(level, player, mob);
			}
			Tales.go(player, run, step.get("then"), null);
			return;
		}
		if (who instanceof Mob mob && mob.distanceTo(player) <= NEAR && player.getHealth() >= player.getMaxHealth() * FIT) {
			TrainingPartners.teach(level, player, mob);
		}
	}

	/** Whether the step after {@code step} is a lesson with the same teacher: they keep at it, with no standing down between. */
	private static boolean drills(Tales.Run run, JsonObject step) {
		Tale tale = Tale.get(run.tale);
		JsonObject next = tale == null || !step.has("then") || !step.get("then").isJsonPrimitive() ? null : tale.step(step.get("then").getAsString());
		return next != null && "lesson".equals(Tale.string(next, "do", "")) && Tale.string(next, "who", "").equals(Tale.string(step, "who", ""));
	}
}
