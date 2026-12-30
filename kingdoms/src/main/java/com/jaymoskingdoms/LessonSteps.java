package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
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
 *
 * <p>While it's open the lesson box shows that one thing and nothing else, with its key (Andy's pick, 2026-12-30: "only the
 * one current thing to do"), not the whole lesson it's part of.
 */
final class LessonSteps {
	private static final String SHARE = "jaymos:lesson", HEARD = "jaymos:lesson_heard";
	/** What's kept on the run while a lesson's open: how many times it's been done, and for how long it's been open (seconds). */
	private static final String DONE = "learned", OPEN = "lesson_open";
	/** What's kept on the run: the count the box last showed. How often the box is shown again regardless (seconds). */
	private static final String CARDED = "lesson_carded";
	private static final int CARD_EVERY = 15;
	/** How long a lesson waits for you unless it says (seconds). */
	static final int WAIT = 180;
	/** Nobody eats on a full stomach: the eating lesson leaves you at most this full (of 20). */
	private static final int PECKISH = 14;
	/** The one teaching begins the drill with you this near (blocks), and with this share of your health left. */
	private static final double NEAR = 7.0;
	private static final float FIT = 0.5F;

	/** The keys a lesson step's words name, as Powers' lesson box gives them ({@code client/hud/LessonBox}). */
	private static final Map<String, List<String>> KEYS = Map.of(
		"fight.guard", List.of("key.jaymospowers.guard"),
		"fight.dodge", List.of("key.jaymospowers.dodge"),
		"bind.win", List.of("key.attack"),
		"hurt.look", List.of("key.inventory"),
		"hurt.bind", List.of("key.use"),
		"down.rise", List.of("key.sneak"),
		"talk.talk", List.of("key.use"),
		"talk.greet", List.of("key.jaymospowers.lock_on"),
		"power.first", List.of("key.jaymospowers.ability_1"),
		"power.menu", List.of("key.jaymospowers.menu"));

	private LessonSteps() {
	}

	/** The lesson box shows {@code lesson}'s one step ({@code fight.parry}), {@code done} of {@code need} times. */
	private static void card(ServerPlayer player, String lesson, int done, int need) {
		int dot = lesson.indexOf('.');
		Object[] keys = KEYS.getOrDefault(lesson, List.of()).stream().map(Component::keybind).toArray();
		DrillBridge.card(player, Component.translatable("lesson.jaymospowers." + (dot < 0 ? lesson : lesson.substring(0, dot))),
			Component.translatable("lesson.jaymospowers." + lesson, keys), done, need);
	}

	/** The lesson box goes back to what it had. */
	private static void uncard(ServerPlayer player) {
		DrillBridge.card(player, Component.empty(), Component.empty(), 0, 0);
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
		int count = Tales.parse(run.scratch.getOrDefault(DONE, "0"), 0), need = Tale.number(step, "count", 1);
		if (seconds == 0 && lesson.equals("live.eat") && player.getFoodData().getFoodLevel() > PECKISH) {
			player.getFoodData().setFoodLevel(PECKISH);
		}
		if (known(lesson) && (seconds % CARD_EVERY == 0 || !Integer.toString(count).equals(run.scratch.get(CARDED)))) {
			// (the box beside the goal: this one thing and its key; again now and then, for a game that's joined since)
			card(player, lesson, Math.min(count, need), need);
			run.scratch.put(CARDED, Integer.toString(count));
		}
		run.scratch.put(OPEN, Integer.toString(seconds + 1));
		LivingEntity who = step.has("who") ? Tales.entity(level, Tales.uuid(run.cast.get(Tale.string(step, "who", "")))) : null;
		boolean done = count >= need;
		if (done || !known(lesson) || seconds >= Tale.number(step, "wait", WAIT)) {
			if (who instanceof Mob mob && !drills(run, step)) {
				TrainingPartners.taught(level, player, mob);
			}
			uncard(player);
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
