package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LookSwitch;
import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.mojang.brigadier.Command;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * A tip card: a title in the pack's gold and a few wrapped lines under it on the HUD's plate, in the top right corner
 * (where Minecraft's own toasts go), one at a time. For telling the player something once that isn't a gain (a gain goes
 * on the experience meter) or a milestone (the fanfare). It replaces vanilla's toast, which was the only notice of ours
 * not drawn in the pack's look.
 *
 * <p>A card's time only runs while no screen is open, so a tip earned by opening a screen is still there on the way out.
 */
public final class TipCard {
	/** The card: its width, the space inside its edge, and how far it sits from the screen's corner. */
	static final int WIDTH = 160, PAD = 6, MARGIN = 4;
	/** How long a card stays (ms), how long it takes to fade in and out (the kit's), and how long one may wait before it's dropped. */
	static final long STAY_MS = 9000L, FADE_MS = HudStyle.FADE_MS, WAIT_MS = 60_000L;
	/** The chime: vanilla's toast, pitched low and kept quiet (as the experience meter's). */
	static final float CHIME_PITCH = 0.7F, CHIME_VOLUME = 0.5F;
	static final int QUEUE_MAX = 6;
	/** The setting that turns tip cards off, in {@code config/jaymospowers-client.properties}. */
	static final String OFF = "tips.off";

	private record Card(Component title, Component text, long since) {
		Card(Component title, Component text) {
			this(title, text, Util.getMillis());
		}
	}

	private static final Deque<Card> WAITING = new ArrayDeque<>();
	private static @Nullable Card showing;
	/** How long the card has been up (ms), and the clock when it was last drawn. */
	private static long shown, last;

	private TipCard() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, JaymosPowers.id("tip_card"), TipCard::draw);
		// Andy (2026-11-20): "Can you add a command to disable tips?" Also a button on the menu's Notices page. Andy
		// (2026-11-27): "add a command to turn hints off": /hints is the same switch, and off it also hides the hint boxes
		// (ContextHints, MoveHints, the pull-apart explanation)
		for (String name : new String[] {"hints", "tips"}) {
			ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommands.literal(name)
				.executes(c -> said(c.getSource(), enabled()))
				.then(ClientCommands.literal("on").executes(c -> said(c.getSource(), setEnabled(true))))
				.then(ClientCommands.literal("off").executes(c -> said(c.getSource(), setEnabled(false))))));
		}
	}

	private static int said(FabricClientCommandSource source, boolean on) {
		source.sendFeedback(Component.translatable(on ? "message.jaymospowers.tips.on" : "message.jaymospowers.tips.off"));
		return Command.SINGLE_SUCCESS;
	}

	/**
	 * Whether hints are shown at all: tip cards and the hint boxes (they can be turned off: /hints or /tips, or the Notices
	 * page). Kept on this computer.
	 */
	public static boolean enabled() {
		return !"true".equals(ZFighterClientConfig.get(OFF, "false"));
	}

	/** Turns tip cards on or off; off, any card up or waiting goes too. Returns what it's set to. */
	public static boolean setEnabled(boolean on) {
		ZFighterClientConfig.set(OFF, on ? "false" : "true");
		if (!on) {
			WAITING.clear();
			showing = null;
		}
		return on;
	}

	/** Drops any currently showing or waiting tip cards without turning tips off. */
	public static void clear() {
		WAITING.clear();
		showing = null;
	}

	/** Queues a card (none while tips are off or during a look switch). */
	public static void show(Component title, Component text) {
		if (!enabled() || LookSwitch.quiet()) {
			return;
		}
		// (kept in the menu's Notices page, so a card that was missed can be read again)
		com.jaymospowers.client.menu.NoticeLog.add(Component.empty().append(title).append(": ").append(text));
		if (WAITING.size() < QUEUE_MAX) {
			WAITING.add(new Card(title, text));
		}
	}

	/**
	 * A card kept up to date in place (a lesson's progress, Coaching#card): the card up or waiting with this title gets the
	 * new text and its time starts again, with no second chime; with none, a new card.
	 */
	public static void keep(Component title, Component text) {
		if (!enabled() || LookSwitch.quiet()) {
			return;
		}
		String name = title.getString();
		if (showing != null && showing.title().getString().equals(name)) {
			showing = new Card(title, text);
			shown = Math.min(shown, FADE_MS);
			return;
		}
		for (Card card : WAITING) {
			if (card.title().getString().equals(name)) {
				WAITING.remove(card);
				break;
			}
		}
		show(title, text);
	}

	/** Whether a card with this text is up or waiting. */
	public static boolean holds(String text) {
		if (showing != null && showing.text().getString().equals(text)) {
			return true;
		}
		for (Card card : WAITING) {
			if (card.text().getString().equals(text)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a card is up or waiting. */
	public static boolean busy() {
		return showing != null || !WAITING.isEmpty();
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		long now = Util.getMillis();
		long dt = Math.min(100L, now - last);
		last = now;
		if (minecraft.player == null) {
			WAITING.clear();
			showing = null;
			return;
		}
		if (LookSwitch.quiet() || MessageLine.fighting() || com.jaymospowers.client.wounds.DownedHud.down()) {
			// (quiet in a fight, Andy's pick v2: a card waits, or the one up pauses, until 5 s after the last blow)
			return;
		}
		WAITING.removeIf(card -> now - card.since() > WAIT_MS);
		if (showing == null) {
			showing = WAITING.poll();
			if (showing == null) {
				return;
			}
			shown = 0L;
		}
		Font font = minecraft.font;
		List<FormattedCharSequence> lines = font.split(showing.text(), WIDTH - 2 * PAD);
		int h = PAD + 10 + lines.size() * 9 + PAD - 1;
		// (under the effect icons while they show)
		int top = MARGIN + Glance.effectsFoot(minecraft.player);
		if (top + h > ContextHints.top()) {
			// (it would lie over what can be done to whoever you're looking at: it waits till that's gone)
			return;
		}
		if (shown == 0L) {
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_IN, CHIME_PITCH, CHIME_VOLUME));
		}
		if (minecraft.gui.screen() == null || shown < FADE_MS) {
			shown += Math.max(1L, dt);
		}
		if (shown >= STAY_MS) {
			showing = null;
			return;
		}
		float fade = Math.min(1.0F, Math.min(shown, STAY_MS - shown) / (float)FADE_MS);
		int alpha = Math.round(255 * fade);
		if (alpha < 8) {
			return;
		}
		int x = graphics.guiWidth() - WIDTH - MARGIN, y = top - HudStyle.slide(fade);
		HudStyle.plate(graphics, x, y, WIDTH, h, fade(HudStyle.PLATE, fade), 0);
		HudStyle.frame(graphics, x, y, WIDTH, h, fade);
		graphics.text(font, showing.title(), x + PAD, y + PAD, fade(HudStyle.GOLD, fade));
		for (int i = 0; i < lines.size(); i++) {
			graphics.text(font, lines.get(i), x + PAD, y + PAD + 10 + i * 9, fade(HudStyle.TEXT, fade));
		}
	}

	private static int fade(int color, float share) {
		return Math.round((color >>> 24) * share) << 24 | color & 0xFFFFFF;
	}
}
