package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Stacked;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/**
 * Reads where the Overworld ends in a One Dimension world when you come into it ({@link Stacked#readTop}), so rain falls as snow on
 * high ground on your screen as it does on the server, and never for that reason up in the Aether. Read once more a little after, in
 * case the bands weren't known yet.
 */
final class StackTop {
	private static final int AGAIN = 100;
	private static @Nullable ClientLevel in;
	private static int ticks;

	private StackTop() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != in) {
				in = minecraft.level;
				ticks = 0;
			}
			if (in != null && (ticks == 0 || ticks == AGAIN)) {
				Stacked.readTop(in);
			}
			if (ticks <= AGAIN) {
				ticks++;
			}
		});
	}
}
