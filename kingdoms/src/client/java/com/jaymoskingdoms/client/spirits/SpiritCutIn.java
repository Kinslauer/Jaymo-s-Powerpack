package com.jaymoskingdoms.client.spirits;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.spirits.Poses;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The spirit's cut-in (Andy's picks, 2026-12-17, after his clips): for each of a spirit's executions and the start of Two as
 * One, its keeper's screen goes over for {@link #LENGTH} ticks to its colour, streaked across, with two big blocky runes in
 * the middle (the spirit's and the act's, in our own rune letters: {@link #rune}, no real-world script), between black bars.
 * It doesn't take the camera. It is skipped as an ultimate's film is: the skip key (Jaymo's Powers' {@code skip_cinematic},
 * if it's there), a fresh press of attack or use, or being hurt. Others near by ({@link #NEAR} blocks) see only the bars, for
 * as long.
 * <p>
 * Worked out on each client from the synced {@link SpiritState}: an execution's {@link Poses#FINISH} newly shown, Two as One
 * newly on. A state already there when the keeper comes into view starts nothing.
 */
public final class SpiritCutIn {
	/** Ticks it lasts, of which the first and last ease in and out; how near (blocks) others see its bars. */
	static final float LENGTH = 30.0F, EASE = 5.0F;
	static final double NEAR = 24.0;
	/** The bars' height (share of the screen), the wash's alpha, the streaks (how many, their alpha, how fast they run). */
	static final float BARS = 0.12F, WASH = 0.6F, STREAK_ALPHA = 0.55F, STREAK_SPEED = 0.09F;
	static final int STREAKS = 16;
	/** A rune: its grid, and how much of the screen's height it stands. */
	static final int RUNE_W = 5, RUNE_H = 7;
	static final float RUNE_TALL = 0.36F;

	/** Each spirit-holder's last FINISH stamp and Two as One, by entity id (a first sighting only records). */
	private static final Map<Integer, Long> FINISHED = new HashMap<>();
	private static final Map<Integer, Boolean> AS_ONE = new HashMap<>();

	/** The cut-in on this screen: when it began (game time, or -1 for none), whether it is the keeper's own, and its runes and colour. */
	private static double start = -1.0;
	private static boolean own;
	private static int color;
	private static long runeA, runeB;
	private static boolean handsBefore = true;
	private static int hurtBefore;
	private static @org.jspecify.annotations.Nullable KeyMapping skipKey;
	private static boolean skipLooked;

	private SpiritCutIn() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(SpiritCutIn::tick);
		HudElementRegistry.addLast(JaymosKingdoms.id("spirit_cut_in"), (HudElement)SpiritCutIn::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			FINISHED.clear();
			AS_ONE.clear();
			start = -1.0;
		});
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		LocalPlayer self = minecraft.player;
		if (level == null || self == null || minecraft.isPaused()) {
			return;
		}
		long now = level.getGameTime();
		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity living) || living.distanceToSqr(self) > NEAR * NEAR * 4.0) {
				continue;
			}
			SpiritState spirit = living.getAttached(Spirits.SPIRIT);
			if (spirit == null || spirit.kind() < 0 || spirit.kind() > Spirits.QUIET) {
				continue;
			}
			long finish = spirit.pose() == Poses.FINISH ? spirit.shownAt() : -1L;
			Long was = FINISHED.put(living.getId(), finish);
			boolean asOne = spirit.toggled(SpiritState.AS_ONE);
			Boolean wasOne = AS_ONE.put(living.getId(), asOne);
			boolean executes = was != null && finish >= 0L && finish != was && now - finish < 5L;
			boolean joins = wasOne != null && asOne && !wasOne;
			if (executes || joins) {
				begin(self, living, spirit, executes ? "finish" : "as_one", now);
			}
		}
		if (now % 200L == 0L) {
			FINISHED.keySet().removeIf(id -> level.getEntity(id) == null);
			AS_ONE.keySet().removeIf(id -> level.getEntity(id) == null);
		}
		if (start < 0.0) {
			return;
		}
		if (now - start >= LENGTH) {
			start = -1.0;
			return;
		}
		if (own) {
			// skipped as an ultimate's film is
			boolean skipped = false;
			KeyMapping skip = skipKey(minecraft);
			while (skip != null && skip.consumeClick()) {
				skipped = true;
			}
			boolean hands = minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown();
			skipped |= hands && !handsBefore || self.hurtTime > hurtBefore;
			handsBefore = hands;
			hurtBefore = self.hurtTime;
			if (skipped) {
				start = -1.0;
			}
		}
	}

	private static void begin(LocalPlayer self, LivingEntity keeper, SpiritState spirit, String act, long now) {
		boolean mine = keeper == self;
		if (!mine && (start >= 0.0 && own || keeper.distanceToSqr(self) > NEAR * NEAR || !(keeper instanceof Player))) {
			return;
		}
		start = now;
		own = mine;
		color = GrueClient.tint(keeper, SpiritArms.mix(Spirits.of(spirit.kind()).color()));
		runeA = Crystal.mix(spirit.kind() + 1L, 0x52554EL);
		runeB = Crystal.mix(act.hashCode(), spirit.kind());
		// held hands and hurts from before it don't skip it
		handsBefore = true;
		hurtBefore = self.hurtTime;
		KeyMapping skip = skipKey(Minecraft.getInstance());
		while (skip != null && skip.consumeClick()) {
		}
	}

	/** Jaymo's Powers' skip key for films, if it is in the game. */
	private static @org.jspecify.annotations.Nullable KeyMapping skipKey(Minecraft minecraft) {
		if (!skipLooked) {
			skipLooked = true;
			for (KeyMapping key : minecraft.options.keyMappings) {
				if ("key.jaymospowers.skip_cinematic".equals(key.getName())) {
					skipKey = key;
				}
			}
		}
		return skipKey;
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (start < 0.0 || minecraft.level == null) {
			return;
		}
		float age = (float)(minecraft.level.getGameTime() + delta.getGameTimeDeltaPartialTick(false) - start);
		if (age < 0.0F || age >= LENGTH) {
			return;
		}
		float in = Mth.clamp(Math.min(age, LENGTH - age) / EASE, 0.0F, 1.0F);
		in = in * in * (3.0F - 2.0F * in);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (own) {
			// the wash in its colour, darkened, and streaks of its light running across
			graphics.fill(0, 0, w, h, ARGB.color((int)(WASH * in * 255.0F), ARGB.scaleRGB(color, 0.25F)));
			int edge = Crystal.edgeOf(color, 0.5F);
			for (int i = 0; i < STREAKS; i++) {
				long r = Crystal.mix(i, 0x5743EAL);
				float y = ((r & 0xFFFF) / 65535.0F) * h;
				float thick = 1.0F + ((r >>> 16) & 3);
				float len = w * (0.15F + 0.45F * (((r >>> 20) & 0xFF) / 255.0F));
				float speed = STREAK_SPEED * (0.6F + (((r >>> 28) & 0xFF) / 255.0F));
				float x = (float)(((((r >>> 36) & 0xFFFF) / 65535.0F) - age * speed) % 1.0F);
				if (x < 0.0F) {
					x += 1.0F;
				}
				int left = (int)(x * (w + len) - len);
				graphics.fill(left, (int)y, (int)(left + len), (int)(y + thick), ARGB.color((int)(STREAK_ALPHA * in * 255.0F), edge));
			}
			// the two runes, sliding in from either side
			int cell = Math.max(2, (int)(h * RUNE_TALL / RUNE_H));
			int runeW = cell * RUNE_W, gap = cell * 2;
			int top = (h - cell * RUNE_H) / 2;
			int slide = (int)((1.0F - in) * w * 0.25F);
			int glyph = ARGB.color((int)(in * 255.0F), Crystal.edgeOf(color, 0.75F));
			int shadow = ARGB.color((int)(in * 160.0F), ARGB.scaleRGB(color, 0.15F));
			int leftX = w / 2 - gap / 2 - runeW - slide, rightX = w / 2 + gap / 2 + slide;
			rune(graphics, runeA, leftX + cell / 3, top + cell / 3, cell, shadow);
			rune(graphics, runeB, rightX + cell / 3, top + cell / 3, cell, shadow);
			rune(graphics, runeA, leftX, top, cell, glyph);
			rune(graphics, runeB, rightX, top, cell, glyph);
		}
		int bar = (int)(h * BARS * in);
		graphics.fill(0, 0, w, bar, 0xFF000000);
		graphics.fill(0, h - bar, w, h, 0xFF000000);
	}

	/** Draws the rune of {@code seed} at ({@code x}, {@code y}), {@code cell} pixels a square. */
	private static void rune(GuiGraphicsExtractor graphics, long seed, int x, int y, int cell, int color) {
		boolean[] on = rune(seed);
		for (int row = 0; row < RUNE_H; row++) {
			for (int col = 0; col < RUNE_W; col++) {
				if (on[row * RUNE_W + col]) {
					graphics.fill(x + col * cell, y + row * cell, x + (col + 1) * cell, y + (row + 1) * cell, color);
				}
			}
		}
	}

	/** Strokes a rune may carry beside its stem: cells as {col, row} pairs on the {@link #RUNE_W} by {@link #RUNE_H} grid. */
	private static final int[][] STROKES = {
		{0, 0, 1, 0, 3, 0, 4, 0}, // a bar over the top
		{3, 1, 4, 0}, // a branch up to the right
		{1, 1, 0, 0}, // a branch up to the left
		{3, 3, 4, 3, 4, 4}, // an arm out right, hooked down
		{1, 3, 0, 3, 0, 2}, // an arm out left, hooked up
		{3, 6, 4, 6, 4, 5}, // a foot to the right
		{1, 6, 0, 6, 0, 5}, // a foot to the left
		{3, 4, 4, 5}, // a branch down to the right
		{3, 1, 4, 1, 4, 2, 3, 2}, // a closed loop at the top right
		{0, 1, 0, 2}, // a tick at the left
		{1, 5, 0, 4}, // a branch down to the left
		{3, 3, 4, 2, 4, 1}, // a hook up from the middle
	};

	/** The cells of the rune of {@code seed}: a stem down the middle and three strokes chosen by the seed. */
	static boolean[] rune(long seed) {
		boolean[] on = new boolean[RUNE_W * RUNE_H];
		for (int row = 0; row < RUNE_H; row++) {
			on[row * RUNE_W + RUNE_W / 2] = true;
		}
		long h = seed;
		int picked = 0;
		for (int tries = 0; picked < 3 && tries < 12; tries++) {
			h = Crystal.mix(h, tries);
			int[] stroke = STROKES[(int)Math.floorMod(h, (long)STROKES.length)];
			if (on[stroke[1] * RUNE_W + stroke[0]] && stroke.length == 2) {
				continue;
			}
			for (int i = 0; i < stroke.length; i += 2) {
				on[stroke[i + 1] * RUNE_W + stroke[i]] = true;
			}
			picked++;
		}
		return on;
	}
}
