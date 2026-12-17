package com.jaymospowers.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;

/**
 * Prompts that name the ] key for one of the ] wheel's options (Andy, 2026-12-16: "anytime a wheel option is prompted, the
 * press should take you straight there, then after the press it goes back to your selection"). While one is up, any press
 * of ], tap or hold, goes straight to that option ({@link MeditateClient}): no wheel, no last pick, and no ability picked on
 * the Powers ring, which is back on ] once the prompt has gone. The wheel's last pick and the slice it opens on are left
 * alone, so ] is what it was afterwards. A prompt for a wheel option registers here. (The Takedowns window was the first;
 * it's gone, its kill and spare now Shift + left and right click: {@code finisher.TakedownsClient}.)
 */
public final class WheelPrompts {
	/** Each prompt: what it does on a press of ] when it is up, true if it did (false: not up just now). */
	private static final List<Predicate<Minecraft>> PROMPTS = new ArrayList<>();

	private WheelPrompts() {
	}

	/** {@code go} runs on a press of ]: true if its prompt was up and it went there. */
	public static void register(Predicate<Minecraft> go) {
		PROMPTS.add(go);
	}

	/** A press of ]: the first prompt that is up takes it. True if one did. */
	static boolean press(Minecraft minecraft) {
		for (Predicate<Minecraft> go : PROMPTS) {
			if (go.test(minecraft)) {
				return true;
			}
		}
		return false;
	}
}
