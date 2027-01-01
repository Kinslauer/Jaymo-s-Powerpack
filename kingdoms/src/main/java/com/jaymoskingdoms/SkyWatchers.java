package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * Those who sit up and watch the sky, and what each of them knows of what's in it (Andy's Sky-watchers picks, 2026-12-30;
 * {@code docs/Sky-Watchers-Plan.md}): "What have you seen up there?" under "Ask about the stars" ({@link StarFolk}).
 * <ul>
 * <li><b>A hermit</b> ({@link Hermits}) has the charts of whoever had the place before, and counts: there are always fewer. They write to
 * one another, the sky's of the light, the sea's of the tide, the oak's of the birds. They know how it has ended before, never why, and of a
 * stranger who came to supper.</li>
 * <li><b>A stargazer</b> ({@link StarFolk#STARGAZER}) has a glass and no charts: right about what's in the sky once it's there, and
 * often wrong before.</li>
 * <li><b>An observatory's cartographer</b> ({@link #SUMS}) has the figures: how long it has left.</li>
 * <li><b>A star-reader</b> is Powers' ({@code xenoform.StarReaders}): what's in the wreckage.</li>
 * </ul>
 * None of them has seen one of the people on those worlds, or knows who lets them go, or who stops them; only that somebody does. What the
 * townsfolk make of it all is {@link SkyTalk}'s.
 */
final class SkyWatchers {
	/** On a cartographer who has an observatory to go up to of a night ({@link HearthDays}). */
	static final String SUMS_TAG = "jaymoskingdoms_sky_sums";
	/** How many questions are put at once. */
	private static final int ASKS = 4;
	/** Lines of what's up there now, and of each answer. */
	static final int UP_LINES = 3, LINES = 2;
	private static final String K = "talk.jaymoskingdoms.watch.";

	/** Who's asked. */
	enum Who {
		HERMIT("charts", "ended", "stranger", "dark", "others", "helped", "own"),
		GAZER("hum", "laugh", "patrol", "helped"),
		SUMS("sums", "smudges", "ended", "glass");

		final List<String> questions;

		Who(String... questions) {
			this.questions = List.of(questions);
		}

		String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/**
	 * The sky as one of them has it: the fall there's most to say about (over us, else the soonest), whether two lights are drawing
	 * together before the next, whether one over us was lately stopped, whether it's a clear night, and what the humming star has hold of and
	 * for which day, whether the stargazers know where to write to the Patrol ({@link PatrolLetters}), and whether the towns believe them ({@link SkyBelief}).
	 */
	record Night(SkyWord.@Nullable Fall fall, boolean signs, boolean after, boolean clear, int @Nullable [] star, boolean patrol, boolean believed) {
		static Night of(ServerLevel level) {
			List<SkyWord.Fall> falls = SkyWord.falls(level.getServer());
			SkyWord.Fall fall = falls.stream().filter(SkyWord.Fall::home).findFirst().orElse(falls.isEmpty() ? null : falls.get(0));
			SkyTalk.Sky sky = SkyTalk.sky(level);
			return new Night(fall, SkyWord.signs(level.getServer()), sky != null && sky.after() && !sky.ended().equals("landed"),
				level.isDarkOutside() && !level.isRaining(), SkyWord.star(level.getServer()), PatrolLetters.known(level.getServer()), SkyBelief.believed(level.getServer()));
		}

		/** What's up there now (a key after who's asked): nothing, a sign of one, one over us or over another world, or that it's gone. */
		String up() {
			if (this.fall != null) {
				return this.fall.home() ? "up.home." + this.fall.near() : this.fall.stage() == 1 ? "up.world.far" : "up.world.near";
			}
			return this.signs ? "up.signs" : this.after ? "up.after" : "up.quiet";
		}

		/** Whether there's anything to {@code question} now. */
		boolean has(String question) {
			return switch (question) {
				case "dark" -> this.clear;
				case "hum" -> this.star != null;
				case "patrol" -> this.patrol;
				default -> true;
			};
		}
	}

	private SkyWatchers() {
	}

	/** Which of them {@code e} is, or null. */
	static @Nullable Who who(@Nullable Entity e) {
		if (e == null) {
			return null;
		}
		return Hermits.is(e) ? Who.HERMIT : e.entityTags().contains(StarFolk.STARGAZER) ? Who.GAZER : sums(e) ? Who.SUMS : null;
	}

	/** {@code e} is a cartographer with an observatory of their own. */
	static boolean sums(Entity e) {
		return e.entityTags().contains(SUMS_TAG) && e instanceof Villager v && v.getVillagerData().profession().is(VillagerProfession.CARTOGRAPHER);
	}

	/** {@code speaker} says what's up there now, and can be asked what they know of it. */
	static void open(ServerPlayer player, LivingEntity speaker) {
		Who who = who(speaker);
		if (who != null && player.level() instanceof ServerLevel level) {
			menu(player, speaker, who, up(who, Night.of(level), speaker.getRandom()), Set.of());
		}
	}

	private static void menu(ServerPlayer player, LivingEntity speaker, Who who, Component words, Set<String> asked) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Night night = Night.of(level);
		List<Menus.Choice> choices = new ArrayList<>();
		int kind = who == Who.HERMIT ? SkyLetters.untold(player, night.fall()) : -1;
		if (kind >= 0) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.saw"), p -> {
				SkyLetters.told(p, speaker);
				menu(p, speaker, who, Component.translatable(K + "hermit.saw." + kind + "." + speaker.getRandom().nextInt(LINES)), asked);
			}));
		}
		for (String q : who.questions) {
			if (choices.size() < ASKS && !asked.contains(q) && night.has(q)) {
				Set<String> next = new HashSet<>(asked);
				next.add(q);
				choices.add(Menus.Choice.of(question(q, night), p -> menu(p, speaker, who, answer(speaker, who, q, night), next)));
			}
		}
		choices.add(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
		}));
		Menus.ask(player, speaker, words, choices);
	}

	// ---- their words -----------------------------------------------------------------------------------------------------

	/** What {@code who} says is up there. */
	static Component up(Who who, Night night, RandomSource random) {
		String key = K + who.key() + "." + night.up() + "." + random.nextInt(UP_LINES);
		SkyWord.Fall fall = night.fall();
		if (fall == null) {
			return Component.translatable(key);
		}
		if (who != Who.SUMS) {
			return fall.home() ? Component.translatable(key) : Component.translatable(key, SkyWord.name(fall.target()));
		}
		return fall.home() ? Component.translatable(key, left(fall.left())) : Component.translatable(key, SkyWord.name(fall.target()), left(fall.left()));
	}

	/** {@code ticks} of play, as somebody who has done the sum says it. */
	static Component left(int ticks) {
		// (the first hour or so of the four days it takes is four days, near enough)
		int days = ticks > 4 * SkyWord.DAY - SkyWord.DAY / 8 ? 4 : Math.clamp(ticks / SkyWord.DAY, 0, 3);
		return Component.translatable(K + "left." + days);
	}

	private static Component question(String q, Night night) {
		return q.equals("hum") && night.star() != null ? Component.translatable(K + "q.hum", SkyWord.name(night.star()[0])) : Component.translatable(K + "q." + q);
	}

	/** What {@code speaker} answers to {@code q}. */
	private static Component answer(LivingEntity speaker, Who who, String q, Night night) {
		int n = speaker.getRandom().nextInt(LINES);
		String key = K + (q.equals("laugh") && night.believed() ? "gazer.believed" : key(who, q, Hermits.story(speaker))) + "." + n;
		if (q.equals("hum") && night.star() != null) {
			int day = night.star()[1];
			return Component.translatable(key, SkyWord.name(night.star()[0]), day == 1 ? Component.translatable(K + "night") : Component.translatable(K + "nights", day));
		}
		int[][] smudges = q.equals("smudges") ? SkyWord.smudges() : new int[0][];
		if (smudges.length > 0) {
			int[] one = smudges[speaker.getRandom().nextInt(smudges.length)];
			return Component.translatable(key, Component.translatable(K + "way." + one[0]), Component.translatable(K + "rise." + (one[1] + 1)));
		}
		return Component.translatable(key);
	}

	/** The key (after {@link #K}, without its number) of the answer to {@code q}: a hermit's charts and letters are of where they live ({@code story}, {@link Hermits#story}). */
	static String key(Who who, String q, String story) {
		boolean by = who == Who.HERMIT && (q.equals("charts") || q.equals("others"));
		return who.key() + "." + q + (by ? story.startsWith("sea_") ? ".sea" : story.startsWith("oak_") ? ".oak" : ".sky" : "");
	}
}
