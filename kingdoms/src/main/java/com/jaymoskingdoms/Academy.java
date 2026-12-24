package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Ernmore's school of magic, by Andy's picks of 2026-12-24: "enrol; one lesson a day makes the magic you already have stronger, up
 * to a limit; three tests make you a full mage of the school".
 * <ul>
 * <li><b>Lessons</b>: one a day from any of its {@value #TEACHERS} teachers, {@value #PER_TEST} before each test, {@link #LESSON}
 * more to the force of every spell you cast ({@link #power}, from {@link Arcana#cast} and {@link ElementArts#cast}).</li>
 * <li><b>The tests</b>: {@value #ASKED} questions answered rightly; {@value #SHOWN} different spells cast in the school's walls;
 * and a fair bout with the head of the school ({@link Duels}). One failed may be tried again the next day.</li>
 * <li><b>A full mage</b> casts with {@link #MAGE} more again, and has a wand of the school's.</li>
 * </ul>
 * Whoever has stood in Ernmore can tell others the way ({@link FarPlaces}). Kept on the player ({@link #STUDY}).
 */
final class Academy {
	static final int TEACHERS = 4, PER_TEST = 5, TESTS = 3, LESSONS = PER_TEST * TESTS;
	/** What a lesson, and the school's mantle, add to a spell's force. */
	static final float LESSON = 0.02F, MAGE = 0.1F;
	static final int ASKED = 3, QUESTIONS = 8, ANSWERS = 3, SHOWN = 3;
	/** The head of the school in the last test: health, blow, time between blows (ticks). */
	private static final double HEAD_HEALTH = 120.0;
	private static final float HEAD_HARM = 7.0F;
	private static final int HEAD_PACE = 21, NAME = 150;
	private static final String HEAD = "academy_head", TEACHER = "academy_teacher";
	private static final int LINES = 3, LESSON_LINES = 8;

	/** A student's work: lessons had, the day of the last one, tests passed, the day of the last one failed, and spells shown for the second. */
	record Study(int lessons, long lastDay, int tests, long failed, List<String> shown) {
		static final Study NEW = new Study(0, -1L, 0, -1L, List.of());
		static final Codec<Study> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("lessons").forGetter(Study::lessons),
			Codec.LONG.fieldOf("last_day").forGetter(Study::lastDay),
			Codec.INT.fieldOf("tests").forGetter(Study::tests),
			Codec.LONG.optionalFieldOf("failed", -1L).forGetter(Study::failed),
			Codec.STRING.listOf().optionalFieldOf("shown", List.of()).forGetter(Study::shown)).apply(i, Study::new));

		boolean mage() {
			return this.tests >= TESTS;
		}

		/** Enough lessons for the next test. */
		boolean ready() {
			return !this.mage() && this.lessons >= (this.tests + 1) * PER_TEST;
		}
	}

	/** On a player who is enrolled. */
	static final AttachmentType<Study> STUDY = AttachmentRegistry.create(JaymosKingdoms.id("ernmore_study"), builder -> builder.persistent(Study.CODEC).copyOnDeath());

	private Academy() {
	}

	static void register() {
		FarFolk.role(HEAD, Academy::talk);
		FarFolk.role(TEACHER, Academy::talk);
		ServerTickEvents.END_SERVER_TICK.register(Academy::tick);
	}

	/** (from {@link FarRealms#settled}) The school opens in {@code f}'s halls. */
	static void open(ServerLevel level, Faction f) {
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		BlockPos hall = keep == null ? f.seat() : keep.hall();
		for (int i = 0; i < TEACHERS; i++) {
			Villager v = FarFolk.person(level, hall.offset(i % 2 * 4 - 2, 0, i / 2 * 4 - 2), 8, i == 0 ? HEAD : TEACHER, VillagerProfession.LIBRARIAN, i % 2 == 1);
			if (v != null && i == 0) {
				AttributeInstance health = v.getAttribute(Attributes.MAX_HEALTH);
				if (health != null) {
					health.setBaseValue(HEAD_HEALTH);
					v.setHealth(v.getMaxHealth());
				}
			}
		}
	}

	/** Whoever stands within Ernmore's walls knows where it is from then on. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 != 71) {
			return;
		}
		for (ServerPlayer p : server.overworld().players()) {
			if (!p.isSpectator() && within(server, p)) {
				FarPlaces.learn(p, FarRealms.ERNMORE);
			}
		}
	}

	private static boolean within(MinecraftServer server, LivingEntity e) {
		if (e.level() != server.overworld()) {
			return false;
		}
		Faction f = Factions.at(server, server.overworld(), e.blockPosition());
		return FarRealms.is(server, f, FarRealms.ERNMORE) && CastleCourts.of(server, f).inside(e);
	}

	static Study study(Player p) {
		return p.getAttachedOrElse(STUDY, Study.NEW);
	}

	/** How much harder {@code p}'s spells land for what they have learned there. */
	static float power(Player p) {
		Study s = p.getAttached(STUDY);
		return s == null ? 1.0F : 1.0F + LESSON * s.lessons() + (s.mage() ? MAGE : 0.0F);
	}

	// ---- the talk ------------------------------------------------------------------------------------------------------

	private static void talk(ServerLevel level, ServerPlayer p, Villager who, String role) {
		long today = Production.day(level.getServer());
		if (!p.hasAttached(STUDY)) {
			FarFolk.ask(p, who, line(level, "academy.welcome", LINES), List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.academy.enrol"), q -> {
				q.setAttached(STUDY, Study.NEW);
				FarFolk.say(level, who, q, "academy.enrolled", LINES);
			})));
			return;
		}
		Study s = study(p);
		if (s.mage()) {
			FarFolk.say(level, who, p, "academy.mage", LINES);
			return;
		}
		if (s.ready()) {
			if (s.tests() == 1 && s.shown().size() >= SHOWN) {
				passed(level, p, who);
			} else if (s.failed() == today) {
				FarFolk.say(level, who, p, "academy.tomorrow", LINES);
			} else if (s.tests() == 1 && !s.shown().isEmpty()) {
				Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.academy.shown", s.shown().size(), SHOWN), Speech.WHITE);
			} else {
				FarFolk.ask(p, who, Component.translatable("talk.jaymoskingdoms.academy.test." + s.tests()),
					List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.academy.test"), q -> test(level, q, who))));
			}
			return;
		}
		boolean had = s.lastDay() == today;
		FarFolk.ask(p, who, had ? line(level, "academy.had", LINES) : line(level, "academy.greet", LINES),
			List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.academy.lesson", s.lessons() + 1, LESSONS), !had, q -> lesson(level, q, who))));
	}

	private static Component line(ServerLevel level, String key, int lines) {
		return Component.translatable("talk.jaymoskingdoms." + key + "." + level.getRandom().nextInt(lines));
	}

	/** Today's lesson; false if there is none to be had. */
	static boolean lesson(ServerLevel level, ServerPlayer p, LivingEntity who) {
		Study s = study(p);
		long today = Production.day(level.getServer());
		if (!p.hasAttached(STUDY) || s.mage() || s.ready() || s.lastDay() == today) {
			return false;
		}
		p.setAttached(STUDY, new Study(s.lessons() + 1, today, s.tests(), s.failed(), s.shown()));
		FarFolk.say(level, who, p, "academy.lesson", LESSON_LINES);
		return true;
	}

	// ---- the tests -----------------------------------------------------------------------------------------------------

	private static void test(ServerLevel level, ServerPlayer p, Villager who) {
		Study s = study(p);
		if (!s.ready()) {
			return;
		}
		switch (s.tests()) {
			case 0 -> {
				List<Integer> questions = new ArrayList<>();
				for (int i = 0; i < QUESTIONS; i++) {
					questions.add(i);
				}
				Collections.shuffle(questions, new Random(level.getRandom().nextLong()));
				question(level, p, who, questions.subList(0, ASKED), 0);
			}
			case 1 -> FarFolk.say(level, who, p, "academy.show", LINES);
			default -> {
				Villager head = FarFolk.near(level, p, HEAD, 48.0).stream().findFirst().orElse(null);
				if (head == null) {
					FarFolk.say(level, who, p, "academy.no_head", 1);
				} else if (!Duels.bout(level, p, head, HEAD_HARM, HEAD_PACE, outcome -> {
					if (outcome != Duels.Outcome.OFF) {
						head.setHealth(head.getMaxHealth());
						if (outcome == Duels.Outcome.WON) {
							passed(level, p, head);
						} else {
							failed(level, p, head);
						}
					}
				})) {
					FarFolk.say(level, head, p, "school.hurt", LINES);
				}
			}
		}
	}

	/** The {@code at}th of {@code questions}: answer 0 of each is the right one, wherever it is put on the card. */
	private static void question(ServerLevel level, ServerPlayer p, Villager who, List<Integer> questions, int at) {
		int n = questions.get(at);
		List<Integer> order = new ArrayList<>(List.of(0, 1, 2));
		Collections.shuffle(order, new Random(level.getRandom().nextLong()));
		List<Menus.Choice> choices = new ArrayList<>();
		for (int a : order) {
			choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.academy.q." + n + "." + a), q -> {
				if (a != 0) {
					failed(level, q, who);
				} else if (at + 1 < questions.size()) {
					question(level, q, who, questions, at + 1);
				} else {
					passed(level, q, who);
				}
			}));
		}
		Menus.askNow(p, who, Component.translatable("talk.jaymoskingdoms.academy.q." + n), List.of(), choices);
	}

	/** (from {@link Arcana#cast}, a spell gone off) One more shown, if {@code player} is at their second test in the school. */
	static void cast(Player player, String spell) {
		if (!(player instanceof ServerPlayer p) || !p.hasAttached(STUDY)) {
			return;
		}
		Study s = study(p);
		if (s.tests() == 1 && s.ready() && s.shown().size() < SHOWN && !s.shown().contains(spell) && within(p.level().getServer(), p)) {
			List<String> shown = new ArrayList<>(s.shown());
			shown.add(spell);
			p.setAttached(STUDY, new Study(s.lessons(), s.lastDay(), s.tests(), s.failed(), List.copyOf(shown)));
			List<Villager> by = new ArrayList<>(FarFolk.near(p.level(), p, TEACHER, 32.0));
			by.addAll(FarFolk.near(p.level(), p, HEAD, 32.0));
			if (!by.isEmpty()) {
				if (shown.size() >= SHOWN) {
					passed(p.level(), p, by.getFirst());
				} else {
					Speech.sayTo(p.level(), by.getFirst(), p, Component.translatable("talk.jaymoskingdoms.academy.shown", shown.size(), SHOWN), Speech.WHITE);
				}
			}
		}
	}

	private static void failed(ServerLevel level, ServerPlayer p, LivingEntity who) {
		Study s = study(p);
		p.setAttached(STUDY, new Study(s.lessons(), s.lastDay(), s.tests(), Production.day(level.getServer()), s.shown()));
		FarFolk.say(level, who, p, "academy.failed", LINES);
	}

	static void passed(ServerLevel level, ServerPlayer p, LivingEntity who) {
		Study s = study(p);
		if (!s.ready()) {
			return;
		}
		Study next = new Study(s.lessons(), s.lastDay(), s.tests() + 1, -1L, List.of());
		p.setAttached(STUDY, next);
		if (!next.mage()) {
			FarFolk.say(level, who, p, "academy.passed", LINES);
			return;
		}
		FarFolk.say(level, who, p, "academy.mantle", LINES);
		BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id("diamond_wand")).ifPresent(wand -> Money.give(p, new ItemStack(wand)));
		Faction f = Factions.at(level.getServer(), level, who.blockPosition());
		if (f != null) {
			Reputation.change(p, f, NAME);
		}
		Post.report(p.getUUID(), Component.translatable("message.jaymoskingdoms.academy.mage").withStyle(ChatFormatting.LIGHT_PURPLE));
	}
}
