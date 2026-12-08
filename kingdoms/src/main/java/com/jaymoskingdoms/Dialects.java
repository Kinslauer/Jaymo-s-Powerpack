package com.jaymoskingdoms;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.490) Hordes, Dialects: orcs and goblins speak two dialects of one broken English. The orc's is short, loud and
 * brutal; the goblin's is quicker, greedier, more nervous and a bit sharper. A line that both broods share (or that a
 * human may share with them) lives twice, as {@code dialect.jaymoskingdoms.<brood>.<the plain key>}; this picks the
 * right one by who is speaking. Lines only one brood ever says keep their own keys.
 */
public final class Dialects {
	public static final String ORC = "orc", GOBLIN = "goblin";
	/** Where the dialect keys sit in the lang file (before the brood, then the plain key). */
	static final String PREFIX = "dialect.jaymoskingdoms.";
	/**
	 * A goblin's line goes to the client as this before the line's own key ({@link #broken}); the client finds the line
	 * (in the goblin dialect where it has one) and breaks it ({@link GoblinTalk}, client {@code GoblinTalkMixin}).
	 */
	public static final String BROKEN = "goblin_talk.jaymoskingdoms:";
	/**
	 * An old-tongued knight's line ({@link OldKnights}) goes as this before the line's own key ({@link #olden}); the client
	 * finds the line (its hand-written {@code dialect.jaymoskingdoms.olden.<key>} where it has one) and puts it into the
	 * old tongue ({@link OldenTalk}, client {@code GoblinTalkMixin}).
	 */
	public static final String OLDEN = "olden_talk.jaymoskingdoms:";
	/** The old tongue's dialect name, under {@link #PREFIX}. */
	static final String OLD = "olden";
	/**
	 * Plain folk's line ({@link #rustic(Entity)}) goes as this before the line's own key ({@link #rustic(Component)}); the
	 * client finds the line (its hand-written {@code dialect.jaymoskingdoms.rustic.<key>} where it has one) and puts it
	 * into country speech ({@link RusticTalk}, client {@code GoblinTalkMixin}).
	 */
	public static final String RUSTIC = "rustic_talk.jaymoskingdoms:";
	/** Country speech's dialect name, under {@link #PREFIX}. */
	static final String COUNTRY = "rustic";
	/** Out of a hundred plain folk, this many learned their letters anyway and speak plainly. */
	static final int LETTERED = 15;

	private Dialects() {
	}

	/** The dialect {@code e} speaks ({@link #ORC}, {@link #GOBLIN}), or null if it is neither an orc nor a goblin. */
	public static @Nullable String of(@Nullable Entity e) {
		if (e == null) {
			return null;
		}
		Heritage.Kind kind = Greenskins.of(e);
		if (kind != null) {
			return kind == Heritage.Kind.GOBLIN ? GOBLIN : ORC;
		}
		// (0.7.490) a Folk orc or goblin carries no heritage (no MCA, or a shaman not yet handed to a villager): its role
		// tells its brood, the orc shaman's too (Tribes.of leaves him out)
		if (e instanceof Worker w) {
			Heritage.Kind role = Greenskins.brood(w.role());
			if (role != null) {
				return role == Heritage.Kind.GOBLIN ? GOBLIN : ORC;
			}
		}
		String tribe = Tribes.of(e);
		return tribe == null ? null : ofTribe(tribe);
	}

	/** The dialect of a tribe key ({@code goblin@x,z}, {@code orc@x,z}). */
	public static String ofTribe(@Nullable String tribe) {
		if (tribe != null && !Rivals.tribe(tribe)) {
			// ((0.7.614) another side's ladder: its own voice, Rivals)
			return Rivals.side(tribe).key;
		}
		return tribe != null && tribe.startsWith(Tribes.GOBLIN + "@") ? GOBLIN : ORC;
	}

	/** {@code key} in {@code brood}'s dialect. */
	public static String key(String brood, String key) {
		return PREFIX + Rivals.dialect(brood, key) + "." + key;
	}

