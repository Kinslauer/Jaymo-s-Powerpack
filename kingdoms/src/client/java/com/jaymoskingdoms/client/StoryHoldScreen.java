package com.jaymoskingdoms.client;

import com.jaymoskingdoms.StoryBegin;
import com.jaymoskingdoms.StoryGround;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.mojang.blaze3d.platform.InputConstants;
import com.jaymoskingdoms.Voices;
import java.util.ArrayDeque;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.236) Andy: "can the player be held in a stasis menu or faux load screen at the beginning while everything
 * loads?" A loading screen that can't be shut, up while the server holds a newcomer ({@link StoryGround.Hold}): their
 * realm's capital being raised, a whaler being fitted out, the future being made, the land where they woke loading.
 * MCA's creator waits behind it (it opens only on an empty screen), and the life story replaces it when it's asked.
 */
final class StoryHoldScreen extends Screen {
	/** Each dot of the "..." this long (ms), and the bar's sweep this long. */
	private static final long DOT_MS = 400L, SWEEP_MS = 1800L;
	private static final int BAR_W = 160, BAR_H = 4, BACKGROUND = 0xFF0C0C12, BAR_BACK = 0xFF2A2A34;
	/**
	 * (0.7.360) Andy: "i dont like when the narrator reads exactly what's on screen. it can keep the headline, but the white
	 * text should cycle, with a series of a minimum 40 lines hinting at how different game mechanics work. The narrator can
	 * continue saying what it does now". So under the title a hint ({@code gui.jaymoskingdoms.story.hint.<1..HINTS>}) shows
	 * for HINT_MS each, from a random one on. Widest a hint may run.
	 */
	private static final int HINTS = 428, HINT_W = 320;
	private static final long HINT_MS = 7000L;
	/** Andy: "load screen hints should animate a wipe in and out". Each wipe (left to right) takes this long (ms). */
	private static final long WIPE_MS = 450L;

	/** What the server holds this client for (a lang key), or "" for nothing. */
	private static String holding = "";
	/**
	 * Andy: "it should keep them in the loading screen so they can read the tips for as long as it takes to load, rather
	 * than getting teleported". Let go by the server, the screen still stays up till the land round where they were put has
	 * come in and been drawn (or LAND_GIVE_UP_MS has passed): whether that's being waited on, and since when (ms).
	 */
	private static boolean landing;
	private static long landingFrom;
	/** Chunks round the player (each way) that must have come in, how long the screen waits on them at most, and a last beat once they have (ms). */
	static final int LAND_CHUNKS = 2;
	static final long LAND_GIVE_UP_MS = 30000L, LAND_BEAT_MS = 500L;
	private static long landedAt = -1L;
	/**
	 * (0.7.352) The narrator reads the screen ({@link Voices}): its title once (0.7.400: only that). What it began
	 * reading ("" before it has), the line being read, those still to read, and when the line began (ms).
	 */
	private static String read = "";
	private static @Nullable SimpleSoundInstance reading;
	private static final ArrayDeque<String> toRead = new ArrayDeque<>();
	private static long readFrom;
	/** A sound only counts as playing once the engine has picked it up. */
	private static final long READ_START_MS = 500L;

	/**
	 * (0.7.499) Andy: "the hints on loading creen should be randomized". Hints come off a shuffled deck that lasts across
	 * loading screens: every hint shows once, in random order, before any repeats, then the deck is shuffled again (never
	 * starting on the hint just shown).
	 */
	private static final int[] deck = new int[HINTS];
	private static int dealt = HINTS, lastHint = -1;

	/**
	 * Andy: "load screen hints should be scrollable, too many times i've run out of time to read". The hints shown on this
	 * screen, in order, so the wheel can go back to one (up) or on to the next (down); which is on screen, and since when
	 * (ms). A hint stays HINT_MS, and LINE_MS more for each line past {@link #SHORT}, from when it came up or was scrolled to.
	 */
	private final java.util.List<Integer> shown = new java.util.ArrayList<>();
	private int at = -1;
	private long shownAt;
	private static final long LINE_MS = 2500L;
	private static final int SHORT = 2;

