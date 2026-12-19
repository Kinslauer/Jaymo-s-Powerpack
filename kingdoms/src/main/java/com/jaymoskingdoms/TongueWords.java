package com.jaymoskingdoms;

import java.util.Locale;
import java.util.Set;

/**
 * A land's tongue heard word by word (Andy 2026-12-18, after a captive who spoke only the Southern tongue begged him for
 * help in full English, then went back to gibberish: "if you dont share a language it needs to be that way for little by
 * little until you learn"; his picks l1-l4). What townsfolk say to one who doesn't speak their tongue
 * ({@link Languages#heard}) is sent as the line itself, with the tongue and how far into it they are; here (on their
 * client, {@code TonguePartialMixin}) it is put into the words they would hear:
 * <ul>
 * <li>each word they have learned shows as it is, the rest in the speaker's tongue; the same word always comes out as the
 * same foreign word ({@link #foreign}), so it can be recognised before it is learned;</li>
 * <li>short, everyday words are learned first ({@link #knows}), more as the points grow, all of it once fluent;</li>
 * <li>names (of towns and people) are heard as they are in any tongue, and so are numbers;</li>
 * <li>what is done rather than said, an {@code *action*} or a {@code (gesture)}, is seen by anyone.</li>
 * </ul>
 * Pure: no game or client classes, so both sides can use it.
 */
public final class TongueWords {
	/** Words anyone picks up first: the everyday ones heard over and over. */
	static final Set<String> EVERYDAY = Set.of("yes", "no", "please", "thank", "thanks", "help", "home", "here", "there", "water", "food",
		"bread", "good", "bad", "friend", "come", "go", "stop", "wait", "where", "what", "who", "hello", "you", "me", "my", "your", "i", "we",
		"they", "not", "don't", "and", "the", "a", "is", "it", "this", "that", "sorry", "money", "coin", "day", "night", "away", "back");

	private TongueWords() {
	}

	/**
	 * {@code line} as one {@code points} (of 100) into {@code tongue} hears it. {@code names}: the words the line was
	 * given as names (a town, a person), heard as they are.
	 */
	public static String heard(Languages.Tongue tongue, int points, String line, Set<String> names) {
		StringBuilder out = new StringBuilder(line.length() + 8);
		boolean action = false, aside = false, first = true;
		int i = 0, n = line.length();
		while (i < n) {
			char c = line.charAt(i);
			if (Character.isWhitespace(c)) {
				out.append(c);
				i++;
				continue;
			}
			int end = i;
			while (end < n && !Character.isWhitespace(line.charAt(end))) {
				end++;
			}
			String token = line.substring(i, end);
			i = end;
			String bare = token.replaceAll("[.,!?;:\"'\u2026]+$", "");
			boolean opensAction = token.startsWith("*"), closesAction = bare.endsWith("*") && (bare.length() > 1 || !opensAction);
			boolean opensAside = token.startsWith("(") || token.startsWith("["), closesAside = bare.endsWith(")") || bare.endsWith("]");
			boolean seen = action || aside || opensAction || opensAside;
			if (opensAction && !closesAction) {
				action = true;
			} else if (closesAction) {
				action = false;
			}
			if (opensAside && !closesAside) {
				aside = true;
			} else if (closesAside) {
				aside = false;
			}
			if (seen) {
				// (done, not said: anyone sees it)
				out.append(token);
				first = false;
				continue;
			}
			out.append(word(tongue, points, token, names, first));
			first = token.endsWith(".") || token.endsWith("!") || token.endsWith("?");
		}
		return out.toString();
	}

	/** One {@code token} (a word with any punctuation round it) as heard. */
	static String word(Languages.Tongue tongue, int points, String token, Set<String> names, boolean first) {
		int a = 0, b = token.length();
		while (a < b && !Character.isLetterOrDigit(token.charAt(a))) {
			a++;
		}
		while (b > a && !Character.isLetterOrDigit(token.charAt(b - 1))) {
			b--;
		}
		if (a >= b) {
			return token;
		}
		String core = token.substring(a, b);
		if (core.chars().anyMatch(Character::isDigit) || names.contains(core) || knows(tongue, core, points)) {
			return token;
		}
		String f = foreign(tongue, core);
		if (first || Character.isUpperCase(core.charAt(0))) {
			f = Character.toUpperCase(f.charAt(0)) + f.substring(1);
		}
		return token.substring(0, a) + f + token.substring(b);
	}

	/**
	 * Whether one {@code points} (of 100) into {@code tongue} knows {@code word}: the same words every time, more as the
	 * points grow; everyday words at a quarter of the mark, short ones at half.
	 */
	public static boolean knows(Languages.Tongue tongue, String word, int points) {
		if (points >= Languages.FLUENT) {
			return true;
		}
		String w = word.toLowerCase(Locale.ROOT);
		int mark = Math.floorMod((w.hashCode() ^ tongue.ordinal() * 0x45D9F3B) * 0x9E3779B1, 100);
		if (EVERYDAY.contains(w)) {
			mark /= 4;
		} else if (w.length() <= 3) {
			mark /= 2;
		}
		return mark < points;
	}

	/** {@code word} in {@code tongue}: always the same, a syllable for every few letters (at most three). */
	public static String foreign(Languages.Tongue tongue, String word) {
		String w = word.toLowerCase(Locale.ROOT);
		long seed = (w.hashCode() * 31L + tongue.ordinal()) * 0x5DEECE66DL + 11L;
		int syllables = Math.min(3, 1 + w.length() / 4);
		StringBuilder out = new StringBuilder();
		String[] from = tongue.syllables;
		for (int s = 0; s < syllables; s++) {
			seed = seed * 0x5DEECE66DL + 11L;
			out.append(from[(int)Math.floorMod(seed >>> 17, (long)from.length)]);
		}
		return out.toString();
	}
}
