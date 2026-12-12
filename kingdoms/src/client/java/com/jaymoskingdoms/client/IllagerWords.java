package com.jaymoskingdoms.client;

import com.jaymoskingdoms.IllagerTongue;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * An illager's line as one who knows some of their tongue hears it ({@link IllagerTongue#partial}): the server sends the
 * line with how much of the tongue you know, and here the words you know are kept (the same words every time, more as
 * you learn: {@link IllagerTongue#knowsWord}) and the rest written as the illagers write them, in the glyphs of Alex's
 * Caves' Cave Tablets ({@link IllagerTongue#glyphs}), greyed. Knowing none of it, the whole line is glyphs. Used by the
 * speech bubbles and the talk card.
 */
public final class IllagerWords {
	/** The words you don't know: their colour. */
	static final int UNKNOWN = 0xA0A890;

	private IllagerWords() {
	}

	/**
	 * {@code text}, part-translated if it is such a line, or holds one (as a gist's first half, or a line's part); anything
	 * else unchanged. (Dege, 2026-12-12: only a line that was such a line itself was part-translated; one held in another
	 * came out as their gibberish whole, the words you know with it.)
	 */
	public static Component resolve(Component text) {
		if (!(text.getContents() instanceof TranslatableContents t) || !t.getKey().equals(IllagerTongue.PARTIAL) || t.getArgs().length < 2) {
			return within(text);
		}
		Object[] args = t.getArgs();
		int points;
		try {
			points = Integer.parseInt(String.valueOf(args[0] instanceof Component c ? c.getString() : args[0]));
		} catch (NumberFormatException e) {
			return text;
		}
		String words = args[1] instanceof Component c ? c.getString() : String.valueOf(args[1]);
		MutableComponent out = Component.empty();
		String[] tokens = words.split(" ");
		for (int i = 0; i < tokens.length; i++) {
			String token = tokens[i];
			if (i > 0) {
				out.append(" ");
			}
			if (IllagerTongue.knowsWord(token, points)) {
				out.append(token);
				continue;
			}
			// (the word in the tablets' glyphs, as the Spelunkery Table shows a word not yet made out; its punctuation kept)
			out.append(IllagerTongue.glyphs(token).withColor(UNKNOWN));
		}
		return out.withStyle(text.getStyle());
	}

	/** {@code text} with any such line in its arguments or parts resolved; the same component if it holds none. */
	private static Component within(Component text) {
		boolean changed = false;
		MutableComponent head;
		if (text.getContents() instanceof TranslatableContents t && t.getArgs().length > 0) {
			Object[] args = t.getArgs().clone();
			for (int i = 0; i < args.length; i++) {
				if (args[i] instanceof Component c) {
					Component r = resolve(c);
					if (r != c) {
						args[i] = r;
						changed = true;
					}
				}
			}
			head = changed ? Component.translatableWithFallback(t.getKey(), t.getFallback(), args) : text.plainCopy();
		} else {
			head = text.plainCopy();
		}
		java.util.List<Component> siblings = new java.util.ArrayList<>(text.getSiblings().size());
		for (Component sibling : text.getSiblings()) {
			Component r = resolve(sibling);
			changed |= r != sibling;
			siblings.add(r);
		}
		if (!changed) {
			return text;
		}
		head.setStyle(text.getStyle());
		for (Component sibling : siblings) {
			head.append(sibling);
		}
		return head;
	}
}
