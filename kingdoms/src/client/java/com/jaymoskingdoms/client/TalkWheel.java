package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.Heritage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-21): the talk answers as a wheel on the right, "fallout 4 styled ... with a response based on your origin
 * choices". Each spoke ({@code McaDialogueBoxMixin}) shows the answer's short label; pointing at it shows the line your
 * character says, worded by your blood and then your class, and that same line is what you say on camera when you pick
 * it ({@link DialogueCinematic#mine}).
 */
public final class TalkWheel {
	private static final String PREFIX = "talkwheel.jaymoskingdoms.";

	private TalkWheel() {
	}

	/**
	 * What you say for {@code answer} (an MCA answer's name): your heritage's line, else your class's, else the plain one,
	 * else null (no line written for it).
	 */
	public static @Nullable Component line(String answer) {
		LocalPlayer self = Minecraft.getInstance().player;
		String base = PREFIX + answer;
		Language language = Language.getInstance();
		if (self != null && self.level().dimension() == com.jaymoskingdoms.FutureLabels.FUTURE && language.has(base + ".future.v.0")) {
			// (Andy's pick n5, 2026-12-18) up on the future's rooftops you ask as one of them would, not after "this town"
			return oneOf(answer + ".future", base + ".future", language);
		}
		if (self != null) {
			// (asking about work, or what they do here: "up here", "down here" or "out here", by where you both are)
			String place = com.jaymoskingdoms.WhatHere.Place.values()[self.getAttachedOrElse(com.jaymoskingdoms.WhatHere.PLACE, 0)].key();
			if (language.has(base + "." + place + ".v.0")) {
				return oneOf(answer + "." + place, base + "." + place, language);
			}
			Heritage.Kind heritage = Heritage.of(self);
			if (heritage != null && language.has(base + "." + heritage.key())) {
				return Component.translatable(base + "." + heritage.key());
			}
			Classes.PlayerClass cls = Classes.classOf(self);
			if (cls != null && language.has(base + "." + cls.key())) {
				return Component.translatable(base + "." + cls.key());
			}
		}
		if (language.has(base + ".v.0")) {
			// (Andy 2026-12-15, his note on pick b2) a line with several ways of saying it (taking your leave): a different
			// one from the last each time
			return oneOf(answer, base, language);
		}
		return language.has(base) ? Component.translatable(base) : null;
	}

	/** One of the ways of saying {@code base} ({@code base.v.0}, {@code base.v.1}...), not the one used last for {@code key}. */
	private static Component oneOf(String key, String base, Language language) {
		int n = 0;
		while (language.has(base + ".v." + n)) {
			n++;
		}
		int last = LAST.getOrDefault(key, -1);
		int pick = n == 1 ? 0 : java.util.concurrent.ThreadLocalRandom.current().nextInt(n - (last >= 0 && last < n ? 1 : 0));
		if (n > 1 && last >= 0 && last < n && pick >= last) {
			pick++;
		}
		LAST.put(key, pick);
		return Component.translatable(base + ".v." + pick);
	}

	/** The way of saying each many-ways line used last. */
	private static final java.util.Map<String, Integer> LAST = new java.util.HashMap<>();
}
