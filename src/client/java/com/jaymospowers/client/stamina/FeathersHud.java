package com.jaymospowers.client.stamina;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.combat.PassiveBlocks;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/**
 * The one stamina bar ({@link Feathers}) and, right of it, the pips of your poise ({@link PassiveBlocks}), over the hotbar
 * (the focus band). It shows while it isn't whole, while a pip is spent, and for {@link #NOTICE} ticks whenever what holds
 * it back changes; then it fades.
 * <p>
 * Andy (2026-11-30): "any reduction should be visible, in the form of a burned or frozen or waterlogged bar. so the player
 * doesnt feel handicapped for no reason and can go fix it." So what you can't use stays on the bar, at its end, looking like
 * what took it: charred and glowing (heat), waterlogged (drowned lungs), gnawed empty (hunger). In the cold, which slows
 * the refill, the bar frosts over. Gold is a power's bonus, red is strain, pale is run dry.
 * <p>
 * Andy (2026-12-15, "what is blocking my wind?"): the looks alone didn't say what they were. So while anything holds the bar
 * back, a small picture of it sits right of the bar (a drumstick, a drop, a flame, a snowflake), and each time one starts its
 * word shows under the bar for {@link #NOTICE} ticks. While a quarter or more is held back the bar stays up.
 * <p>
 * (2026-12-24, after the INFERNO devlogs Andy shared) What a dodge or a blow just took stays pale for {@link #TRAIL_HOLD}
 * ticks and then drains, so you see what the move cost; what a perfect dodge gives back ({@code Dodge.Perfect}) glows gold.
 */
public final class FeathersHud {
	/** Pixels for each point at the old size (Feathers.SCALE points now share them: same length as before, Andy 2026-12-17), the bar's height, a pip's size and the gaps. */
	static final int UNIT = 4, H = 5, PIP = 5, GAP = 2, PIPS_GAP = 5;
	/** How long (ticks) the bar flashes after a spend, stays after it's whole, and stays when what holds it back changes; its fade (per tick). */
	private static final int FLASH_TICKS = 6, LINGER = 20, NOTICE = 100;
	private static final float FADE = 0.12F;
	private static final int FULL = 0xFF7FD46B, LOW = 0xFFE8B84A, SPENT = 0xFF8C8C84, STRAIN = 0xFFC83A32, BONUS = 0xFFFFD54A, FLASH = 0xFFFFFFFF;
	private static final int CHAR = 0xFF2B1A14, EMBER = 0xFFE8641E, GLOW = 0xFFFFB347, WATER = 0xFF1F4F8F, WAVE = 0xFF6FB4EC;
	private static final int GNAWED = 0xFF3A2A18, CRUMB = 0xFF8A6538, FROST = 0xFFDFF4FF, FROZEN = 0xFF8FC6E0;
	/** Wounds' part: dried blood, a fresh drop running down it. */
	private static final int SCAB = 0xFF4A1412, BLOOD = 0xFFA8201C, LINEN = 0xFFE6DCC8;
	/** A pip's colour by discipline (Arms, Ki, Arcana), and a spent one's. */
	private static final int[] PIPS = {0xFFB4B4BC, 0xFFE8B028, 0xFF9CC8FF};
	private static final int PIP_SPENT = 0xFF3A3A40;
	private static final String ID = "jaymospowers:stamina";
	private static final int ROW = 4;
	/** A cause's picture (5 x 5), the gap before the first and between them; the word line's height under the bar. */
	private static final int ICON = 5, ICONS_GAP = 3, ICON_GAP = 2, WORD_H = 10;
	/** The causes, in the order their pictures sit: hunger, drowned lungs, heat, cold, wounds. */
	private static final int HUNGER = 0, WATER_C = 1, HEAT = 2, COLD = 3, WOUNDS = 4, CAUSES = 5;
	private static final String[] WORDS = {"hunger", "water", "heat", "cold", "wounds"};
	/** The pictures: one string a row, '#' the main colour, '+' the light one. */
	private static final String[][] ICONS = {
		{".##..", "####.", "####.", ".##+.", "....+"},
		{"..#..", ".###.", "##+##", "#+###", ".###."},
		{"..#..", ".##..", ".#+#.", "#+++#", ".###."},
		{"#.#.#", ".###.", "##+##", ".###.", "#.#.#"},
		{"..#..", "..#..", ".###.", "##+##", ".###."}};
	private static final int[][] ICON_COLORS = {{0xFFB07A44, 0xFFEDE3D0}, {WAVE, FROST}, {EMBER, GLOW}, {FROZEN, FROST}, {BLOOD, LINEN}};