	/**
	 * (2026-12-03, Andy) A life story's start being waited on may be skipped ({@link StoryBegin.Wait}): whether it may, and since when it's been waited on (ms, -1: not yet).
	 * Andy: "display a message along the bottom if it needs to take more time to load", after SLOW_MS.
	 */
	private static boolean skippable;
	private static long waitFrom = -1L;
	static final long SLOW_MS = 20_000L;
	private static final int BUTTON_W = 140, BUTTON_H = 20;
	private @Nullable Button begin, skip, skipYes, skipNo;
	/** The skip load button was pressed: it asks first. */
	private boolean asking;
	/**
	 * (2026-12-03, Andy) "the tips should wipe away for good, when your story is ready". When Begin Journey came up (ms,
	 * -1: not yet): the tip on screen and the scroll line wipe off at once and no tip comes again, then the button slides
	 * up under the title over SLIDE_UP_MS. Where the button stood when they began to go.
	 */
	private long tipsGone = -1L;
	private int beginFromY;
	private static final long SLIDE_UP_MS = 350L;

	/**
	 * Andy, 2026-12-07: the hold screen reset with every tip (the screen was made again each time the player was moved
	 * between worlds behind it). A hold screen made again within CARRY_MS of the last one going picks up its tips where
	 * they were, the one on screen still up, rather than starting a new one. What the last one left, and when it went (ms).
	 */
	private static final long CARRY_MS = 5000L;
	private static final java.util.List<Integer> lastShown = new java.util.ArrayList<>();
	private static int lastAt = -1;
	private static long lastShownAt, lastGone = Long.MIN_VALUE;

	private StoryHoldScreen() {
		super(Component.translatable("gui.jaymoskingdoms.story.hold.title"));
		long now = System.currentTimeMillis();
		if (lastAt >= 0 && lastAt < lastShown.size() && now - lastGone <= CARRY_MS) {
			this.shown.addAll(lastShown);
			this.at = lastAt;
			// (the time it was away doesn't count against the tip, so it doesn't wipe in again)
			this.shownAt = Math.min(now, lastShownAt + (now - lastGone));
		}
	}

	/** Gone (for good, or only for a moment): what it showed is kept for a hold screen made again soon after. */
	@Override
	public void removed() {
		super.removed();
		lastShown.clear();
		lastShown.addAll(this.shown);
		lastAt = this.tipsGone >= 0L ? -1 : this.at;
		lastShownAt = this.shownAt;
		lastGone = System.currentTimeMillis();
	}

	/**
	 * The next hint off the deck (1..HINTS), reshuffling once every hint has been shown. A number with no line yet (another
	 * branch's hint not merged) is passed over, so the screen never shows a bare key.
	 */
	private static int dealHint() {
		for (int tries = 0; tries < HINTS; tries++) {
			int hint = dealAny();
			if (net.minecraft.locale.Language.getInstance().has("gui.jaymoskingdoms.story.hint." + hint)) {
				return hint;
			}
		}
		return lastHint;
	}

