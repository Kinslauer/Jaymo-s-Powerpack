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
 */
public final class FeathersHud {
	/** Pixels for each point, the bar's height, a pip's size and the gaps. */
	static final int UNIT = 4, H = 5, PIP = 5, GAP = 2, PIPS_GAP = 5;
	/** How long (ticks) the bar flashes after a spend, stays after it's whole, and stays when what holds it back changes; its fade (per tick). */
	private static final int FLASH_TICKS = 6, LINGER = 20, NOTICE = 100;
	private static final float FADE = 0.12F;
	private static final int FULL = 0xFF7FD46B, LOW = 0xFFE8B84A, SPENT = 0xFF8C8C84, STRAIN = 0xFFC83A32, BONUS = 0xFFFFD54A, FLASH = 0xFFFFFFFF;
	private static final int CHAR = 0xFF2B1A14, EMBER = 0xFFE8641E, GLOW = 0xFFFFB347, WATER = 0xFF1F4F8F, WAVE = 0xFF6FB4EC;
	private static final int GNAWED = 0xFF3A2A18, CRUMB = 0xFF8A6538, FROST = 0xFFDFF4FF, FROZEN = 0xFF8FC6E0;
	/** A pip's colour by discipline (Arms, Ki, Arcana), and a spent one's. */
	private static final int[] PIPS = {0xFFB4B4BC, 0xFFE8B028, 0xFF9CC8FF};
	private static final int PIP_SPENT = 0xFF3A3A40;
	private static final String ID = "jaymospowers:stamina";
	private static final int ROW = 4;

	private static int lastSpendable = -1, lastHeld = -1, flash, hold;
	private static float alpha;

	private FeathersHud() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, JaymosPowers.id("stamina"), FeathersHud::render);
		ClientTickEvents.END_CLIENT_TICK.register(FeathersHud::tick);
	}

	private static int blocks(LocalPlayer player) {
		Integer blocks = player.getAttached(PassiveBlocks.STATE);
		return blocks == null ? 0x3FF : blocks;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			lastSpendable = lastHeld = -1;
			alpha = 0.0F;
			hold = flash = 0;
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
		int held = view.heat() | view.water() << 5 | view.hunger() << 10 | (view.cold() ? 1 << 16 : 0);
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
			|| com.jaymospowers.combat.Tempo.shaky(player)) {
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
		int barW = view.max() * UNIT;
		int w = barW + 2 + (count == 0 ? 0 : PIPS_GAP + count * (PIP + GAP) - GAP);
		if (alpha <= 0.01F) {
			HudZones.rest(HudZones.FOCUS, ID, ROW, w, H + 2);
			return;
		}
		int[] at = HudZones.place(HudZones.FOCUS, ID, ROW, w, H + 2);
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
		fill(graphics, x, y, view.feathers() * UNIT, H, color);
		if (view.strain() > 0) {
			fill(graphics, x, y, Math.min(view.strain(), view.max()) * UNIT, H, STRAIN);
		}
		if (view.bonus() > 0) {
			fill(graphics, x, y, Math.min(view.bonus(), view.max()) * UNIT, 2, BONUS);
		}
		// what you can't use, at the end: hunger, water, heat
		int from = x + view.cap() * UNIT;
		hunger(graphics, from, y, view.hunger() * UNIT);
		from += view.hunger() * UNIT;
		water(graphics, from, y, view.water() * UNIT, ticks);
		from += view.water() * UNIT;
		heat(graphics, from, y, view.heat() * UNIT, ticks);
		if (view.cold()) {
			frost(graphics, x, y, view.cap() * UNIT);
		}
		int px = x + barW + 1 + PIPS_GAP;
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
