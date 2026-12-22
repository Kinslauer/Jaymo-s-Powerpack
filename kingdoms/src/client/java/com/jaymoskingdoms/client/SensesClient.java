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
import net.minecraft.network.chat.Component;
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
 * <p>(Andy's crouch overlay picks t1 to t7, 2026-12-22: "the stealth indicators from the top of the screen get larger to show
 * more info") It's all drawn at the Stealth eye size ({@link StealthHudSettings}: 24 pixels and up). In the low crouch or
 * prone the whole of it shows, the eye too with nobody on you. Beside the bars: how many blocks your noise carries, and the
 * light on you as a word. Under the eye: what they make of you and how many ("2 could spot you"), or for the two seconds
 * after you're spotted, why. Under that, a row of icons for what's helping you hide (green) and giving you away (red),
 * only those that count just now ({@link Senses.Meter#ways}). The ring round the crosshair is {@link StealthRing}'s.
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
	private static final int METER_FRAMES = 15, SOUND = 0, SUN = 1, BLOOD = 2, MOUTH = 3, ABOVE = 6, KNOWN = 7;
	/** (t4) What changes how easily you're seen: its bit, its icon, and whether it helps you. */
	private record Way(int bit, int icon, boolean helps) {
	}

	private static final Way[] WAYS = {
		new Way(Senses.Meter.CROUCHED, 8, true), new Way(Senses.Meter.STILL_NOW, 9, true), new Way(Senses.Meter.COVERED, 10, true),
		new Way(Senses.Meter.WEATHER, 11, true), new Way(Senses.Meter.DARK, 12, true),
		new Way(Senses.Meter.TORCH, 13, false), new Way(Senses.Meter.SPRINTING, 14, false), new Way(Senses.Meter.KNOWN_FACE, KNOWN, false),
		new Way(Senses.Meter.LIT_UP, SUN, false),
	};
	static final int HELPS_RGB = 0xA8E6A0, HURTS_RGB = 0xFF6A5A;
	/** (t3) The light's words, a quarter of the scale each. */
	private static final String[] LIGHT_WORDS = {"dark", "dim", "lit", "bright"};
	/** Room beside the meter for its number and word (pixels at the Normal size, each side). */
	private static final int SIDE_TEXT = 34;
	/** (t7) Why they saw you, in {@link Noticers}' order. */
	private static final String[] CAUSES = {"light", "noise", "above", "known"};
	/** (u4) How long (ticks) the part that gave you away flashes, and how fast it blinks (ticks a beat). */
	static final int FLASH_TICKS = 40, BLINK = 5;
	/** (u1) The noticers' ticks: the strip's half width under the eye (pixels; straight behind you is at its ends), a tick's size. */
	static final int STRIP = 30, TICK = 3;
	/** (u2) The rising tone: the least ticks between two, its pitch at empty and full, its volume. */
	static final int TONE_GAP = 6;
	static final float TONE_LOW = 0.7F, TONE_HIGH = 1.5F, TONE_VOLUME = 0.22F;
	/** Zoom (camera FOV over the FOV setting) at which the eye and meter start to fade, and at which they're gone. */
	static final float ZOOM_SHOWN = 0.97F, ZOOM_GONE = 0.8F;

	/** What the server last said (and a goblin village's suspicion of your disguise), and how visible the eye is now and a tick ago. */
	private static int state, fill, suspicion;
	private static float alpha, lastAlpha;
	/** The meter as last sent, and how visible it is. */
	private static int noise, light, voice, ways;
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
		StealthRing.register();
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
			ways = payload.ways();
		}));
		ClientPlayNetworking.registerGlobalReceiver(Noticers.Seen.TYPE, (payload, context) -> context.client().execute(() -> {
			if (someoneNew(payload)) {
				StealthRing.alert();
			}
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
			noise = light = voice = ways = 0;
			StealthRing.clear();
			bleeding = false;
			meterAlpha = lastMeterAlpha = 0.0F;
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			StealthRing.tick(minecraft);
			lastAlpha = alpha;
			alpha = state > 0 || suspicion > 0 || StealthRing.low() ? Math.min(1.0F, alpha + FADE) : Math.max(0.0F, alpha - FADE);
			lastMeterAlpha = meterAlpha;
			boolean shown = state > 0 || StealthRing.low() || bleeding || voice > 0 || minecraft.player != null && minecraft.player.isShiftKeyDown();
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

	/** Whether {@code now} has anyone noticing you, or who has spotted you, that wasn't (or hadn't) before. */
	private static boolean someoneNew(Noticers.Seen now) {
		for (int i = 0; i < now.ids().length; i++) {
			int st = now.states()[i];
			if (st != Senses.NOTICING && st != Senses.SPOTTED) {
				continue;
			}
			int was = Senses.IDLE;
			for (int j = 0; j < noticerIds.length; j++) {
				if (noticerIds[j] == now.ids()[i]) {
					was = noticerStates[j];
				}
			}
			if (was != Senses.SPOTTED && was != st) {
				return true;
			}
		}
		return false;
	}

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.player.isSpectator() || HudZones.hidden()) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float clear = zoomClear(minecraft);
		float a = Mth.lerp(partial, lastAlpha, alpha) * clear;
		float m = Mth.lerp(partial, lastMeterAlpha, meterAlpha) * clear;
		float room = Float.MAX_VALUE;
		if (a > 0.01F || m > 0.01F) {
			// the top middle, under the boss bars and the experience meter; the meter's sides either side of the eye
			float size = StealthHudSettings.EYE[StealthHudSettings.eyeSize()], text = size / StealthHudSettings.EYE[0];
			int side = Math.round(SIDE_TEXT * text), w = Math.round((SIZE + 2 * SIDE) * size) + 2 * side;
			int high = Math.round((SIZE + ICON) * size + 13 * text);
			int[] at = HudZones.place(HudZones.TOP, "jaymoskingdoms:awareness_eye", 10, w, high);
			if (at != null) {
				eye(graphics, minecraft, at[0] + side, at[1], size, text, a, m, partial);
				// (the ring stays under it, unless it's been dragged off the middle)
				if (Math.abs(at[0] + w / 2 - graphics.guiWidth() / 2) < w / 2 && at[1] + high < graphics.guiHeight() / 2) {
					room = graphics.guiHeight() / 2.0F - at[1] - high - 4.0F;
				}
			}
		}
		StealthRing.ring(graphics, minecraft, noticerIds, noticerStates, noticerFills, room, clear, flashLeft > 0, partial);
		int now = Math.max(fill, suspicion);
		int keenest = state != Senses.IDLE ? state : suspicion > 0 ? Senses.NOTICING : count(Senses.WATCHING) > 0 ? Senses.WATCHING : Senses.IDLE;
		StealthRing.lines(graphics, minecraft, keenest, now / (float) Senses.FILL_STEPS, clear, partial);
	}

	/**
	 * The eye ({@code a}: how visible) and the meter round it ({@code m}), its left edge at {@code x}, {@code size} times its
	 * 16 pixel drawing; its words {@code text} times the font's size.
	 */
	private static void eye(GuiGraphicsExtractor graphics, Minecraft minecraft, int x, int y, float size, float text, float a, float m, float partial) {
		float middle = x + (SIDE + SIZE / 2) * size;
		// (t6) standing, the ticks have a row of their own under the eye; it closes up as the ring takes over from them
		float ticks = 1.0F - StealthRing.shown(partial);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(size, size);
		if (m > 0.01F) {
			meter(graphics, 0, 0, m);
		}
		if (a > 0.01F) {
			if (ticks * a > 0.01F) {
				ticks(graphics, minecraft, SIDE + SIZE / 2, SIZE + 1, a * ticks, partial);
			}
			lid(graphics, SIDE, 0, a);
		}
		graphics.pose().popMatrix();
		float under = y + SIZE * size + 2.0F + ticks * TICK * size;
		if (m > 0.01F) {
			// (t3) how far your noise carries, left of its icon; the light on you, right of its own
			String blocks = Integer.toString(noise);
			words(graphics, minecraft, Component.literal(blocks), x - 3.0F - minecraft.font.width(blocks) * text, y + 1.0F, text,
				ARGB.color(m, noiseRgb()));
			words(graphics, minecraft, Component.translatable("hud.jaymoskingdoms.stealth.light." + LIGHT_WORDS[Mth.clamp(light / 4, 0, 3)]),
				x + (SIZE + 2 * SIDE) * size + 2.0F, y + 1.0F, text, ARGB.color(m, LIGHT_RGB));
		}
		if (a > 0.01F) {
			Component word = word();
			int rgb = state == Senses.IDLE && suspicion == 0 ? StealthRing.WHITE
				: StealthRing.colour(state == Senses.IDLE ? Senses.NOTICING : state, Math.max(fill, suspicion) / (float) Senses.FILL_STEPS);
			words(graphics, minecraft, word, middle - minecraft.font.width(word) * text / 2.0F, under, text, ARGB.color(a, rgb));
		}
		if (m > 0.01F && ways != 0 && (state > 0 || minecraft.player != null && (minecraft.player.isShiftKeyDown() || StealthRing.low()))) {
			ways(graphics, middle, under + 11.0F * text, size, m);
		}
	}

	/** The eye itself, at {@code x}, {@code y}. */
	private static void lid(GuiGraphicsExtractor graphics, int x, int y, float a) {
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

	/** How many on the noticers' list are in {@code what} state. */
	private static int count(int what) {
		int n = 0;
		for (byte st : noticerStates) {
			if (st == what) {
				n++;
			}
		}
		return n;
	}

	/** (t2, t7) What they make of you, and how many of them; why you were seen, while that's flashing. */
	private static Component word() {
		if (flashLeft > 0 && flashCause >= 0 && flashCause < CAUSES.length) {
			return Component.translatable("hud.jaymoskingdoms.stealth.why." + CAUSES[flashCause]);
		}
		if (state == Senses.SPOTTED || state == Senses.SEARCHING) {
			return Component.translatable("hud.jaymoskingdoms.stealth." + (state == Senses.SPOTTED ? "spotted" : "searching"));
		}
		if (state == Senses.NOTICING) {
			return Component.translatable("hud.jaymoskingdoms.stealth.noticing", many(Math.max(1, count(Senses.NOTICING))));
		}
		if (suspicion > 0) {
			return Component.translatable("hud.jaymoskingdoms.stealth.suspected");
		}
		int could = count(Senses.WATCHING);
		return could > 0 ? Component.translatable("hud.jaymoskingdoms.stealth.watching", many(could))
			: Component.translatable("hud.jaymoskingdoms.stealth.hidden");
	}

	/** {@code n} as told: "8+" when the list is full, as there may be more. */
	private static String many(int n) {
		return n >= Noticers.MOST ? n + "+" : Integer.toString(n);
	}

	private static void words(GuiGraphicsExtractor graphics, Minecraft minecraft, Component word, float x, float y, float scale, int colour) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		graphics.text(minecraft.font, word, 0, 0, colour, true);
		graphics.pose().popMatrix();
	}

	/** (t4) The row of what's helping you hide, then what's giving you away, centred on {@code cx}. */
	private static void ways(GuiGraphicsExtractor graphics, float cx, float y, float size, float a) {
		int n = 0;
		for (Way way : WAYS) {
			if ((ways & way.bit()) != 0) {
				n++;
			}
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(cx - (n * (ICON + 1) - 1) * size / 2.0F, y);
		graphics.pose().scale(size, size);
		int x = 0;
		for (Way way : WAYS) {
			if ((ways & way.bit()) != 0) {
				icon(graphics, way.icon(), x, 0, ARGB.color(a, way.helps() ? HELPS_RGB : HURTS_RGB));
				x += ICON + 1;
			}
		}
		graphics.pose().popMatrix();
	}

	private static int noiseRgb() {
		return noise >= NOISE_RED ? NOISE_RED_RGB : noise >= NOISE_AMBER ? NOISE_AMBER_RGB : NOISE_PALE_RGB;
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
			if (st == Senses.WATCHING) {
				// (these are the ring's alone)
				continue;
			}
			float share = Mth.clamp(noticerFills[i] / (float) Senses.FILL_STEPS, 0.0F, 1.0F);
			int rgb = StealthRing.colour(st, share);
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
		// (u4) what gave you away flashes: the noise side, the light side, or a mark of its own under the sun
		if (flashing(Noticers.NOISE)) {
			graphics.fill(x - 1, y - 1, x + ICON + BAR + 2, y + SIZE + 1, ARGB.color(a * 0.6F, NOISE_RED_RGB));
		}
		if (flashing(Noticers.LIGHT)) {
			int r = x + SIDE + SIZE + 2;
			graphics.fill(r - 1, y - 1, r + BAR + 1 + ICON + 1, y + SIZE + 1, ARGB.color(a * 0.6F, NOISE_RED_RGB));
		}
		if (flashLeft > 0 && (flashCause == Noticers.ABOVE || flashCause == Noticers.KNOWN)) {
			// (over the light's side, under its sun, where only the blood drop goes)
			float on = flashing(flashCause) ? 1.0F : 0.35F;
			icon(graphics, flashCause == Noticers.ABOVE ? ABOVE : KNOWN, x + SIDE + SIZE + 2 + BAR + 1, y + ICON, ARGB.white(a * on));
		}
		// left: the noise you make, and your voice
		icon(graphics, SOUND, x, y, white);
		if (voice > 0) {
			icon(graphics, MOUTH + Mth.clamp(voice, 1, 3) - 1, x, y + ICON, white);
		}
		bar(graphics, x + ICON + 1, y, Math.min(noise, NOISE_FULL) / (float) NOISE_FULL, noiseRgb(), a);
		// right: the light on you, and your blood
		int right = x + SIDE + SIZE + 2;
		bar(graphics, right, y, light / 15.0F, LIGHT_RGB, a);
		icon(graphics, SUN, right + BAR + 1, y, white);
		if (bleeding && !(flashLeft > 0 && (flashCause == Noticers.ABOVE || flashCause == Noticers.KNOWN))) {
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
