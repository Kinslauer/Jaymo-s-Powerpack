package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.mixin.mca.McaInteractScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * A talk that has nothing left in it closes by itself. Andy (2026-12-31): "I shouldnt have to say, okay leaving you... etc everytime. they should
 * flow and end organically."
 * <p>
 * Once they've answered you and the list is back up ({@link com.jaymoskingdoms.DialogueCue.Speaker#SETTLED}), it stays up as ever for anything
 * else you want to say (the ruling of 2026-11-30). Leave it be for {@link #REST_TICKS} and the talk ends as Leave would have it, with nothing
 * said and nobody put out. The first thing you do, the mouse moved or the list turned, and it waits on you as it always has.
 */
final class TalkRest {
	/** How long the list is left alone before the talk is over (ticks), and how far the mouse may drift in that time (pixels). */
	static final int REST_TICKS = 20 * 7;
	static final double DRIFT = 6.0;

	/** Who the talk that's settled is with (-1: none is), how long the list has been left alone, and where the mouse and the list were. */
	private static int with = -1;
	private static int rested;
	private static double mouseX, mouseY;
	private static String list = "";

	private TalkRest() {
	}

	/** The talk with {@code villager} is settled: only what else could be said is up, or about to be. */
	static void settled(int villager) {
		with = villager;
		rested = 0;
	}

	/** Something is being said, or the talk is over. */
	static void clear() {
		with = -1;
	}

	/** Each tick of a talk with {@code villager}; {@code up}: their words are read and the list shows. */
	static void tick(Minecraft minecraft, int villager, boolean up) {
		if (with < 0) {
			return;
		}
		Screen screen = minecraft.gui.screen();
		if (with != villager || !up || !lists(screen, villager)) {
			// (their words are still to be read, or the list is on its way)
			rested = 0;
			return;
		}
		double x = minecraft.mouseHandler.xpos(), y = minecraft.mouseHandler.ypos();
		String now = TalkList.showing();
		if (rested > 1 && (Math.abs(x - mouseX) > DRIFT || Math.abs(y - mouseY) > DRIFT || !now.equals(list))) {
			// (you're choosing: take all the time you like)
			clear();
			return;
		}
		if (rested <= 1) {
			// (from where things were once the list had drawn)
			mouseX = x;
			mouseY = y;
			list = now;
		}
		if (++rested >= REST_TICKS) {
			clear();
			screen.onClose();
		}
	}

	/** Whether {@code screen} is only a list of what else can be said to {@code villager}: no gift held out, nothing to type. */
	private static boolean lists(Screen screen, int villager) {
		if (screen instanceof TalkScreen talk) {
			return talk.entityId() == villager && !talk.typing();
		}
		return screen instanceof McaInteractScreenAccessor mca && !mca.jaymoskingdoms$giftMode();
	}
}