	/** A line only orcs and goblins say: {@code speaker}'s dialect (orc if it can't be told). */
	public static MutableComponent tr(@Nullable Entity speaker, String key, Object... args) {
		String brood = of(speaker);
		if (brood == null) {
			// ((0.7.614) one of another side with a ladder of captains: its own voice, or the common tongue; Rivals)
			brood = Rivals.dialectOf(speaker);
		}
		return Component.translatable(key(brood == null ? ORC : brood, key), args);
	}

	/** A line only orcs and goblins say, by tribe key. */
	public static MutableComponent trTribe(@Nullable String tribe, String key, Object... args) {
		return Component.translatable(key(ofTribe(tribe), key), args);
	}

	/** A line in a dialect picked outright. */
	public static MutableComponent trBrood(String brood, String key, Object... args) {
		return Component.translatable(key(brood, key), args);
	}

	/**
	 * A line anybody may say: a greenskin speaker's dialect, or the plain line for everyone else. A line with no dialect
	 * version written (most of a temperament's everyday lines) goes as the plain line, a goblin's broken on the way
	 * ({@link #broken}), not as a dialect key the client has no words for.
	 */
	public static MutableComponent trShared(@Nullable Entity speaker, String key, Object... args) {
		String brood = of(speaker);
		if (brood == null) {
			return Component.translatable(key, args);
		}
		String own = key(brood, key);
		if (net.minecraft.locale.Language.getInstance().has(own)) {
			return Component.translatable(own, args);
		}
		MutableComponent plain = Component.translatable(key, args);
		return GOBLIN.equals(brood) ? broken(plain).copy() : plain;
	}

	/** {@code e} talks like a goblin: one of a village's goblins, folk or villager, or one of a goblin tribe (never a player). */
	public static boolean goblin(@Nullable Entity e) {
		return e instanceof GoblinScout || e != null && !(e instanceof Player) && GOBLIN.equals(of(e));
	}

	/** A line in the goblin dialect (a goblin says it, whoever else may be heard saying it). */
	static boolean goblinLine(Component words) {
		return words.getContents() instanceof TranslatableContents t && t.getKey().startsWith(PREFIX + GOBLIN + ".");
	}

	/**
	 * (Andy, 2026-11-19: goblins "should speak very broken but intelligible english") {@code words} as a goblin says
	 * them: a line from the lang file goes as {@link #BROKEN} and its key, for the client to break in its own language
	 * (its goblin-dialect line if there is one); plain text is broken here. The names and things put into a line are
	 * left whole. Without the mod a player sees it broken as far as the server's English goes.
	 */
	public static Component broken(Component words) {
		MutableComponent out;
		if (words.getContents() instanceof TranslatableContents t) {
			if (t.getKey().startsWith(BROKEN)) {
				return words;
			}
			net.minecraft.locale.Language lang = net.minecraft.locale.Language.getInstance();
			String dialect = PREFIX + GOBLIN + "." + t.getKey();
			String plain = t.getFallback() != null ? t.getFallback() : lang.getOrDefault(lang.has(dialect) ? dialect : t.getKey());
			out = Component.translatableWithFallback(BROKEN + t.getKey(), plain.equals(t.getKey()) ? plain : GoblinTalk.speak(plain), t.getArgs());
		} else if (words.getContents() instanceof PlainTextContents p) {
			out = Component.literal(GoblinTalk.speak(p.text()));
		} else {
			return words;
		}
		out.setStyle(words.getStyle());
		for (Component sibling : words.getSiblings()) {
			out.append(broken(sibling));
		}
		return out;
	}

	/** {@code e} speaks the old tongue (an old-tongued knight, {@link OldKnights}). */
	public static boolean old(@Nullable Entity e) {
		return e != null && !(e instanceof Player) && OldKnights.is(e);
	}

	/** A line already put into the old tongue. */
	static boolean oldLine(Component words) {
		return words.getContents() instanceof TranslatableContents t && t.getKey().startsWith(OLDEN);
	}

