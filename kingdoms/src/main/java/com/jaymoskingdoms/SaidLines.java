package com.jaymoskingdoms;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-09): "the player should always actually say something different than what is written". A choice in a talk
 * box ({@link TalkNet.Ask}, {@link Menus}) shows short words on its button; what your character says on camera when you
 * pick it ({@code client/TalkScreen}) is a line of its own:
 * <ul>
 * <li>a choice from the lang file, key {@code K}: the line under {@code K.i_say}, given the same things put into it (a price,
 * a name);</li>
 * <li>a choice made of words that aren't in the lang file (a quest's reply, a news item): {@link #as}, which carries the
 * line to say inside the button's words, drawn as the button's words alone.</li>
 * </ul>
 * {@code tools/check_said_lines.py} lists a choice's key with no line.
 */
public final class SaidLines {
	/** A lang key's spoken line: the key with this after it (not {@code .said}, which many talks already use for the answer). */
	public static final String SAID = ".i_say";
	/** The wrapper {@link #as} makes: its lang line is {@code %1$s}, the button's words, so the second (the line) isn't drawn. */
	public static final String AS = "talk.jaymoskingdoms.said_as";

	/**
	 * The rows that only turn back to what else you could ask ("Ask something else", "Back"): your character says nothing
	 * for one, and the one you're talking to doesn't greet you over again (their words come empty: {@link TalkNet.Ask}).
	 */
	private static final java.util.Set<String> BACK = java.util.Set.of("talk.jaymospowers.zfighter.back", "talk.jaymospowers.tinkerer.press.more",
		"talk.jaymoskingdoms.work.back", "landlord.jaymoskingdoms.back");

	private SaidLines() {
	}

	/** Whether {@code option} only turns back to the other options ({@link #BACK}). */
	public static boolean turnsBack(Component option) {
		return option.getContents() instanceof TranslatableContents t && BACK.contains(t.getKey());
	}

	/** A choice that shows {@code shown} on its button, and has your character say {@code said} when it's picked. */
	public static MutableComponent as(Component shown, Component said) {
		return Component.translatable(AS, shown, said);
	}

	/**
	 * What you say for a choice whose button reads {@code option}: its {@link #as} line, or the {@link #SAID} line of the
	 * first lang line in it that has one (a wrapped choice, like a word you'd doubt, keeps its own inside), or null when
	 * none is written.
	 */
	public static @Nullable Component of(Component option) {
		return of(option, 0);
	}

	private static @Nullable Component of(@Nullable Component c, int depth) {
		if (c == null || depth > 4) {
			return null;
		}
		if (c.getContents() instanceof TranslatableContents t) {
			Object[] args = t.getArgs();
			if (AS.equals(t.getKey()) && args.length > 1 && args[1] instanceof Component said) {
				return said;
			}
			if (Language.getInstance().has(t.getKey() + SAID)) {
				return Component.translatable(t.getKey() + SAID, args);
			}
			for (Object arg : args) {
				if (arg instanceof Component inner) {
					Component found = of(inner, depth + 1);
					if (found != null) {
						return found;
					}
				}
			}
		}
		for (Component sibling : c.getSiblings()) {
			Component found = of(sibling, depth + 1);
			if (found != null) {
				return found;
			}
		}
		return null;
	}
}
