package com.jaymoskingdoms;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import org.jspecify.annotations.Nullable;

/**
 * Which replies weigh, and which way (Andy's picks, 2026-12-27: one line from cruel to kind, and "the whole row tinted, with
 * a line above. You can't miss it, and you can't be surprised by it"). A choice that will be felt on {@link Karma} is sent
 * with its words in {@link #KIND} or {@link #CRUEL}, and the reply lists tint its row by that. What sort of dark a cruel one
 * is (blood or malice) stays unsaid.
 */
public final class Weighs {
	/** The two ends of the line: a pale gold and a red (RGB). Nothing else in a reply list may use this red. */
	public static final int KIND = 0xF0D880, CRUEL = 0xD03434;

	private Weighs() {
	}

	/** Which way one of a villager's own talk answers weighs, by its id: holding their papers over them is the one that does. */
	public static int answer(@Nullable String id) {
		return id != null && id.contains("blackmail") ? -1 : 0;
	}

	/** Which way a deed that adds {@code light}, {@code malice} and {@code blood} weighs, if it's one that gets a word ({@link DeedWords}). */
	static int deed(float light, float malice, float blood, String why) {
		boolean dark = DeedWords.told(malice, DeedWords.MALICE, why) || DeedWords.told(blood, DeedWords.BLOOD, why);
		return dark ? -1 : DeedWords.told(light, DeedWords.LIGHT, why) ? 1 : 0;
	}

	public static MutableComponent kind(Component words) {
		return words.copy().withColor(KIND);
	}

	public static MutableComponent cruel(Component words) {
		return words.copy().withColor(CRUEL);
	}

	/** {@code words}, tinted for {@code way}: over 0 kind, under 0 cruel, 0 as they are. */
	public static Component by(int way, Component words) {
		return way > 0 ? kind(words) : way < 0 ? cruel(words) : words;
	}

	/** Which way {@code words} weigh: 1 kind, -1 cruel, 0 neither. */
	public static int of(@Nullable Component words) {
		TextColor colour = words == null ? null : words.getStyle().getColor();
		return colour == null ? 0 : colour.getValue() == KIND ? 1 : colour.getValue() == CRUEL ? -1 : 0;
	}
}