	/**
	 * {@code speaker}'s words in their own way of speaking: a goblin's broken ({@link #broken}), an old-tongued knight's
	 * in the old tongue ({@link #olden}), anyone else's as they are.
	 */
	public static Component voiced(@Nullable Entity speaker, Component words) {
		if (goblin(speaker) || goblinLine(words)) {
			return broken(words);
		}
		if (old(speaker)) {
			return olden(words);
		}
		return rustic(speaker) ? rustic(words) : words;
	}

	/**
	 * (Andy, 2026-11-27: "literacy was rare") {@code e} is one of the plain folk who never learned their letters and
	 * talk country ({@link RusticTalk}): most townsfolk and their guards. Not those whose work is reading or rule (a
	 * cleric, a librarian, a cartographer, a ruler, a knight or better, a hermit wizard, the Z Fighter characters), not
	 * a goblin, an orc or an old-tongued knight, and not the one in {@link #LETTERED} who learned anyway.
	 */
	public static boolean rustic(@Nullable Entity e) {
		if (!(e instanceof net.minecraft.world.entity.npc.villager.Villager v) || of(e) != null || old(e) || goblin(e)) {
			return false;
		}
		if (Math.floorMod(v.getUUID().hashCode() * 31 + 7, 100) < LETTERED || Rulers.is(v) || Hermits.is(v) || ZFighterFolk.is(v)) {
			return false;
		}
		int rank = Ranks.of(v);
		if (rank >= 0 && Ranks.step(rank) >= Ranks.KNIGHT) {
			return false;
		}
		var job = v.getVillagerData().profession();
		return !job.is(net.minecraft.world.entity.npc.villager.VillagerProfession.CLERIC)
			&& !job.is(net.minecraft.world.entity.npc.villager.VillagerProfession.LIBRARIAN)
			&& !job.is(net.minecraft.world.entity.npc.villager.VillagerProfession.CARTOGRAPHER);
	}

	/** {@code words} as plain folk say them: as {@link #olden}, into country speech ({@link RusticTalk}). */
	public static Component rustic(Component words) {
		return dialected(words, RUSTIC, COUNTRY);
	}

	/**
	 * {@code words} as an old-tongued knight says them: a line from the lang file goes as {@link #OLDEN} and its key, for
	 * the client to put into the old tongue in its own language (its hand-written line if there is one); plain text is
	 * put into it here. Names and things put into a line are left whole.
	 */
	public static Component olden(Component words) {
		return dialected(words, OLDEN, OLD);
	}

	/** {@code words} put into a dialect: {@code prefix} before a lang line's key for the client, plain text here. */
	private static Component dialected(Component words, String prefix, String dialect) {
		MutableComponent out;
		if (words.getContents() instanceof TranslatableContents t) {
			if (t.getKey().startsWith(OLDEN) || t.getKey().startsWith(BROKEN) || t.getKey().startsWith(RUSTIC)) {
				return words;
			}
			net.minecraft.locale.Language lang = net.minecraft.locale.Language.getInstance();
			String own = PREFIX + dialect + "." + t.getKey();
			boolean written = lang.has(own);
			String plain = t.getFallback() != null ? t.getFallback() : lang.getOrDefault(written ? own : t.getKey());
			out = Component.translatableWithFallback(prefix + t.getKey(), plain.equals(t.getKey()) || written ? plain : speak(prefix, plain), t.getArgs());
		} else if (words.getContents() instanceof PlainTextContents p) {
			out = Component.literal(speak(prefix, p.text()));
		} else {
			return words;
		}
		out.setStyle(words.getStyle());
		for (Component sibling : words.getSiblings()) {
			out.append(dialected(sibling, prefix, dialect));
		}
		return out;
	}

	/** {@code line} in the dialect {@code prefix} stands for. */
	public static String speak(String prefix, String line) {
		return RUSTIC.equals(prefix) ? RusticTalk.speak(line) : OldenTalk.speak(line);
	}

}
