package com.jaymoskingdoms.player.training;

import com.google.gson.JsonObject;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.StoryScenes;
import com.jaymoskingdoms.Tale;
import com.jaymoskingdoms.TaleCutscenes;
import com.jaymoskingdoms.TaleScenes;
import com.jaymoskingdoms.Tales;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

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
 *
 * <p>The one teaching keeps an eye on how it goes (Andy's pick, 2026-12-30: "Miss a parry three times and she shows it on a
 * straw man and comes slower. Get it first try and she says so and moves on quicker"): a blow of theirs that lands on you, or
 * a parry you only blocked, is a miss ({@link #missed}). {@link #SHOW_AFTER} of them and the step's {@code "show"} scene plays
 * (a cutscene step's fields: {@code play}, {@code at}, {@code toward}, {@code cast}), after which they come slower
 * ({@link TrainingPartners#slow}). Done with no miss, they say the step's {@code "praise"}, and the next lesson asks for its
 * thing once. How a lesson ended is kept for the way on: {@code lesson=done} or {@code lesson=waited}.
 *
 * <p>Some lessons the server only sees by looking ({@link #looked}): standing down, carrying a body, something cooked in your
 * pack, a fire put out.
 */
public final class LessonSteps {
	private static final String SHARE = "jaymos:lesson", HEARD = "jaymos:lesson_heard";
	/** What's kept on the run while a lesson's open: how many times it's been done, and for how long it's been open (seconds). */
	private static final String DONE = "learned", OPEN = "lesson_open";
	/** What's kept on the run: the count the box last showed. How often the box is shown again regardless (seconds). */
	private static final String CARDED = "lesson_carded";
	/** Kept on the run while a lesson's open: misses, whether the showing's been played, and what was had when it opened. */
	private static final String MISSED = "lesson_missed", SHOWN = "lesson_shown", HAD = "lesson_had";
	/** Kept on the run: the last lesson went at the first try, so the next asks once. How the last ended ({@code lesson=...}). */
	static final String QUICK = "lesson_quick", ENDED = "lesson";
	/** Misses before the one teaching stops to show it. */
	static final int SHOW_AFTER = 3;
	/** A fire is out with none of it left this near its place (blocks). */
	private static final int FIRE_NEAR = 6;
	private static final int CARD_EVERY = 15;
	/** How long a lesson waits for you unless it says (seconds). */
	static final int WAIT = 180;
	/** Nobody eats on a full stomach: the eating lesson leaves you at most this full (of 20). */
	private static final int PECKISH = 14;
	/** The one teaching begins the drill with you this near (blocks), and with this share of your health left. */
	private static final double NEAR = 7.0;
	private static final float FIT = 0.5F;

	/** The keys a lesson step's words name, as Powers' lesson box gives them ({@code client/hud/LessonBox}). */
	private static final Map<String, List<String>> KEYS = Map.ofEntries(
		Map.entry("fight.guard", List.of("key.jaymospowers.guard")),
		Map.entry("fight.dodge", List.of("key.jaymospowers.dodge")),
		Map.entry("bind.win", List.of("key.attack")),
		Map.entry("hurt.look", List.of("key.inventory")),
		Map.entry("hurt.bind", List.of("key.use")),
		Map.entry("down.rise", List.of("key.sneak")),
		Map.entry("talk.talk", List.of("key.use")),
		Map.entry("talk.greet", List.of("key.jaymospowers.lock_on")),
		Map.entry("power.first", List.of("key.jaymospowers.ability_1")),
		Map.entry("power.menu", List.of("key.jaymospowers.menu")),
		Map.entry("ready.on", List.of("key.jaymospowers.toolbelt")),
		Map.entry("ready.off", List.of("key.jaymospowers.toolbelt")),
		Map.entry("ready.holster", List.of("key.jaymospowers.toolbelt")),
		Map.entry("close.grab", List.of("key.jaymospowers.guard", "key.attack")),
		Map.entry("close.kick", List.of("key.jaymospowers.guard", "key.use")),
		Map.entry("body.carry", List.of("key.use")),
		Map.entry("hail.wheel", List.of("key.jaymospowers.lock_on")));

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
	public static void init() {
		FabricLoader.getInstance().getObjectShare().whenAvailable(HEARD, (key, value) -> {
			if (value instanceof List<?> listeners) {
				((List<BiConsumer<ServerPlayer, String>>)listeners).add(LessonSteps::heard);
			}
		});
	}

	/** {@code player} did {@code step}, or ran into what a lesson is about (its name alone). */
	@SuppressWarnings("unchecked")
	public static void did(ServerPlayer player, String step) {
		if (FabricLoader.getInstance().getObjectShare().get(SHARE) instanceof BiConsumer<?, ?> lessons) {
			((BiConsumer<ServerPlayer, String>)lessons).accept(player, step);
		}
	}

	/** Whether what {@code lesson} asks for can be done at all with the mods there are. */
	private static boolean known(String lesson) {
		FabricLoader mods = FabricLoader.getInstance();
		return mods.isModLoaded("jaymospowers") && (!lesson.startsWith("live.") && !lesson.startsWith("cook.") || mods.isModLoaded("jaymoskitchen"));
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

	/**
	 * (TrainingPartners: a blow on {@code player} from {@code from}, or a parry of theirs only blocked) A miss at any lesson of
	 * {@code player}'s that {@code from} is teaching.
	 */
	static void missed(ServerPlayer player, LivingEntity from) {
		for (Tales.Run run : Tales.state(player).runs) {
			Tale tale = Tale.get(run.tale);
			JsonObject open = tale == null ? null : tale.step(run.step);
			if (open != null && "lesson".equals(Tale.string(open, "do", "")) && open.has("who") && Tales.is(run, Tale.string(open, "who", ""), from)) {
				run.scratch.merge(MISSED, "1", (had, one) -> Integer.toString(Tales.parse(had, 0) + 1));
			}
		}
	}

	/** ({@link TrainingPartners}) A parry asked for and only blocked: a miss at the parry lesson. */
	static void blocked(ServerPlayer player, LivingEntity from) {
		for (Tales.Run run : Tales.state(player).runs) {
			Tale tale = Tale.get(run.tale);
			JsonObject open = tale == null ? null : tale.step(run.step);
			if (open != null && "fight.parry".equals(Tale.string(open, "lesson", "")) && "lesson".equals(Tale.string(open, "do", ""))) {
				missed(player, from);
				return;
			}
		}
	}

	/**
	 * The lessons the server sees by looking, once a second: how many of {@code lesson}'s thing there are now, against
	 * {@code had} when it opened ({@code -1} the first time). Null for a lesson that's told ({@link #heard}).
	 */
	private static @Nullable Integer looked(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject step, String lesson) {
		return switch (lesson) {
			// (combat mode put off by your own hand, or a weapon put away with Tab's bare hands: Powers' standing down)
			case "ready.holster" -> PowersCompat.standingDown(player) ? 1 : 0;
			// (a body in your arms or dragged: Powers' for the downed, Kitchen's for the dead)
			case "body.carry" -> PowersCompat.carrying(player) || !level.getEntities(player, player.getBoundingBox().inflate(4.0),
				e -> KitchenCompat.carrier(e) == player || KitchenCompat.dragger(e) == player).isEmpty() ? 1 : 0;
			// (more cooked food in the pack than there was)
			case "cook.cook" -> cooked(player);
			// (no fire left round the place the step is at)
			case "fire.out" -> fires(level, Tales.place(level, run, Tale.get(run.tale), Tale.string(step, "at", ""))) == 0 ? 1 : 0;
			default -> null;
		};
	}

	/** How much cooked food {@code player} carries (anything whose id says it's cooked, or roasted). */
	private static int cooked(ServerPlayer player) {
		int n = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
			if (!stack.isEmpty() && (id.startsWith("cooked_") || id.startsWith("roasted_") || id.equals("baked_potato"))) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** Fire blocks within {@link #FIRE_NEAR} of {@code at}. */
	static int fires(ServerLevel level, @Nullable BlockPos at) {
		if (at == null) {
			return 0;
		}
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FIRE_NEAR, -2, -FIRE_NEAR), at.offset(FIRE_NEAR, 4, FIRE_NEAR))) {
			if (level.getBlockState(p).is(BlockTags.FIRE)) {
				n++;
			}
		}
		return n;
	}

	/** A tale's lesson, watched once a second. */
	public static void watch(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject step) {
		if (StoryScenes.playing(player)) {
			// (being shown it on the straw man: the lesson waits)
			return;
		}
		String lesson = Tale.string(step, "lesson", "");
		int seconds = Tales.parse(run.scratch.getOrDefault(OPEN, "0"), 0);
		int need = Tale.number(step, "count", 1);
		if (run.vars.containsKey(QUICK) && step.has("who")) {
			// (the last went at the first try: once is enough)
			need = 1;
		}
		Integer now = looked(level, player, run, step, lesson);
		if (now != null) {
			int had = Tales.parse(run.scratch.computeIfAbsent(HAD, k -> Integer.toString(lesson.equals("cook.cook") ? now : 0)), 0);
			if (seconds > 0 && now > had) {
				run.scratch.put(DONE, Integer.toString(Math.max(Tales.parse(run.scratch.getOrDefault(DONE, "0"), 0), lesson.equals("cook.cook") ? need : now - had)));
			}
		}
		int count = Tales.parse(run.scratch.getOrDefault(DONE, "0"), 0);
		int misses = Tales.parse(run.scratch.getOrDefault(MISSED, "0"), 0);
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
			if (done && misses == 0 && who != null) {
				// (first try: they say so, and the next lesson asks for its thing once)
				List<String> praise = Tale.strings(step.get("praise"));
				if (!praise.isEmpty()) {
					Speech.tell(level, who, player, Tales.text(player, run, praise.get(player.getRandom().nextInt(praise.size()))), Speech.WHITE);
				}
				run.vars.put(QUICK, "1");
			} else {
				run.vars.remove(QUICK);
			}
			run.vars.put(ENDED, done ? "done" : "waited");
			uncard(player);
			Tales.go(player, run, step.get("then"), null);
			return;
		}
		if (misses >= SHOW_AFTER && step.has("show") && !run.scratch.containsKey(SHOWN) && who instanceof Mob mob) {
			run.scratch.put(SHOWN, "1");
			show(level, player, run, step, mob);
			return;
		}
		if (who instanceof Mob mob && mob.distanceTo(player) <= NEAR && player.getHealth() >= player.getMaxHealth() * FIT) {
			TrainingPartners.teach(level, player, mob);
		}
	}

	/**
	 * Three misses: the drill stops, the step's {@code "show"} plays (the one teaching does it on the straw man), and they come
	 * slower after it.
	 */
	private static void show(ServerLevel level, ServerPlayer player, Tales.Run run, JsonObject step, Mob teacher) {
		Tale tale = Tale.get(run.tale);
		JsonObject show = Tale.object(step, "show");
		TaleCutscenes.Stage stage = tale == null ? null : TaleCutscenes.stage(level, player, run, tale, show);
		if (stage == null) {
			TrainingPartners.slow(player, teacher);
			return;
		}
		TrainingPartners.taught(level, player, teacher);
		Map<String, LivingEntity> cast = new LinkedHashMap<>();
		JsonObject roles = Tale.object(show, "cast");
		for (String role : roles.keySet()) {
			if (TaleScenes.who(level, player, run, Tale.string(roles, role, "")) instanceof LivingEntity who && who.isAlive()) {
				cast.put(role, who);
			}
		}
		boolean began = StoryScenes.play(List.of(player), Tale.string(show, "play", ""), stage.middle(), stage.yaw(), cast,
			(p, result, finished) -> {
				// (back to it, slower: the drill begins again when they're near, as it does at first)
				if (p.level() instanceof ServerLevel here) {
					TrainingPartners.teach(here, p, teacher);
					TrainingPartners.slow(p, teacher);
				}
			});
		if (!began) {
			TrainingPartners.slow(player, teacher);
		}
	}

	/** Whether the step after {@code step} is a lesson with the same teacher: they keep at it, with no standing down between. */
	private static boolean drills(Tales.Run run, JsonObject step) {
		Tale tale = Tale.get(run.tale);
		JsonObject next = tale == null || !step.has("then") || !step.get("then").isJsonPrimitive() ? null : tale.step(step.get("then").getAsString());
		return next != null && "lesson".equals(Tale.string(next, "do", "")) && Tale.string(next, "who", "").equals(Tale.string(step, "who", ""));
	}
}
