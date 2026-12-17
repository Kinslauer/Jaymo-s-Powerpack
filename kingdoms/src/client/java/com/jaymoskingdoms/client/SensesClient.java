package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Noticers;
import com.jaymoskingdoms.Senses;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/**
 * (0.7.111) The awareness gauge ({@link Senses}): a small eye at the top middle. It fills (from the bottom) as the nearest
 * monster that is noticing you gets close to spotting you, opens red when one has spotted you, and half-closes (amber) while
 * one searches for where you went. The server sends its state a few times a second, only when it changes; the eye fades in
 * and out here. The sheet {@code textures/gui/awareness_eye.png} (made by {@code tools/gen_items.py}) has four 16x16
 * frames: empty, half-closed, open, full.
 * <p>(Medieval picks, Hearing) The stealth meter round it ({@link Senses.Meter}), bars and icons only: on the left how far
 * your noise carries (a bar to {@link #NOISE_FULL} blocks, pale, then amber, then red) with a mouth below it while you
 * whisper, talk or shout; on the right how lit you are (a bar to full light) with a drop of blood below it while you bleed.
 * It shows while the eye does, while you sneak, bleed or talk. Its icons are {@code textures/gui/stealth_meter.png}
 * ({@code tools/gen_items.py}): six 8x8 frames, noise, light, blood, whisper, talk, shout.
 * <p>The eye and the meter fade out while the view is zoomed in (Ok Zoomer, a spyglass, a drawn bow), like Powers' aim
 * crosshair shrinks: the camera's FOV over the FOV setting, fully shown at {@link #ZOOM_SHOWN}, gone by {@link #ZOOM_GONE}.
 */
public final class SensesClient {
	/** The eye's size (pixels). */
	static final int SIZE = 16;
	/** How fast it fades in and out (per tick). */
	static final float FADE = 0.12F;
	private static final Identifier EYE = JaymosKingdoms.id("textures/gui/awareness_eye.png");
	private static final int FRAMES = 4, EMPTY = 0, HALF = 1, OPEN = 2, FULL = 3;

	/** The meter: a side's width (an 8 pixel icon, a gap, a 3 pixel bar, a gap), and its icons' sheet. */
	static final int ICON = 8, BAR = 3, SIDE = ICON + 1 + BAR + 2;
	/** The noise bar is full at this many blocks; it turns amber and red past these. */
	static final int NOISE_FULL = 44, NOISE_AMBER = 10, NOISE_RED = 24;
	static final int NOISE_PALE_RGB = 0xD8D8D8, NOISE_AMBER_RGB = 0xE0A030, NOISE_RED_RGB = 0xD04030, LIGHT_RGB = 0xF2D27A, BAR_BACK = 0x80000000;
	private static final Identifier METER = JaymosKingdoms.id("textures/gui/stealth_meter.png");
	private static final int METER_FRAMES = 8, SOUND = 0, SUN = 1, BLOOD = 2, MOUTH = 3, ABOVE = 6, KNOWN = 7;
	/** (u4) How long (ticks) the part that gave you away flashes, and how fast it blinks (ticks a beat). */
	static final int FLASH_TICKS = 40, BLINK = 5;
	/** (u1) The noticers' ticks: the strip's half width under the eye (pixels; straight behind you is at its ends), a tick's size. */
	static final int STRIP = 30, TICK = 3;
	static final int TICK_WHITE = 0xF0F0F0, TICK_AMBER = 0xE0A030, TICK_RED = 0xD04030;
	/** (u2) The rising tone: the least ticks between two, its pitch at empty and full, its volume. */
	static final int TONE_GAP = 6;
	static final float TONE_LOW = 0.7F, TONE_HIGH = 1.5F, TONE_VOLUME = 0.22F;
	/** Zoom (camera FOV over the FOV setting) at which the eye and meter start to fade, and at which they're gone. */
	static final float ZOOM_SHOWN = 0.97F, ZOOM_GONE = 0.8F;

