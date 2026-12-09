package com.jaymospowers.power.nanite;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The mod's words, in the player's language. Every line of text has a key ("jaymosnanites." + the key given here) in
 * the language files (assets/com.jaymospowers.power.nanite/lang), and the English is written here too, as the fallback: a missing or
 * broken translation shows the English instead of a raw key.
 *
 * In the text, %s is where a value goes (%1$s, %2$s for a set order), and %% is a percent sign, as in Minecraft's own
 * language files.
 */
public final class Txt {
	private Txt() {
	}

	public static final String PREFIX = NaniteBody.MOD_ID + ".";
	private static final Pattern FORMAT = Pattern.compile("%(?:(\\d+)\\$)?([s%])");

	/** Text sent to a player or shown in the game: translated on the player's own computer. */
	public static MutableComponent t(final String key, final String english, final Object... args) {
		return Component.translatableWithFallback(PREFIX + key, english, args);
	}

	/** The same text as a plain string, translated right now (only on the player's computer: the server is English). */
	public static String s(final String key, final String english, final Object... args) {
		final String template = Language.getInstance().getOrDefault(PREFIX + key, english);
		final String out = fill(template, args);
		return out != null ? out : fill(english, args);
	}

	private static String fill(final String template, final Object[] args) {
		final Matcher matcher = FORMAT.matcher(template);
		final StringBuilder out = new StringBuilder();
		int next = 0;
		int at = 0;
		while (matcher.find()) {
			out.append(template, at, matcher.start());
			if ("%".equals(matcher.group(2))) {
				out.append('%');
			} else {
				final int index = matcher.group(1) != null ? Integer.parseInt(matcher.group(1)) - 1 : next++;
				if (index < 0 || index >= args.length) {
					return null;
				}
				final Object arg = args[index];
				out.append(arg instanceof Component component ? component.getString() : String.valueOf(arg));
			}
			at = matcher.end();
		}
		out.append(template, at, template.length());
		return out.toString();
	}
}
