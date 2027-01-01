package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.jaymospowers.core.Lessons;
import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.Drill;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Small lessons you do, one at a time (Andy's picks, 2026-12-27; {@link Lessons} says when): a slim box on the left with the
 * lesson's name and its two to four things to try, each ticked as it's done. The first time you're attacked, wounded, downed,
 * by someone to talk to, given a power, or thirsty, cold or hot, that lesson comes up. It fades when nothing has changed for
 * a while and comes back when something does. The wave-away key puts it off for good; the menu's Notices page lists them all,
 * with how far you got, and brings any of them back.
 *
 * <p>While someone at the drill yard takes you through a lesson step by step, theirs ({@link Drill.Card}) has the box, till
 * it's over. It's one you asked for, so it neither fades nor goes with the hints.
 *
 * <p>Kept per player in {@code config/jaymospowers-client.properties}: {@code lesson.<uuid>.<lesson>}, the counts of each step
 * and whether it was waved away. {@code /hints off} hides these too ({@link TipCard#enabled}).
 */
public final class LessonBox {
	/** One thing to try, {@code need} times over; {@code keys} go in its words. */
	public record Step(String id, int need, String... keys) {
	}

	/** The lessons, in the order the Notices page lists them. */
	public enum Lesson {
		FIGHT(new Step("guard", 1, "key.jaymospowers.guard"), new Step("block", 2), new Step("parry", 1), new Step("dodge", 1, "key.jaymospowers.dodge")),
		BIND(new Step("win", 1, "key.attack")),
		HURT(new Step("look", 1, "key.inventory"), new Step("bind", 1, "key.use")),
		DOWN(new Step("rise", 1, "key.sneak")),
		TALK(new Step("talk", 1, "key.use"), new Step("greet", 1, "key.jaymospowers.lock_on"), new Step("name", 1)),
		POWER(new Step("first", 1, "key.jaymospowers.ability_1"), new Step("menu", 1, "key.jaymospowers.menu")),
		LIVE(new Step("drink", 1), new Step("eat", 1), new Step("heat", 1));

		public final List<Step> steps;

		Lesson(Step... steps) {
			this.steps = List.of(steps);
		}

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		public Component title() {
			return Component.translatable("lesson.jaymospowers." + key());
		}

		static @Nullable Lesson of(String key) {
			for (Lesson l : values()) {
				if (l.key().equals(key)) {
					return l;
				}
			}
			return null;
		}
	}

	private static final String PIECE = "jaymospowers:lesson", WAVED = "x";
	private static final int ROW = 16, WIDTH = 140, TICK = 9;
	/** Milliseconds: how long the box stays with nothing new, how long a finished one stays, and the fade. */
	private static final long STAY = 45000L, DONE = 3500L, FADE = 700L;
	/** Ticks into a session before any lesson opens by itself, and how often the client looks. */
	private static final int SETTLE = 200, EVERY = 10;
	private static final int DONE_GREEN = 0xFF66DD66;

	private static @Nullable Lesson open;
	private static final List<Lesson> WAITING = new ArrayList<>();
	private static long changed, finished;
	private static KeyMapping away;
	/** The drill lesson under way, from the server. */
	private static Drill.@Nullable Card drill;

	private LessonBox() {
	}

	public static void init() {
		away = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.lesson_away", InputConstants.KEY_BACKSPACE, JaymosPowersClient.CATEGORY));
		ClientPlayNetworking.registerGlobalReceiver(Lessons.Did.TYPE, (payload, context) -> did(payload.step()));
		ClientPlayNetworking.registerGlobalReceiver(Drill.Card.TYPE, (payload, context) -> drill(payload));
		ClientTickEvents.END_CLIENT_TICK.register(LessonBox::tick);
		// (not after the hotbar: Auto HUD slides whatever hangs on that along with it, and the box went off the top of the screen)
		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT, JaymosPowers.id("lesson"), LessonBox::draw);
	}

	// ---- how far you are ----------------------------------------------------------------------------------------------

	private static String flag(LocalPlayer player, Lesson lesson) {
		return "lesson." + player.getUUID() + "." + lesson.key();
	}

	/** How often each of {@code lesson}'s steps has been done, as far as it needs. */
	public static int[] counts(LocalPlayer player, Lesson lesson) {
		int[] out = new int[lesson.steps.size()];
		String[] saved = ZFighterClientConfig.get(flag(player, lesson), "").replace(WAVED, "").split(",");
		for (int i = 0; i < out.length && i < saved.length; i++) {
			try {
				out[i] = Math.min(lesson.steps.get(i).need(), Integer.parseInt(saved[i].trim()));
			} catch (NumberFormatException e) {
				// (nothing done yet)
			}
		}
		return out;
	}

	public static boolean waved(LocalPlayer player, Lesson lesson) {
		return ZFighterClientConfig.get(flag(player, lesson), "").endsWith(WAVED);
	}

	/** Whether {@code lesson} has ever come up. */
	public static boolean met(LocalPlayer player, Lesson lesson) {
		return !ZFighterClientConfig.get(flag(player, lesson), "").isEmpty();
	}

	public static boolean done(LocalPlayer player, Lesson lesson) {
		int[] n = counts(player, lesson);
		for (int i = 0; i < n.length; i++) {
			if (n[i] < lesson.steps.get(i).need()) {
				return false;
			}
		}
		return true;
	}

	private static void save(LocalPlayer player, Lesson lesson, int[] n, boolean waved) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < n.length; i++) {
			out.append(i == 0 ? "" : ",").append(n[i]);
		}
		ZFighterClientConfig.set(flag(player, lesson), out.append(waved ? WAVED : "").toString());
	}

	/** (the Notices page) {@code lesson} from the start again, its box up. */
	public static void again(LocalPlayer player, Lesson lesson) {
		if (done(player, lesson)) {
			save(player, lesson, new int[lesson.steps.size()], false);
		} else {
			save(player, lesson, counts(player, lesson), false);
		}
		WAITING.remove(lesson);
		show(lesson);
	}

	private static void show(Lesson lesson) {
		open = lesson;
		changed = Util.getMillis();
		finished = 0L;
	}

	/** {@code what} happened: a step done ({@code fight.parry}), or a lesson run into ({@code fight}). */
	public static void did(String what) {
		LocalPlayer player = Minecraft.getInstance().player;
		int dot = what.indexOf('.');
		Lesson lesson = Lesson.of(dot < 0 ? what : what.substring(0, dot));
		if (player == null || lesson == null || waved(player, lesson) || done(player, lesson)) {
			return;
		}
		if (!met(player, lesson)) {
			save(player, lesson, new int[lesson.steps.size()], false);
		}
		int[] n = counts(player, lesson);
		boolean ticked = false;
		for (int i = 0; dot >= 0 && i < n.length; i++) {
			Step step = lesson.steps.get(i);
			if (step.id().equals(what.substring(dot + 1)) && n[i] < step.need()) {
				n[i]++;
				ticked = n[i] == step.need();
				save(player, lesson, n, false);
				changed = open == lesson ? Util.getMillis() : changed;
			}
		}
		if (open == null) {
			show(lesson);
		} else if (open != lesson && !WAITING.contains(lesson)) {
			WAITING.add(lesson);
		}
		if (open == lesson && TipCard.enabled() && ticked) {
			boolean all = done(player, lesson);
			finished = all ? Util.getMillis() : 0L;
			chime(all);
		}
	}

	// ---- what this side can see for itself -----------------------------------------------------------------------------

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			open = null;
			drill = null;
			WAITING.clear();
			return;
		}
		while (away.consumeClick()) {
			if (open != null && minecraft.gui.screen() == null) {
				if (finished == 0L) {
					save(player, open, counts(player, open), true);
					player.sendOverlayMessage(Component.translatable("lesson.jaymospowers.waved", Component.translatable("menu.jaymospowers.tab.notices")));
				}
				next();
			}
		}
		if (open != null && finished != 0L && Util.getMillis() - finished > DONE + FADE) {
			next();
		}
		if (player.tickCount < SETTLE || player.tickCount % EVERY != 0 || player.isSpectator()) {
			return;
		}
		if (com.jaymospowers.core.wounds.Downed.isDowned(player)) {
			once(player, Lesson.DOWN);
		} else if (Powers.activeId(player) != null) {
			once(player, Lesson.POWER);
		}
		if (minecraft.gui.screen() instanceof com.jaymospowers.client.wounds.BodyScreen) {
			step(player, Lesson.HURT, "look");
		}
	}

	/** {@code card} takes the box, or gives it back when it says nothing. */
	private static void drill(Drill.Card card) {
		boolean over = card.text().getString().isEmpty();
		if (!over && drill != null && !drill.text().equals(card.text())) {
			chime(false);
		}
		drill = over ? null : card;
	}

	private static void chime(boolean all) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(all ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP, all ? 1.4F : 1.2F, 0.35F));
	}

	private static void once(LocalPlayer player, Lesson lesson) {
		if (!met(player, lesson)) {
			did(lesson.key());
		}
	}

	/** A step only told of while its lesson is on, so doing it by chance before then doesn't open one. */
	public static void step(LocalPlayer player, Lesson lesson, String step) {
		if (met(player, lesson) && !done(player, lesson)) {
			did(lesson.key() + "." + step);
		}
	}

	private static void next() {
		open = null;
		finished = 0L;
		LocalPlayer player = Minecraft.getInstance().player;
		while (player != null && open == null && !WAITING.isEmpty()) {
			Lesson lesson = WAITING.removeFirst();
			if (!waved(player, lesson) && !done(player, lesson)) {
				show(lesson);
			}
		}
	}

	// ---- the box ------------------------------------------------------------------------------------------------------

	/** {@code step}'s words, with its keys as they're bound. */
	public static Component words(Lesson lesson, Step step) {
		Object[] keys = new Object[step.keys().length];
		for (int i = 0; i < keys.length; i++) {
			keys[i] = Component.keybind(step.keys()[i]);
		}
		return Component.translatable("lesson.jaymospowers." + lesson.key() + "." + step.id(), keys);
	}

	private static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player != null && drill != null) {
			drawDrill(g, minecraft.font, drill);
			return;
		}
		if (player == null || open == null || !TipCard.enabled()) {
			HudZones.rest(HudZones.RAIL, PIECE, ROW, WIDTH + 8, 46);
			return;
		}
		Font font = minecraft.font;
		int[] n = counts(player, open);
		List<List<FormattedCharSequence>> rows = new ArrayList<>();
		int lines = 0;
		for (int i = 0; i < n.length; i++) {
			List<FormattedCharSequence> row = font.split(words(open, open.steps.get(i)), WIDTH - TICK - 4);
			rows.add(row);
			lines += row.size();
		}
		long now = Util.getMillis();
		if (finished == 0L && now - changed > STAY + FADE && !WAITING.isEmpty()) {
			// (nothing's come of this one for a while: the next has its turn, and this one is back when something does)
			next();
			return;
		}
		List<FormattedCharSequence> foot = font.split(Component.translatable(finished != 0L ? "lesson.jaymospowers.done" : "lesson.jaymospowers.away",
			Component.keybind("key.jaymospowers.lesson_away")), WIDTH - 2);
		int w = WIDTH + 8, h = 15 + lines * 10 + n.length + foot.size() * 10;
		float a = finished != 0L ? 1.0F - (now - finished - DONE) / (float)FADE : 1.0F - (now - changed - STAY) / (float)FADE;
		a = minecraft.options.keyPlayerList.isDown() ? 1.0F : Math.clamp(a, 0.0F, 1.0F);
		if (a < 0.06F) {
			HudZones.rest(HudZones.RAIL, PIECE, ROW, w, h);
			return;
		}
		int[] at = HudZones.place(HudZones.RAIL, PIECE, ROW, w, h);
		if (at == null) {
			return;
		}
		int x = at[0], y = at[1];
		plate(g, font, x, y, w, h, open.title(), a);
		int ty = y + 14;
		for (int i = 0; i < n.length; i++) {
			boolean ticked = n[i] >= open.steps.get(i).need();
			box(g, x + 5, ty, ticked, a);
			for (FormattedCharSequence line : rows.get(i)) {
				g.text(font, line, x + 5 + TICK, ty, fade(ticked ? HudStyle.DIM : HudStyle.TEXT, a));
				ty += 10;
			}
			ty++;
		}
		for (FormattedCharSequence line : foot) {
			g.text(font, line, x + 5, ty, fade(finished != 0L ? DONE_GREEN : HudStyle.HINT, a));
			ty += 10;
		}
	}

	private static void drawDrill(GuiGraphicsExtractor g, Font font, Drill.Card card) {
		Component count = Component.literal(card.count() + "/" + card.need());
		boolean counted = card.need() > 1;
		List<FormattedCharSequence> rows = font.split(card.text(), WIDTH - 2);
		int w = WIDTH + 8, h = 16 + rows.size() * 10;
		int[] at = HudZones.place(HudZones.RAIL, PIECE, ROW, w, h);
		if (at == null) {
			return;
		}
		plate(g, font, at[0], at[1], w, h, card.title(), 1.0F);
		if (counted) {
			g.text(font, count, at[0] + w - 4 - font.width(count), at[1] + 3, HudStyle.TEXT);
		}
		int ty = at[1] + 14;
		for (FormattedCharSequence row : rows) {
			g.text(font, row, at[0] + 5, ty, HudStyle.TEXT);
			ty += 10;
		}
	}

	private static void plate(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, Component title, float a) {
		g.fill(x, y, x + w, y + h, fade(HudStyle.PLATE_SOFT, a));
		g.fill(x, y, x + 1, y + h, fade(HudStyle.GOLD, a));
		g.text(font, title, x + 5, y + 3, fade(HudStyle.GOLD, a));
	}

	/** A small square, green and filled once it's ticked. */
	static void box(GuiGraphicsExtractor g, int x, int y, boolean ticked, float a) {
		int rim = fade(ticked ? DONE_GREEN : HudStyle.GOLD, a);
		g.fill(x, y + 1, x + 6, y + 2, rim);
		g.fill(x, y + 6, x + 6, y + 7, rim);
		g.fill(x, y + 2, x + 1, y + 6, rim);
		g.fill(x + 5, y + 2, x + 6, y + 6, rim);
		if (ticked) {
			g.fill(x + 2, y + 3, x + 4, y + 5, rim);
		}
	}

	private static int fade(int color, float share) {
		return Math.round((color >>> 24) * share) << 24 | color & 0xFFFFFF;
	}
}
