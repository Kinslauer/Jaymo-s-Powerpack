package com.jaymospowers.power.nanite.form;

import java.util.List;
import java.util.Locale;

/**
 * What {@code /nano say} can spell: letters, numbers and a few marks (shown in capitals), up to
 * {@link #MAX_LENGTH} of them, or one of the pictures ({@code /nano emote}), which travel as "*" and
 * the picture's name. Your game and the world clean the text the same way.
 */
public final class BodyText {
	private BodyText() {
	}

	public static final int MAX_LENGTH = 16;
	/** The pictures, in the order {@code /nano emote} suggests them. */
	public static final List<String> PICTURES = List.of("heart", "smile", "star", "face");
	/** A heart in the middle of text (type it as {@code <3}). */
	public static final char HEART = '♥';
	private static final String ALLOWED = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 !?.,'-+:=/()<>\"" + HEART;

	/** The text to show, or "" if nothing in it can be shown. */
	public static String clean(final String raw) {
		if (raw == null) {
			return "";
		}
		final String trimmed = raw.strip();
		if (trimmed.startsWith("*")) {
			final String name = trimmed.substring(1).toLowerCase(Locale.ROOT);
			return PICTURES.contains(name) ? "*" + name : "";
		}
		final String upper = trimmed.replace("<3", String.valueOf(HEART)).toUpperCase(Locale.ROOT);
		final StringBuilder out = new StringBuilder();
		for (int i = 0; i < upper.length() && out.length() < MAX_LENGTH; i++) {
			char c = upper.charAt(i);
			if (Character.isWhitespace(c)) {
				c = ' ';
			}
			if (ALLOWED.indexOf(c) < 0 || c == ' ' && (out.isEmpty() || out.charAt(out.length() - 1) == ' ')) {
				continue;
			}
			out.append(c);
		}
		return out.toString().strip();
	}

	/** Is this one of the pictures (rather than text)? */
	public static boolean picture(final String cleaned) {
		return cleaned.startsWith("*");
	}
}
