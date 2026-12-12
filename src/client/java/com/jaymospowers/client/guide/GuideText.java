package com.jaymospowers.client.guide;

import com.jaymospowers.JaymosPowers;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * The power guide's words in red (Andy's pick: keys, action words and the phrases marked by hand). A lang pattern is read
 * by hand: {@code %N$s} (and {@code %s}) put in that bound key, in red; {@code {...}} is a phrase marked in red; and the
 * action words ({@link #ACTIONS}: Tap, Hold, Sneak, Sprint, Left click...) and a lone key letter go red wherever they
 * stand. {@code %%} is a plain %.
 */
public final class GuideText {
	/** The journal's hand: Caveat, as the place intros write a place's name (our own copy, so it's there without Kingdoms). */
	public static final FontDescription HAND = new FontDescription.Resource(JaymosPowers.id("hand"));
	/** Words that tell you what to do with a key; a lone capital letter that names a key (R, G, V, B, Z, C, X, F, H, W, S). */
	static final Pattern ACTIONS = Pattern.compile("\\b(?:Tap|Hold|Sneak|Sprint|Jump|Shift|Space|Tab|Scroll|Release|Double-tap|LMB|RMB"
		+ "|[Ll]et go|[Ll]eft click|[Rr]ight click|[Ll]eft-click|[Rr]ight-click|[RGVBZCXFHWS])\\b");
	private static final Pattern ARG = Pattern.compile("%(?:(\\d+)\\$)?s");

	private GuideText() {
	}

	/** The hand's style in {@code color}. */
	public static Style hand(int color) {
		return Style.EMPTY.withFont(HAND).withColor(color & 0xFFFFFF);
	}

	/**
	 * {@code pattern} (a lang line, unformatted) with {@code args} put in, every key and action in {@code red} and the rest
	 * in {@code style}.
	 */
	public static MutableComponent marked(String pattern, Object[] args, Style style, int red) {
		Style redStyle = style.withColor(red & 0xFFFFFF);
		MutableComponent out = Component.empty();
		StringBuilder plain = new StringBuilder();
		boolean inMark = false;
		int next = 0;
		for (int i = 0; i < pattern.length(); i++) {
			char c = pattern.charAt(i);
			if (c == '%' && i + 1 < pattern.length() && pattern.charAt(i + 1) == '%') {
				plain.append('%');
				i++;
				continue;
			}
			if (c == '%') {
				Matcher m = ARG.matcher(pattern).region(i, pattern.length());
				if (m.lookingAt()) {
					flush(out, plain, inMark ? redStyle : style, redStyle, inMark);
					int index = m.group(1) != null ? Integer.parseInt(m.group(1)) - 1 : next++;
					Object arg = index >= 0 && index < args.length ? args[index] : "";
					Component key = arg instanceof Component component ? component : Component.literal(String.valueOf(arg));
					out.append(Component.empty().append(key).withStyle(redStyle));
					i = m.end() - 1;
					continue;
				}
			}
			if (c == '{' && !inMark) {
				flush(out, plain, style, redStyle, false);
				inMark = true;
				continue;
			}
			if (c == '}' && inMark) {
				flush(out, plain, redStyle, redStyle, true);
				inMark = false;
				continue;
			}
			plain.append(c);
		}
		flush(out, plain, inMark ? redStyle : style, redStyle, inMark);
		return out;
	}

	/** Puts the plain run on {@code out}, its action words red (a marked run is red all through). */
	private static void flush(MutableComponent out, StringBuilder plain, Style style, Style red, boolean marked) {
		if (plain.isEmpty()) {
			return;
		}
		String s = plain.toString();
		plain.setLength(0);
		if (marked) {
			out.append(Component.literal(s).withStyle(red));
			return;
		}
		Matcher m = ACTIONS.matcher(s);
		int from = 0;
		while (m.find()) {
			if (m.start() > from) {
				out.append(Component.literal(s.substring(from, m.start())).withStyle(style));
			}
			out.append(Component.literal(m.group()).withStyle(red));
			from = m.end();
		}
		if (from < s.length()) {
			out.append(Component.literal(s.substring(from)).withStyle(style));
		}
	}
}