	private static int dealAny() {
		if (dealt >= HINTS) {
			java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
			for (int i = 0; i < HINTS; i++) {
				deck[i] = i + 1;
			}
			for (int i = HINTS - 1; i > 0; i--) {
				int j = random.nextInt(i + 1), swap = deck[i];
				deck[i] = deck[j];
				deck[j] = swap;
			}
			if (deck[0] == lastHint) {
				int j = 1 + random.nextInt(HINTS - 1), swap = deck[0];
				deck[0] = deck[j];
				deck[j] = swap;
			}
			dealt = 0;
		}
		lastHint = deck[dealt++];
		return lastHint;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(StoryBegin.Wait.TYPE, (payload, context) -> {
			skippable = payload.skippable();
			if (skippable && waitFrom < 0L) {
				waitFrom = System.currentTimeMillis();
			}
			if (!skippable) {
				waitFrom = -1L;
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(StoryGround.Hold.TYPE, (payload, context) -> {
			holding = payload.key();
			if (holding.isEmpty() || StoryBegin.READY.equals(holding)) {
				skippable = false;
				waitFrom = -1L;
			}
			Minecraft minecraft = context.client();
			if (!holding.isEmpty()) {
				StoryCurtain.raise();
				landing = false;
			}
			if (holding.isEmpty()) {
				if (minecraft.gui.screen() instanceof StoryHoldScreen) {
					// let go: up till the land they were put in is in and drawn
					landing = true;
					landingFrom = System.currentTimeMillis();
					landedAt = -1L;
					StoryCurtain.raise();
				} else {
					hush(minecraft);
				}
			} else if (minecraft.gui.screen() == null && !StoryIntroScreen.active()) {
				minecraft.gui.setScreen(new StoryHoldScreen());
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (landing) {
				long now = System.currentTimeMillis();
				net.minecraft.client.gui.screens.Screen screen = minecraft.gui.screen();
				if (screen != null && !(screen instanceof StoryHoldScreen)) {
					// something else took its place (the life story, MCA's creator): that holds them now
					landing = false;
				} else if (minecraft.player == null) {
					land(minecraft);
				} else if (!chunksLoaded(minecraft)) {
					// never give up while the chunks around the player have not yet arrived
					landingFrom = now;
					landedAt = -1L;
				} else if (now - landingFrom > LAND_GIVE_UP_MS) {
					land(minecraft);
				} else if (landed(minecraft)) {
					if (landedAt < 0L) {
						landedAt = now;
					} else if (now - landedAt >= LAND_BEAT_MS) {
						land(minecraft);
					}
				} else {
					landedAt = -1L;
				}
			}
			// (up again if anything took its place and went, while they're still held)
			// ("Who are you?" typed on black comes first: the tips come after it, if the world is still loading)
			if (holding() && minecraft.player != null && minecraft.gui.screen() == null && !StoryIntroScreen.active()) {
				minecraft.gui.setScreen(new StoryHoldScreen());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			holding = "";
			landing = false;
			skippable = false;
			waitFrom = -1L;
			hush(minecraft);
		});
	}

	/** The wait on the land is over: the screen comes down. */
	private static void land(Minecraft minecraft) {
		landing = false;
		hush(minecraft);
		if (minecraft.gui.screen() instanceof StoryHoldScreen) {
			minecraft.gui.setScreen(null);
		}
	}

	/** Whether every chunk within {@link #LAND_CHUNKS} of the player has arrived on the client. */
	private static boolean chunksLoaded(Minecraft minecraft) {
		var player = minecraft.player;
		var level = minecraft.level;
		if (player == null || level == null) {
			return true;
		}
		net.minecraft.core.BlockPos pos = player.blockPosition();
		if (level.isOutsideBuildHeight(pos.getY()) || !player.isAlive() || player.isSpectator()) {
			return true;
		}
		int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
		for (int dx = -LAND_CHUNKS; dx <= LAND_CHUNKS; dx++) {
			for (int dz = -LAND_CHUNKS; dz <= LAND_CHUNKS; dz++) {
				if (!level.hasChunk(cx + dx, cz + dz)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Whether the land round the player has come in (the chunks round them) and the ground where they stand is drawn, as
	 * vanilla's own loading screen waits on. Out of the world's height, dead or spectating, there's nothing to wait on.
	 */
	private static boolean landed(Minecraft minecraft) {
		if (!chunksLoaded(minecraft)) {
			return false;
		}
		var player = minecraft.player;
		var level = minecraft.level;
		if (player == null || level == null) {
			return true;
		}
		net.minecraft.core.BlockPos pos = player.blockPosition();
		if (level.isOutsideBuildHeight(pos.getY()) || !player.isAlive() || player.isSpectator()) {
			return true;
		}
		return minecraft.levelRenderer.isSectionCompiledAndVisible(pos, 0L);
	}

	/** The hold is over: stop reading, so the life story's narrator isn't talked over. */
	static void hush(Minecraft minecraft) {
		if (reading != null) {
			minecraft.getSoundManager().stop(reading);
			reading = null;
		}
		toRead.clear();
		read = "";
	}

	private static void narrate() {
		// (squelched, nothing is read; let speak again, the title is read from the top)
		if (NarratorSetting.squelched()) {
			hush(Minecraft.getInstance());
			return;
		}
		// (the narrator is still saying the intro's "Who are you?": this screen's title waits for it)
		if (StoryIntroScreen.speaking()) {
			return;
		}
		// (0.7.400) Andy: "all the narrator should say here is your story is being written." So only the title is read,
		// once, and not what the hold is for. (0.7.360) the life story's narrator never reads over this one.
		if (read.isEmpty()) {
			LifeStoryScreen.hush();
			read = "gui.jaymoskingdoms.story.hold.title";
			toRead.add(read);
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (reading != null) {
			if (System.currentTimeMillis() - readFrom < READ_START_MS || minecraft.getSoundManager().isActive(reading)) {
				return;
			}
			reading = null;
		}
		while (!toRead.isEmpty()) {
			Holder<SoundEvent> voice = Voices.of(toRead.poll());
			if (voice != null) {
				reading = SimpleSoundInstance.forUI(voice.value(), 1.0F, 1.0F);
				readFrom = System.currentTimeMillis();
				minecraft.getSoundManager().play(reading);
				return;
			}
		}
	}

	static boolean holding() {
		return !holding.isEmpty() || landing;
	}

	/** Andy: "can you make a button in the story to squelch the narrator?" In the top right corner, as on the life story. */
	@Override
	protected void init() {
		addRenderableWidget(NarratorSetting.button(this.width - 4 - NarratorSetting.SIZE, 4));
		int cx = this.width / 2;
		// (Andy 2026-12-03: "a button that says 'Begin Journey' ... that way players who step away for it to load dont come back dead")
		this.begin = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.begin"), b -> {
			ClientPlayNetworking.send(new StoryBegin.Begin(true));
			b.active = false;
		}).bounds(cx - BUTTON_W / 2, this.height / 2 + 40, BUTTON_W, BUTTON_H).build());
		// (Andy: "after 2m of wait, a 'skip load' button should appear asking if they want to skip the wait and wild spawn instead")
		int by = this.height - 8 - BUTTON_H;
		this.skip = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.skip_load"), b -> this.asking = true)
			.bounds(cx - BUTTON_W / 2, by, BUTTON_W, BUTTON_H).build());
		this.skipYes = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.skip_load.yes"), b -> {
			ClientPlayNetworking.send(new StoryBegin.Skip(true));
			skippable = false;
			this.asking = false;
		}).bounds(cx - BUTTON_W - 4, by, BUTTON_W, BUTTON_H).build());
		this.skipNo = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.story.skip_load.no"), b -> this.asking = false)
			.bounds(cx + 4, by, BUTTON_W, BUTTON_H).build());
		buttons(System.currentTimeMillis());
	}

	/** Which of the screen's buttons show now. */
	private void buttons(long now) {
		boolean ready = StoryBegin.READY.equals(holding) && landed(Minecraft.getInstance());
		boolean canSkip = skippable && !StoryBegin.READY.equals(holding) && waitFrom >= 0L && now - waitFrom >= StoryBegin.SKIP_AFTER_MS;
		if (!canSkip) {
			this.asking = false;
		}
		if (this.begin != null) {
			this.begin.visible = ready;
		}
		if (this.skip != null) {
			this.skip.visible = canSkip && !this.asking;
		}
		if (this.skipYes != null) {
			this.skipYes.visible = canSkip && this.asking;
		}
		if (this.skipNo != null) {
			this.skipNo.visible = canSkip && this.asking;
		}
	}

	/** (Andy 2026-12-03: "back and forth with the scroll or a, and d") A and D (or the arrows) step the tips too. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
			back(System.currentTimeMillis());
			return true;
		}
		if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
			this.next(System.currentTimeMillis());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		StoryCurtain.background(graphics, this);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (!holding()) {
			this.onClose();
			return;
		}
		narrate();
		graphics.fill(0, 0, this.width, this.height, BACKGROUND);
		int cx = this.width / 2, cy = this.height / 2;
		long now = System.currentTimeMillis();
		String dots = ".".repeat((int)(now / DOT_MS % 4));
		boolean ready = StoryBegin.READY.equals(holding);
		graphics.centeredText(this.font, ready ? Component.translatable("gui.jaymoskingdoms.story.hold.ready")
			: this.title.copy().append(dots), cx, cy - 24, Ui.GOLD);
		buttons(now);
		boolean beginUp = this.begin != null && this.begin.visible;
		if (!beginUp) {
			this.tipsGone = -1L;
		}
		if (this.tipsGone >= 0L && now - this.tipsGone >= WIPE_MS) {
			// the tips are gone for good: only the title and Begin Journey, slid up under it
			double t = ease(Math.min(1.0, (now - this.tipsGone - WIPE_MS) / (double)SLIDE_UP_MS));
			int toY = cy - 24 + Ui.LINE + 10;
			this.begin.setY(this.beginFromY + (int)Math.round((toY - this.beginFromY) * t));
			this.note(graphics, cx, now, ready);
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		// (0.7.360) a hint at how something works, a new one when its time is up (what the hold is for is only heard);
		// (0.7.499) dealt at random off the shared deck; the wheel steps back and on through those shown
		if (this.at < 0) {
			this.next(now);
		}
		java.util.List<FormattedCharSequence> lines = this.lines(this.shown.get(this.at));
		long stay = stay(lines.size());
		if (this.tipsGone < 0L && now - this.shownAt >= stay) {
			this.next(now);
			lines = this.lines(this.shown.get(this.at));
			stay = stay(lines.size());
		}
		int textW = 0;
		for (FormattedCharSequence line : lines) {
			textW = Math.max(textW, this.font.width(line));
		}
		int top = cy - 6, ty = top, left = cx - textW / 2 - 2, right = cx + textW / 2 + 2;
		// the hint wipes in from the left as it comes up and off to the right before the next one
		long into = now - this.shownAt;
		int clipL = left, clipR = right, edge = -1;
		if (into < WIPE_MS) {
			clipR = edge = left + (int)((right - left) * ease(into / (double)WIPE_MS));
		}
		if (this.tipsGone >= 0L) {
			// story ready: this tip wipes off now, whatever its time
			clipL = edge = left + (int)((right - left) * ease(Math.min(1.0, (now - this.tipsGone) / (double)WIPE_MS)));
		} else if (into > stay - WIPE_MS) {
			clipL = edge = left + (int)((right - left) * ease(Math.min(1.0, (into - (stay - WIPE_MS)) / (double)WIPE_MS)));
		}
		int bottom = top + lines.size() * Ui.LINE;
		if (clipR > clipL) {
			graphics.enableScissor(clipL, top - 1, clipR, bottom + 1);
			for (FormattedCharSequence line : lines) {
				graphics.text(this.font, line, cx - this.font.width(line) / 2, ty, Ui.TEXT);
				ty += Ui.LINE;
			}
			graphics.disableScissor();
		}
		ty = bottom;
		if (edge >= 0) {
			graphics.fill(edge, top - 1, edge + 1, bottom, Ui.GOLD);
		}
		// that the tips go back and on (2026-12-03, Andy: not how many, "just back and forth with the scroll or a, and d")
		Component keys = Component.translatable("gui.jaymoskingdoms.story.hint.keys");
		if (this.tipsGone >= 0L) {
			// wiped off with the tip
			int kw = this.font.width(keys), kl = cx - kw / 2 - 2, kr = cx + kw / 2 + 2;
			int kx = kl + (int)((kr - kl) * ease(Math.min(1.0, (now - this.tipsGone) / (double)WIPE_MS)));
			if (kr > kx) {
				graphics.enableScissor(kx, ty + 3, kr, ty + 5 + Ui.LINE);
				graphics.centeredText(this.font, keys, cx, ty + 4, Ui.HINT);
				graphics.disableScissor();
				graphics.fill(kx, ty + 3, kx + 1, ty + 4 + Ui.LINE, Ui.GOLD);
			}
		} else {
			graphics.centeredText(this.font, keys, cx, ty + 4, Ui.HINT);
		}
		ty += Ui.LINE + 2;
		int y0 = ty + 8;
		if (beginUp) {
			// the land is in: the Begin Journey button where the bar was, and the tips start wiping off for good
			this.begin.setY(y0);
			if (this.tipsGone < 0L) {
				this.tipsGone = now;
				this.beginFromY = y0;
			}
		} else {
			// a bar that sweeps back and forth: something's happening, not how much is left
			int x0 = cx - BAR_W / 2;
			graphics.fill(x0, y0, x0 + BAR_W, y0 + BAR_H, BAR_BACK);
			double t = now % SWEEP_MS / (double)SWEEP_MS;
			double phase = t < 0.5 ? t * 2.0 : 2.0 - t * 2.0;
			int seg = BAR_W / 4, sx = x0 + (int)((BAR_W - seg) * phase);
			graphics.fill(sx, y0, sx + seg, y0 + BAR_H, Ui.GOLD);
		}
		this.note(graphics, cx, now, ready);
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** Along the bottom: why it's taking a while, or that nowhere was found, or the skip being asked. */
	private void note(GuiGraphicsExtractor graphics, int cx, long now, boolean ready) {
		int lineY = this.height - 8 - BUTTON_H - 6 - Ui.LINE;
		Component note = null;
		if (this.asking) {
			note = Component.translatable("gui.jaymoskingdoms.story.skip_load.ask");
		} else if (!ready && skippable && waitFrom >= 0L && now - waitFrom >= SLOW_MS) {
			note = Component.translatable("gui.jaymoskingdoms.story.hold.slow");
		}
		if (note != null) {
			java.util.List<FormattedCharSequence> noteLines = this.font.split(note, Math.min(HINT_W + 80, this.width - 32));
			int ny = lineY - (noteLines.size() - 1) * Ui.LINE;
			for (FormattedCharSequence line : noteLines) {
				graphics.text(this.font, line, cx - this.font.width(line) / 2, ny, Ui.HINT);
				ny += Ui.LINE;
			}
		}
	}

	/** The wheel: up goes back to the hint before, down on to the next (a new one off the deck past the last shown). */
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		long now = System.currentTimeMillis();
		if (scrollY > 0.0) {
			back(now);
		} else if (scrollY < 0.0) {
			this.next(now);
		}
		return true;
	}

	/** Back to the tip before (if there was one). */
	private void back(long now) {
		if (this.tipsGone < 0L && this.at > 0) {
			this.at--;
			this.shownAt = now;
		}
	}

	/** On to the next hint: the one after this among those shown, or a new one off the deck. */
	private void next(long now) {
		if (this.tipsGone >= 0L && this.at >= 0) {
			return;
		}
		if (this.at < this.shown.size() - 1) {
			this.at++;
		} else {
			this.shown.add(dealHint());
			this.at = this.shown.size() - 1;
		}
		this.shownAt = now;
	}

	private java.util.List<FormattedCharSequence> lines(int hint) {
		return this.font.split(Component.translatable("gui.jaymoskingdoms.story.hint." + hint), Math.min(HINT_W, this.width - 32));
	}

	/** How long a hint of {@code lines} lines stays up (ms). */
	private static long stay(int lines) {
		return HINT_MS + Math.max(0, lines - SHORT) * LINE_MS;
	}

	/** Smoothstep: the wipe starts and ends gently. */
	private static double ease(double t) {
		return t * t * (3.0 - 2.0 * t);
	}
}
