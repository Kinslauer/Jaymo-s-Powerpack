package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-07): "There should be three, friendly neutral and confrontational introduction. you would confront
 * whatever they last said with the confrontation". The stranger's wheel ({@code client/TalkFirst}) has three ways to
 * meet someone instead of one, and each one changes what happens:
 * <ul>
 * <li><b>Friendly</b> ({@link #WARM}): you open warmly. They warm to you first ({@link #WARM_HEARTS} of MCA's hearts and a
 * kind word remembered, once a day each), so a warm hello can be what wins over someone still wary of you. Then they're
 * asked their name ({@link Introductions#askName}), or offered your hand if you share no tongue.</li>
 * <li><b>Neutral</b> ({@link Introductions#INTRODUCE}): the plain introduction, as before.</li>
 * <li><b>Confront</b> ({@link #CONFRONT}): you take up the last thing they said in your hearing ({@link LastWords}). How
 * it goes depends on what that was and who they are:
 * <ul>
 * <li>A dig at you ({@link LastWords.Heard#slight}), like a purist's jeer: the timid, kindhearted, cheerful, devout and
 * gloomy {@linkplain #backsDown back down}, own up and give their name; the brave, dutiful and greedy {@linkplain #ownsIt
 * stand by it} and give their name to go with it; the proud, spiteful, hotheaded and suspicious double down: no name,
 * hearts lost, and the talk ends.</li>
 * <li>A remark on you that wasn't a dig, or something that wasn't about you at all: you've picked a fight over nothing. They answer
 * that (quoting their own words back), you lose hearts, and they remember you as rude.</li>
 * <li>Nothing said: an unprovoked challenge, which costs more.</li>
 * <li>Andy (2026-12-09): "the villagers that back down like this when confronted should change their tune and give you what you
 * ask. the brash or hotheaded or similarly tempered ones, will stand on it and refuse to give you the name if they feel that
 * way". In those two cases, whoever {@linkplain #yields backs down} says so, then changes their tune and gives their name
 * ({@code confront.yield}); the rest stand on it and say plainly that you'll not have it ({@code confront.withhold}). A dig's
 * double-downers who like you well enough own it instead, name and all.</li>
 * <li>No shared tongue: your tone is plain enough. They back away from you (they really do walk off), and the talk ends.</li>
 * </ul>
 * A confronted remark is settled either way: it isn't brought up again.</li>
 * </ul>
 */
public final class IntroTones {
	/** The stranger wheel's Friendly and Confront spokes (MCA {@code main} answers), beside {@link Introductions#INTRODUCE}. */
	public static final String WARM = "jaymoskingdoms_introduce_warm", CONFRONT = "jaymoskingdoms_introduce_confront";
	/** Hearts a warm introduction wins (once a day for each pair). */
	static final int WARM_HEARTS = 2;
	/** Hearts lost: confronting a kind word or a harmless one; an unprovoked challenge; one who doubles down; no shared tongue. */
	static final int MISREAD_HEARTS = 2, UNPROVOKED_HEARTS = 3, DOUBLED_HEARTS = 2, NO_TONGUE_HEARTS = 2;
	/** Hearts won when someone owns up to a dig and apologises. */
	static final int SORRY_HEARTS = 1;
	/** Ways each answer is said ({@code dialogue.chat.jaymoskingdoms.confront.<kind>.<temperament or tone>.<n>}). */
	static final int LINES = 2;
	/** A quoted line is cut to this many characters. */
	static final int QUOTE_MAX = 60;
	/** A day, in ticks. */
	static final long DAY = 24000L;

	/** "villager/player" → the day a warm introduction last won hearts. */
	private static final Map<String, Long> WARMED = new HashMap<>();

	private IntroTones() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WARMED.clear());
	}

	/** Whether {@code answer} is the Friendly or Confront introduction. */
	public static boolean is(@Nullable String answer) {
		return WARM.equals(answer) || CONFRONT.equals(answer);
	}

	/** How each temperament takes being called out on a dig they made. */
	enum Answer {
		/** Ashamed: they own up, apologise and give their name. */
		SORRY,
		/** Unashamed but straight: they stand by it, and give their name to go with it. */
		OWN,
		/** They double down: no name, and the talk ends. */
		DOUBLE
	}

	/**
	 * Whether {@code villager}, confronted over nothing, backs down and gives their name, by temper and by how they feel about
	 * {@code player} (MCA hearts, before this costs any): the ashamed kinds always; the straight ones unless they dislike you;
	 * the proud, spiteful, hotheaded and suspicious only for one they're close to.
	 */
	static boolean yields(ServerPlayer player, Villager villager) {
		int hearts = McaCompat.heartsOf(villager, player);
		return switch (answerOf(Temperaments.of(villager))) {
			case SORRY -> true;
			case OWN -> hearts >= RefusalHints.DISLIKE_HEARTS;
			case DOUBLE -> hearts >= RefusalHints.CLOSE_HEARTS;
		};
	}

	/** {@code tone} ({@link Replies#tone}) for one backing down (they say it gently) or standing on it (they don't). */
	static String toneFor(Villager villager, String tone, boolean yields) {
		if (tone.equals("child")) {
			return tone;
		}
		if (yields) {
			return tone.equals("timid") || Temperaments.of(villager) == Temperaments.Temperament.TIMID ? "timid" : "gentle";
		}
		return tone.equals("gentle") || tone.equals("timid") ? "sharp" : tone;
	}

	/** Their answer to a Confront over nothing ({@code line}), then their name given or kept ({@link #yields}). */
	private static Component settle(ServerPlayer player, Villager villager, Component line, String tone, boolean yields, int n) {
		MutableComponent out = Component.empty().append(line).append(" ");
		if (yields) {
			Introductions.learn(player, villager);
			return out.append(Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront.yield." + tone + "." + n,
				Component.literal(villager.getName().getString())));
		}
		// (Andy's refusal picks n1) still no name: their wheel shows what you can do about it now
		Withholding.saidNo(player, villager);
		return out.append(Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront.withhold." + tone + "." + n));
	}

	/** How {@code t} takes being called out ({@link Answer}); one with no temperament stands by it. */
	static Answer answerOf(Temperaments.@Nullable Temperament t) {
		if (t == null) {
			return Answer.OWN;
		}
		return switch (t) {
			case TIMID, KINDHEARTED, CHEERFUL, DEVOUT, GLOOMY -> Answer.SORRY;
			case BRAVE, DUTIFUL, GREEDY -> Answer.OWN;
			case PROUD, SPITEFUL, HOTHEADED, SUSPICIOUS -> Answer.DOUBLE;
		};
	}

	/**
	 * {@code player} picked Friendly or Confront on {@code villager}'s stranger wheel: what {@code villager} says back (null:
	 * nothing more to send, a hand was offered or they walked off).
	 */
	public static @Nullable Component pick(ServerPlayer player, Villager villager, String answer) {
		// (any word said to them answers a remark of theirs that stood open)
		Mentions.answered(player, villager);
		return CONFRONT.equals(answer) ? confront(player, villager) : warm(player, villager);
	}

	/** Friendly: they warm to you first (once a day), then you're introduced as usual. */
	private static @Nullable Component warm(ServerPlayer player, Villager villager) {
		long day = villager.level().getGameTime() / DAY;
		String pair = villager.getUUID() + "/" + player.getUUID();
		Long last = WARMED.get(pair);
		if ((last == null || last != day) && !Recollections.refuses(villager, player)) {
			WARMED.put(pair, day);
			McaCompat.hearts(villager, player, WARM_HEARTS);
			Recollections.remember(villager, player, Recollections.Kind.KIND, Component.empty());
		}
		if (Languages.understands(player, villager)) {
			return askName(player, villager);
		}
		Handshakes.offerTo(player, villager);
		return null;
	}

	/**
	 * Their answer to your introduction ({@link Introductions#askName}). A cold refusal (one wary of you, or with a grudge)
	 * is a dig at you, and Confront can take it up afterwards ({@link LastWords#slighted}).
	 */
	public static Component askName(ServerPlayer player, Villager villager) {
		boolean cold = Recollections.refuses(villager, player) || !Outlaws.is(villager) && !ZFighterFolk.is(villager) && Introductions.wary(player, villager);
		Component said = Introductions.askName(player, villager);
		if (cold && !Introductions.knows(player, villager)) {
			LastWords.slighted(villager, player);
		}
		return said;
	}

	/** Confront: you take up the last thing they said in your hearing. */
	private static @Nullable Component confront(ServerPlayer player, Villager villager) {
		LastWords.Heard heard = LastWords.last(villager, player);
		LastWords.settled(villager, player);
		villager.getLookControl().setLookAt(player);
		if (!Languages.understands(player, villager)) {
			// no shared words, but the tone is plain: they back off, and the talk is over
			McaCompat.hearts(villager, player, -NO_TONGUE_HEARTS);
			Purists.slink(villager, player);
			McaCompat.endTalk(player, villager);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.confront.no_tongue", Introductions.called(player, villager))
				.withStyle(ChatFormatting.GRAY), true);
			return null;
		}
		int n = villager.getRandom().nextInt(LINES);
		if (heard == null || !heard.slight()) {
			// (they back down and give their name, or stand on it: decided on how they felt before this)
			boolean yields = yields(player, villager);
			String tone = toneFor(villager, Replies.tone(player, villager), yields);
			Recollections.remember(villager, player, Recollections.Kind.RUDE, Component.empty());
			if (heard == null) {
				// nothing said to answer for: a challenge out of nowhere
				McaCompat.hearts(villager, player, -UNPROVOKED_HEARTS);
				return settle(player, villager, Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront.unprovoked." + tone + "." + n),
					tone, yields, n);
			}
			// a passing remark on you that wasn't a dig, or words that weren't about you at all: a fight over nothing
			McaCompat.hearts(villager, player, -MISREAD_HEARTS);
			String kind = heard.aimed() ? "remark" : "innocent";
			return settle(player, villager, Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront." + kind + "." + tone + "." + n,
				quote(heard.words())), tone, yields, n);
		}
		Component quoted = quote(heard.words());
		Temperaments.Temperament t = Temperaments.of(villager);
		String who = t == null ? "none" : t.key();
		Component name = Component.literal(villager.getName().getString());
		Answer answer = answerOf(t);
		if (answer == Answer.DOUBLE && McaCompat.heartsOf(villager, player) >= RefusalHints.CLOSE_HEARTS) {
			// (one who'd double down, but likes you too well to: they own it, and give their name)
			answer = Answer.OWN;
			who = "none";
		}
		return switch (answer) {
			case SORRY -> {
				Introductions.learn(player, villager);
				McaCompat.hearts(villager, player, SORRY_HEARTS);
				yield Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront.sorry." + who + "." + n, name, quoted);
			}
			case OWN -> {
				Introductions.learn(player, villager);
				yield Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront.own." + who + "." + n, name, quoted);
			}
			case DOUBLE -> {
				McaCompat.hearts(villager, player, -DOUBLED_HEARTS);
				Withholding.saidNo(player, villager);
				McaCompat.endTalk(player, villager);
				ServerLevel level = player.level();
				level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 0.85F);
				// the talk has closed: their answer goes over their head, where it can still be read
				Speech.sayTo(level, villager, player, Dialects.trShared(villager, "dialogue.chat.jaymoskingdoms.confront.double." + who + "." + n,
					quoted, Recollections.nameTo(player, villager)), Speech.RED);
				// (and that's another dig: confronted again, they double down again)
				LastWords.slighted(villager, player);
				yield null;
			}
		};
	}

	/** {@code words} as quoted back, cut short if long. */
	static Component quote(Component words) {
		String s = words.getString().strip();
		if (s.length() > QUOTE_MAX) {
			int cut = s.lastIndexOf(' ', QUOTE_MAX);
			s = s.substring(0, cut > QUOTE_MAX / 2 ? cut : QUOTE_MAX) + "...";
		}
		return Component.literal(s);
	}
}