	private static int lastSpendable = -1, flash, hold;
	private static long lastHeld = -1L;
	/** Ticks left on each cause's word, and whether each held the bar back last tick. */
	private static final int[] word = new int[CAUSES];
	private static final boolean[] had = new boolean[CAUSES];
	private static float alpha;
	/** A spend of this many points at once leaves a trail (sprinting's slow drain doesn't); how long it holds, and the share of it that goes each tick after. */
	private static final int TRAIL_FROM = 3, TRAIL_HOLD = 8;
	private static final float TRAIL_EASE = 0.25F;
	/** How long what a perfect dodge gave back glows (ticks). */
	private static final int REGAIN_TICKS = 16;
	private static final int TRAIL = 0xFFF3E3C2;
	/** Where the trail ends (points), last tick's points, the hold left; the points given back and the glow left. */
	private static float trail;
	private static int lastFeathers = -1, trailHold, regained, regainLeft;

	private FeathersHud() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, JaymosPowers.id("stamina"), FeathersHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(FeathersHud::tick);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.stamina.Dodge.Perfect.TYPE, (payload, context) -> {
			regained = payload.regained();
			regainLeft = REGAIN_TICKS;
			hold = Math.max(hold, REGAIN_TICKS + LINGER);
		});
	}

	private static int blocks(LocalPlayer player) {
		Integer blocks = player.getAttached(PassiveBlocks.STATE);
		return blocks == null ? 0x3FF : blocks;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			lastSpendable = -1;
			lastHeld = -1L;
			alpha = 0.0F;
			hold = flash = 0;
			lastFeathers = -1;
			trailHold = regainLeft = 0;
			java.util.Arrays.fill(word, 0);
			java.util.Arrays.fill(had, false);
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		flash = Math.max(0, flash - 1);
		hold = Math.max(0, hold - 1);
		Feathers.View view = Feathers.view(player);
		int spendable = view.spendable();
		if (lastSpendable >= 0 && spendable < lastSpendable) {
			flash = FLASH_TICKS;
		}
		lastSpendable = spendable;
		int feathers = view.feathers();
		if (lastFeathers >= 0 && lastFeathers - feathers >= TRAIL_FROM) {
			trail = Math.max(trail, lastFeathers);
			trailHold = TRAIL_HOLD;
		} else if (trailHold > 0) {
			trailHold--;
		} else {
			trail -= Math.max(1.0F, (trail - feathers) * TRAIL_EASE);
		}
		trail = Mth.clamp(trail, feathers, Math.max(feathers, view.cap()));
		lastFeathers = feathers;
		regainLeft = Math.max(0, regainLeft - 1);
		boolean[] now = causes(view);
		for (int c = 0; c < CAUSES; c++) {
			word[c] = now[c] && !had[c] && lastHeld >= 0 ? NOTICE : now[c] ? Math.max(0, word[c] - 1) : 0;
			had[c] = now[c];
		}
		long held = view.heat() | (long)view.water() << 7 | (long)view.hunger() << 14 | (view.cold() ? 1L << 21 : 0L) | (long)view.wounds() << 22;
		if (held != lastHeld) {
			// (joining with nothing held back isn't news)
			if (lastHeld >= 0 || held != 0) {
				hold = Math.max(hold, NOTICE);
			}
			lastHeld = held;
		}
		int packed = blocks(player);
		boolean pip = false;
		for (int s = 0; s < PassiveBlocks.MAX; s++) {
			pip |= PassiveBlocks.slot(packed, s) >= 0 && PassiveBlocks.used(packed, s);
		}
		if (view.feathers() < view.cap() || view.bonus() < view.bonusCap() || view.strain() > 0 || view.exhausted() || pip
			|| com.jaymospowers.combat.Tempo.shaky(player) || (view.heat() + view.water() + view.hunger() + view.wounds()) * 4 >= view.max()) {
			hold = Math.max(hold, LINGER);
		}
		alpha = Mth.clamp(alpha + (hold > 0 ? FADE : -FADE), 0.0F, 1.0F);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || player.isCreative() || player.isSpectator()) {
			return;
		}
		Feathers.View view = Feathers.view(player);
		int packed = blocks(player), count = 0;
		for (int s = 0; s < PassiveBlocks.MAX; s++) {
			count += PassiveBlocks.slot(packed, s) >= 0 ? 1 : 0;
		}
		int barW = px(view.max());
		boolean[] causes = causes(view);
		int icons = 0;
		boolean words = false;
		for (int c = 0; c < CAUSES; c++) {
			icons += causes[c] ? 1 : 0;
			words |= causes[c] && word[c] > 0;
		}
		int iconsW = icons == 0 ? 0 : ICONS_GAP + icons * (ICON + 2 + ICON_GAP) - ICON_GAP;
		int w = barW + 2 + iconsW + (count == 0 ? 0 : PIPS_GAP + count * (PIP + GAP) - GAP);
		int h = H + 2 + (words ? WORD_H : 0);
		if (alpha <= 0.01F) {
			HudZones.rest(HudZones.FOCUS, ID, ROW, w, h);
			return;
		}
		int[] at = HudZones.place(HudZones.FOCUS, ID, ROW, w, h);
		if (at == null) {
			return;
		}
		int x = at[0] + 1, y = at[1] + 1, ticks = player.tickCount;
		if (view.exhausted()) {
			// out of breath: it trembles
			x += ticks % 3 - 1;
		}
		boolean shaky = com.jaymospowers.combat.Tempo.shaky(player);
		if (shaky) {
			// a shaky block (combat.Tempo): the bar trembles, edged in red, while no guard can come up
			x += ticks % 2 == 0 ? 1 : -1;
		}
		fill(graphics, x - 1, y - 1, barW + 2, H + 2, shaky ? STRAIN : HudStyle.PLATE);
		fill(graphics, x, y, barW, H, HudStyle.TRACK);
		int color = view.exhausted() ? SPENT : flash > 0 && flash % 2 == 0 ? FLASH
			: view.shortOfBreath() ? LOW : view.cold() ? FROZEN : FULL;
		int full = px(view.feathers());
		fill(graphics, x, y, full, H, color);
		fill(graphics, x + full, y, Math.round(trail * UNIT / Feathers.SCALE) - full, H, TRAIL);
		if (regainLeft > 0) {
			int from = px(Math.max(0, view.feathers() - regained));
			fill(graphics, x + from, y, full - from, H, ARGB.multiplyAlpha(BONUS, Math.min(1.0F, regainLeft / (REGAIN_TICKS * 0.5F))));
		}
		if (view.strain() > 0) {
			fill(graphics, x, y, px(Math.min(view.strain(), view.max())), H, STRAIN);
		}
		if (view.bonus() > 0) {
			fill(graphics, x, y, px(Math.min(view.bonus(), view.max())), 2, BONUS);
		}
		// what you can't use, at the end: wounds, hunger, water, heat
		// (each part from where the last ended, so the thinner slices leave no gaps)
		int a = view.cap(), b = a + view.wounds(), c2 = b + view.hunger(), d = c2 + view.water();
		wounds(graphics, x + px(a), y, px(b) - px(a), ticks);
		hunger(graphics, x + px(b), y, px(c2) - px(b));
		water(graphics, x + px(c2), y, px(d) - px(c2), ticks);
		heat(graphics, x + px(d), y, px(d + view.heat()) - px(d), ticks);
		if (view.cold()) {
			frost(graphics, x, y, px(view.cap()));
		}
		// what holds it back, by name: a picture each, and the word of any that just started under the bar
		int px = x + barW + 1;
		StringBuilder said = new StringBuilder();
		for (int c = 0; c < CAUSES; c++) {
			if (!causes[c]) {
				continue;
			}
			px += c == firstCause(causes) ? ICONS_GAP : ICON_GAP;
			fill(graphics, px, y - 1, ICON + 2, ICON + 2, HudStyle.PLATE);
			icon(graphics, px + 1, y, c);
			px += ICON + 2;
			if (word[c] > 0) {
				said.append(said.isEmpty() ? "" : ", ").append(net.minecraft.network.chat.Component
					.translatable("hud.jaymospowers.stamina." + WORDS[c]).getString());
			}
		}
		if (!said.isEmpty() && alpha > 0.1F) {
			HudStyle.centred(graphics, Minecraft.getInstance().font, net.minecraft.network.chat.Component.literal(said.toString()),
				x + barW / 2, y + H + 2, ARGB.multiplyAlpha(HudStyle.DIM, alpha));
		}
		px += PIPS_GAP;
		for (int s = 0; s < PassiveBlocks.MAX; s++) {
			int kind = PassiveBlocks.slot(packed, s);
			if (kind < 0) {
				continue;
			}
			fill(graphics, px - 1, y - 1, PIP + 2, PIP + 2, HudStyle.PLATE);
			fill(graphics, px, y, PIP, PIP, PassiveBlocks.used(packed, s) ? PIP_SPENT : PIPS[Math.min(kind, PIPS.length - 1)]);
			px += PIP + GAP;
		}
	}

	/** Pixels for {@code points} of the bar: {@link #UNIT} for each {@link Feathers#SCALE} points. */
	private static int px(int points) {
		return Math.round(points * (float)UNIT / Feathers.SCALE);
	}

	/** Which causes hold the bar back now (hunger, drowned lungs, heat, cold). */
	private static boolean[] causes(Feathers.View view) {
		return new boolean[] {view.hunger() > 0, view.water() > 0, view.heat() > 0, view.cold(), view.wounds() > 0};
	}

	private static int firstCause(boolean[] causes) {
		for (int c = 0; c < CAUSES; c++) {
			if (causes[c]) {
				return c;
			}
		}
		return -1;
	}

	/** A cause's little picture, from {@link #ICONS}. */
	private static void icon(GuiGraphicsExtractor graphics, int x, int y, int cause) {
		String[] rows = ICONS[cause];
		for (int r = 0; r < rows.length; r++) {
			for (int i = 0; i < rows[r].length(); i++) {
				char ch = rows[r].charAt(i);
				if (ch != '.') {
					fill(graphics, x + i, y + r, 1, 1, ICON_COLORS[cause][ch == '+' ? 1 : 0]);
				}
			}
		}
	}

	/** Charred black, embers crawling in it and a glow where it burns into what's left. */
	private static void heat(GuiGraphicsExtractor graphics, int x, int y, int w, int ticks) {
		if (w <= 0) {
			return;
		}
		fill(graphics, x, y, w, H, CHAR);
		for (int i = 0; i < w; i += 2) {
			int roll = (i * 37 + ticks / 5 * 11) % 13;
			if (roll < 4) {
				fill(graphics, x + i, y + (i * 5 + roll) % H, 1, 1, roll == 0 ? GLOW : EMBER);
			}
		}
		fill(graphics, x, y, 1, H, ticks / 4 % 2 == 0 ? EMBER : GLOW);
	}

	/** Deep water, a wave running along it and a bubble rising. */
	private static void water(GuiGraphicsExtractor graphics, int x, int y, int w, int ticks) {
		if (w <= 0) {
			return;
		}
		fill(graphics, x, y, w, H, WATER);
		for (int i = 0; i < w; i++) {
			fill(graphics, x + i, y + ((i + ticks / 4) / 2 % 2), 1, 1, WAVE);
		}
		fill(graphics, x + w / 2, y + H - 1 - ticks / 6 % (H - 1), 1, 1, FROST);
	}

	/** (Andy's Kingdom Come pick m6) Held back by wounds: dried blood, and a fresh drop running down it now and then. */
	private static void wounds(GuiGraphicsExtractor graphics, int x, int y, int w, int ticks) {
		if (w <= 0) {
			return;
		}
		fill(graphics, x, y, w, H, SCAB);
		for (int i = 1; i < w; i += 4) {
			fill(graphics, x + i, y + (i * 3) % H, 1, 1, BLOOD);
		}
		int drip = ticks / 3 % (H * 4);
		if (drip < H) {
			fill(graphics, x + w / 2, y + drip, 1, 1, BLOOD);
		}
	}

	/** Gnawed away: dark, with crumbs left in it. */
	private static void hunger(GuiGraphicsExtractor graphics, int x, int y, int w) {
		if (w <= 0) {
			return;
		}
		fill(graphics, x, y, w, H, GNAWED);
		for (int i = 0; i < w; i += 3) {
			fill(graphics, x + i, y + i / 3 * 2 % H, 1, 1, CRUMB);
		}
	}

	/** Rime along the top, icicles hanging from it. */
	private static void frost(GuiGraphicsExtractor graphics, int x, int y, int w) {
		for (int i = 0; i < w; i++) {
			int deep = i % 7 == 2 ? 3 : i % 5 == 0 ? 2 : 1;
			fill(graphics, x + i, y, 1, deep, FROST);
		}
	}

	private static void fill(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int color) {
		if (w > 0) {
			graphics.fill(x, y, x + w, y + h, ARGB.multiplyAlpha(color, alpha));
		}
	}
}