	/** What the server last said (and a goblin village's suspicion of your disguise), and how visible the eye is now and a tick ago. */
	private static int state, fill, suspicion;
	private static float alpha, lastAlpha;
	/** The meter as last sent, and how visible it is. */
	private static int noise, light, voice;
	private static boolean bleeding;
	private static float meterAlpha, lastMeterAlpha;
	/** (u1) Who's noticing you, as last sent ({@link Noticers.Seen}). */
	private static int[] noticerIds = new int[0];
	private static byte[] noticerStates = new byte[0], noticerFills = new byte[0];
	/** (u4) What gave you away, and the ticks it still flashes. */
	private static int flashCause = -1, flashLeft;
	/** (u2) The gauge at the last tick, and ticks since the last rising tone. */
	private static int lastState, lastFill, sinceTone = 99;

	private SensesClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Senses.Gauge.TYPE, (payload, context) -> context.client().execute(() -> {
			state = payload.state();
			fill = payload.fill();
		}));
		ClientPlayNetworking.registerGlobalReceiver(Senses.Suspicion.TYPE, (payload, context) -> context.client().execute(() -> suspicion = payload.fill()));
		ClientPlayNetworking.registerGlobalReceiver(Senses.Meter.TYPE, (payload, context) -> context.client().execute(() -> {
			noise = payload.noise();
			light = payload.light();
			bleeding = payload.bleeding();
			voice = payload.voice();
		}));
		ClientPlayNetworking.registerGlobalReceiver(Noticers.Seen.TYPE, (payload, context) -> context.client().execute(() -> {
			noticerIds = payload.ids();
			noticerStates = payload.states();
			noticerFills = payload.fills();
		}));
		ClientPlayNetworking.registerGlobalReceiver(Noticers.Spotted.TYPE, (payload, context) -> context.client().execute(() -> {
			flashCause = payload.cause();
			flashLeft = FLASH_TICKS;
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			noticerIds = new int[0];
			noticerStates = noticerFills = new byte[0];
			flashCause = -1;
			flashLeft = 0;
			lastState = lastFill = 0;
			state = fill = suspicion = 0;
			alpha = lastAlpha = 0.0F;
			noise = light = voice = 0;
			bleeding = false;
			meterAlpha = lastMeterAlpha = 0.0F;
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			lastAlpha = alpha;
			alpha = state > 0 || suspicion > 0 ? Math.min(1.0F, alpha + FADE) : Math.max(0.0F, alpha - FADE);
			lastMeterAlpha = meterAlpha;
			boolean shown = state > 0 || bleeding || voice > 0 || minecraft.player != null && minecraft.player.isShiftKeyDown();
			meterAlpha = shown || flashLeft > 0 ? Math.min(1.0F, meterAlpha + FADE) : Math.max(0.0F, meterAlpha - FADE);
			if (flashLeft > 0) {
				flashLeft--;
			}
			sounds(minecraft);
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("awareness"), SensesClient::hud);
		// (ey-dev) an operator spectating an NPC sees its eyes
		NpcEyesClient.register();
		// an operator spectating sees what the villagers round them make of their surroundings (Surroundings)
		ScanViewClient.register();
		// a spectator's lock-on holds the dev views on one NPC
		DevFocusClient.register();
	}

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float clear = zoomClear(minecraft);
		float a = Mth.lerp(partial, lastAlpha, alpha) * clear;
		float m = Mth.lerp(partial, lastMeterAlpha, meterAlpha) * clear;
		if (a <= 0.01F && m <= 0.01F || minecraft.player == null || minecraft.player.isSpectator()) {
			return;
		}
		// the top middle, under the boss bars and the experience meter; the meter's sides either side of the eye
		// (the noticers' ticks and the why-seen marks go under the eye)
		int[] at = HudZones.place(HudZones.TOP, "jaymoskingdoms:awareness_eye", 10, SIZE + 2 * SIDE, SIZE + 6 + ICON);
		if (at == null) {
			return;
		}
		if (m > 0.01F) {
			meter(graphics, at[0], at[1], m);
		}
		if (a <= 0.01F) {
			return;
		}
		ticks(graphics, minecraft, at[0] + SIDE + SIZE / 2, at[1] + SIZE + 2, a, partial);
		int x = at[0] + SIDE, y = at[1];
		int color = ARGB.white(a);
		switch (state) {
			case Senses.SPOTTED -> frame(graphics, OPEN, x, y, color);
			case Senses.SEARCHING -> frame(graphics, HALF, x, y, color);
			default -> {
				frame(graphics, EMPTY, x, y, color);
				// (the fill rises from the bottom of the full eye)
				int h = Mth.clamp(Math.round(SIZE * Math.max(fill, suspicion) / (float) Senses.FILL_STEPS), 0, SIZE);
				if (h > 0) {
					graphics.blit(RenderPipelines.GUI_TEXTURED, EYE, x, y + SIZE - h, 0.0F, (float) (FULL * SIZE + SIZE - h), SIZE, h, SIZE, SIZE * FRAMES, color);
				}
			}
		}
	}

	/**
	 * (Andy's stealth pick u2) A soft rising tone while anyone's filling (higher the fuller), a sharp sting when you're
	 * spotted, a falling note when they give up on you. Note-block tones through the interface, so only you hear them.
	 */
	private static void sounds(Minecraft minecraft) {
		if (minecraft.player == null || minecraft.player.isSpectator()) {
			lastState = state;
			lastFill = fill;
			return;
		}
		sinceTone++;
		var sounds = minecraft.getSoundManager();
		int now = Math.max(fill, suspicion);
		if (state == Senses.SPOTTED && lastState != Senses.SPOTTED) {
			// the sting
			sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.9F, 0.45F));
			sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASEDRUM.value(), 0.8F, 0.5F));
		} else if (state == Senses.NOTICING && now > lastFill && sinceTone >= TONE_GAP) {
			float pitch = TONE_LOW + (TONE_HIGH - TONE_LOW) * Math.min(1.0F, now / (float) Senses.FILL_STEPS);
			sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_FLUTE.value(), pitch, TONE_VOLUME));
			sinceTone = 0;
		} else if (state == Senses.IDLE && now == 0 && (lastState == Senses.NOTICING || lastState == Senses.SEARCHING)) {
			// they've given up: a falling note
			sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_FLUTE.value(), 0.9F, TONE_VOLUME));
			sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_FLUTE.value(), 0.6F, TONE_VOLUME * 0.8F));
		}
		lastState = state;
		lastFill = state == Senses.NOTICING ? now : 0;
	}

	/** 1 unzoomed, falling to 0 as the view zooms in from {@link #ZOOM_SHOWN} to {@link #ZOOM_GONE}. */
	private static float zoomClear(Minecraft minecraft) {
		float fov = minecraft.gameRenderer.mainCamera().getFov();
		float base = minecraft.options.fov().get();
		if (fov <= 1.0F || base <= 1.0F) {
			return 1.0F;
		}
		return Mth.clamp((fov / base - ZOOM_GONE) / (ZOOM_SHOWN - ZOOM_GONE), 0.0F, 1.0F);
	}

	/**
	 * (Andy's stealth pick u1) Under the eye, centred on {@code cx}, {@code y}: a small tick for each one noticing you, placed
	 * by where they are from where you face (straight ahead in the middle, behind you at the ends), white filling to amber,
	 * red once they've spotted you, a dim amber while they search.
	 */
	private static void ticks(GuiGraphicsExtractor graphics, Minecraft minecraft, int cx, int y, float a, float partial) {
		if (minecraft.level == null || minecraft.player == null || noticerIds.length == 0) {
			return;
		}
		var me = minecraft.player;
		float yaw = me.getViewYRot(partial);
		for (int i = 0; i < noticerIds.length; i++) {
			net.minecraft.world.entity.Entity e = minecraft.level.getEntity(noticerIds[i]);
			if (e == null) {
				continue;
			}
			double dx = e.getX() - me.getX(), dz = e.getZ() - me.getZ();
			float to = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
			float off = Mth.wrapDegrees(to - yaw);
			int x = cx + Math.round(off / 180.0F * STRIP);
			int st = noticerStates[i];
			float share = Mth.clamp(noticerFills[i] / (float) Senses.FILL_STEPS, 0.0F, 1.0F);
			int rgb = st == Senses.SPOTTED ? TICK_RED : st == Senses.SEARCHING ? TICK_AMBER : ARGB.srgbLerp(share, TICK_WHITE, TICK_AMBER);
			float alpha = st == Senses.SEARCHING ? a * 0.55F : a;
			// a small wedge pointing up at the eye: one pixel at the top, three at the bottom
			graphics.fill(x, y, x + 1, y + 1, ARGB.color(alpha, rgb));
			graphics.fill(x - 1, y + 1, x + 2, y + 2, ARGB.color(alpha, rgb));
			graphics.fill(x - 1, y + 2, x + 2, y + TICK, ARGB.color(alpha * 0.6F, rgb));
		}
	}

	/** (u4) Whether the part for {@code cause} is lit just now in its flash (a blink every {@link #BLINK} ticks). */
	private static boolean flashing(int cause) {
		return flashLeft > 0 && flashCause == cause && (flashLeft / BLINK) % 2 == 0;
	}

	/** The meter's two sides, the eye's space between them, at {@code x}, {@code y}, as visible as {@code a}. */
	private static void meter(GuiGraphicsExtractor graphics, int x, int y, float a) {
		int white = ARGB.white(a);
		// (u4) what gave you away flashes: the noise side, the light side, or a mark of its own under the eye
		if (flashing(Noticers.NOISE)) {
			graphics.fill(x - 1, y - 1, x + ICON + BAR + 2, y + SIZE + 1, ARGB.color(a * 0.6F, NOISE_RED_RGB));
		}
		if (flashing(Noticers.LIGHT)) {
			int r = x + SIDE + SIZE + 2;
			graphics.fill(r - 1, y - 1, r + BAR + 1 + ICON + 1, y + SIZE + 1, ARGB.color(a * 0.6F, NOISE_RED_RGB));
		}
		if (flashLeft > 0 && (flashCause == Noticers.ABOVE || flashCause == Noticers.KNOWN)) {
			float on = flashing(flashCause) ? 1.0F : 0.35F;
			icon(graphics, flashCause == Noticers.ABOVE ? ABOVE : KNOWN, x + SIDE + (SIZE - ICON) / 2, y + SIZE + 6, ARGB.white(a * on));
		}
		// left: the noise you make, and your voice
		icon(graphics, SOUND, x, y, white);
		if (voice > 0) {
			icon(graphics, MOUTH + Mth.clamp(voice, 1, 3) - 1, x, y + ICON, white);
		}
		int rgb = noise >= NOISE_RED ? NOISE_RED_RGB : noise >= NOISE_AMBER ? NOISE_AMBER_RGB : NOISE_PALE_RGB;
		bar(graphics, x + ICON + 1, y, Math.min(noise, NOISE_FULL) / (float) NOISE_FULL, rgb, a);
		// right: the light on you, and your blood
		int right = x + SIDE + SIZE + 2;
		bar(graphics, right, y, light / 15.0F, LIGHT_RGB, a);
		icon(graphics, SUN, right + BAR + 1, y, white);
		if (bleeding) {
			icon(graphics, BLOOD, right + BAR + 1, y + ICON, white);
		}
	}

	/** A bar {@link #SIZE} tall at {@code x}, {@code y}, filled from the bottom by {@code share}. */
	private static void bar(GuiGraphicsExtractor graphics, int x, int y, float share, int rgb, float a) {
		graphics.fill(x, y, x + BAR, y + SIZE, ARGB.multiplyAlpha(BAR_BACK, a));
		int h = Mth.clamp(Math.round(SIZE * share), 0, SIZE);
		if (h > 0) {
			graphics.fill(x, y + SIZE - h, x + BAR, y + SIZE, ARGB.color(a, rgb));
		}
	}

	private static void icon(GuiGraphicsExtractor graphics, int frame, int x, int y, int color) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, METER, x, y, 0.0F, (float) (frame * ICON), ICON, ICON, ICON, ICON * METER_FRAMES, color);
	}

	private static void frame(GuiGraphicsExtractor graphics, int frame, int x, int y, int color) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, EYE, x, y, 0.0F, (float) (frame * SIZE), SIZE, SIZE, SIZE, SIZE * FRAMES, color);
	}
}
