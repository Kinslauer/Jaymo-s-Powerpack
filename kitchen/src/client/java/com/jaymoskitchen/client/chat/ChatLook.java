package com.jaymoskitchen.client.chat;

import com.jaymoskitchen.client.mixin.ChatComponentAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * Reading chat without losing the world (Andy, 2026-12-11: "can we make chat fully scrollable, so the screen can stay
 * visible and free the mouse?"; his picks: keep chat as it is, but while it's open dragging with the mouse turns your
 * view, as lying in bed does). With chat open, a drag anywhere off the typing box turns you just as moving the mouse
 * does in play, at your own sensitivity and invert settings; the wheel and Page Up/Down still scroll the chat. And
 * when new lines come in while you're scrolled back reading, a small "new lines below" mark sits under the chat until
 * you scroll down to them or close it (closing chat always takes you back to the newest).
 * <p>
 * Andy, the same day: "you should be able to scroll past any new messages so the screen is black or disable it with
 * nohud". Scrolling down past the newest line empties the chat row by row (ChatScrollPastMixin, counted in
 * {@link #below}), and F1, the hide-HUD key, works with chat open too: while the HUD is hidden the open chat draws only
 * its typing box (ChatScreenLookMixin).
 */
public final class ChatLook {
	/** The mark's colour: a warm gold, readable over the chat's backing. */
	private static final int MARK = 0xFFFFD25A;
	/** The backing behind the mark, as the chat lines' own. */
	private static final int MARK_BACK = 0x90000000;

	/** Rows emptied at the bottom of the open chat by scrolling down past the newest line. */
	private static int below;

	private ChatLook() {
	}

	public static int below() {
		return below;
	}

	public static void below(int rows) {
		below = Math.max(0, rows);
	}

	/** The open chat draws no lines while the HUD is hidden (F1). */
	public static boolean hidden() {
		return Minecraft.getInstance().gui.hud.isHidden();
	}

	/** A drag with chat open that nothing on the screen took: turn the player as the mouse would in play. */
	public static boolean drag(double dx, double dy) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || player.isSleeping() || dx == 0.0 && dy == 0.0) {
			return false;
		}
		// the screen hands the drag over in GUI pixels; the game turns by window pixels, scaled as MouseHandler#turnPlayer does
		double scale = minecraft.getWindow().getGuiScale();
		double ss = minecraft.options.sensitivity().get() * 0.6 + 0.2;
		double sens = ss * ss * ss * 8.0;
		double xo = dx * scale * sens;
		double yo = dy * scale * sens;
		player.turn(minecraft.options.invertMouseX().get() ? -xo : xo, minecraft.options.invertMouseY().get() ? -yo : yo);
		return true;
	}

	/** Under the open chat, between the last line and the typing box: "new lines below" while scrolled back past them. */
	public static void mark(GuiGraphicsExtractor graphics, Font font, int screenHeight) {
		ChatComponentAccessor chat = (ChatComponentAccessor) Minecraft.getInstance().gui.hud.getChat();
		if (hidden() || chat.jaymoskitchen$scrollPos() <= 0 || !chat.jaymoskitchen$newSinceScroll()) {
			return;
		}
		Component text = Component.translatable("chat.jaymoskitchen.new_lines_below");
		// the chat's last line ends 40 px up and the typing box starts 14 px up; a queue line can take the top 9 of the gap
		int y = screenHeight - 26;
		graphics.fill(2, y - 1, 2 + font.width(text) + 6, y + 9, MARK_BACK);
		graphics.text(font, text, 5, y, MARK, true);
	}
}
