package com.jaymoskingdoms.client;

import com.jaymoskingdoms.StoryIntro;
import com.jaymoskingdoms.Voices;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-16): "when you reincarnate for the first time or first join the server the screen should stay black then
 * start writing like the end of the game 'who...are you?' slowly, without the elipse dots" (the dots only mark the pause).
 * On a rebirth: "you're back?!....who are you....now?". His picks: the line types on black while the world loads behind it,
 * white, centred, the game font at double size, about 0.15 s a letter, 1.5 s at each pause, held 2 s; the narrator reads it
 * once it's out; a click or key finishes it, a second goes on; a rebirth's white light fades back down to black first. Then
 * the line glides up and shrinks into the story's own "Who are you?" title as the page fades in, or, with the world still
 * loading, fades and the tips screen takes over ({@link StoryHoldScreen}).
 *
 * <p>The line is a lang key whose pauses are marked {@code |} ({@code gui.jaymoskingdoms.intro.join/reborn}); each piece
 * is typed, then the pause, and the pieces are shown joined by spaces.
 */
final class StoryIntroScreen extends Screen {
	/** Black before the first letter on a first join (ms). */
	private static final long BLACK_MS = 1000L;
	/** A rebirth's white light fading down to black (ms), then a beat of black. */
	private static final long WHITE_MS = 1500L, WHITE_BEAT_MS = 500L;
	/** Each letter (ms), each pause (ms), and how long the whole line stays once out (ms). */
	private static final long CHAR_MS = 150L, PAUSE_MS = 1500L, HOLD_MS = 2000L;
	/** The glide up into the page's title (ms), and the fade when the tips screen comes next instead (ms). */
	static final long GLIDE_MS = 700L, FADE_MS = 400L;
	/** How long the line waits, once held, for the story to be asked before the screen gives up and goes (ms). */
	private static final long GIVE_UP_MS = 10000L;
	/** Where the story's picker pages put their title: {@code PickerLayout.header} at the top of a page fitted from 0. */
	static final int TITLE_Y = 5;
	private static final int WHITE = 0xFFFFFF;

	/** An intro the server asked for, not yet on screen (null: none): whether it's a rebirth's. */
	private static @Nullable Boolean pending;
	/** The narrator reading the line, while it reads. */
	private static @Nullable SimpleSoundInstance reading;

	private final boolean reborn;
	private final List<String> pieces = new ArrayList<>();
	private final String full;
	/** When the screen came up, when the first letter may type, and when the line was all out (ms; -1: not yet). */
	private long openedAt = -1L, typeFrom, outAt = -1L;
	/** When it began going on (ms; -1: not yet), and whether into the story (a glide) or the tips (a fade). */
	private long goingAt = -1L;
	private boolean toStory;

	private StoryIntroScreen(boolean reborn) {
		super(Component.empty());
		this.reborn = reborn;
		String line = Component.translatable(reborn ? "gui.jaymoskingdoms.intro.reborn" : "gui.jaymoskingdoms.intro.join").getString();
		for (String piece : line.split("\\|")) {
			if (!piece.isBlank()) {
				this.pieces.add(piece.strip());
			}
		}
		this.full = String.join(" ", this.pieces);
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(StoryIntro.Intro.TYPE, (payload, context) -> {
			pending = payload.reborn();
			StoryCurtain.raise();
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (pending == null || minecraft.player == null) {
				return;
			}
			// (over the story's own screens, which come back once it's gone; anything else, such as the world still
			// loading, is waited out)
			Screen screen = minecraft.gui.screen();
			if (screen == null || screen instanceof LifeStoryScreen || screen instanceof StoryHoldScreen) {
				boolean reborn = pending;
				pending = null;
				LifeStoryScreen.hush();
				StoryHoldScreen.hush(minecraft);
				minecraft.gui.setScreen(new StoryIntroScreen(reborn));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			pending = null;
			reading = null;
		});
	}

	/** Whether an intro is up or about to be: the story's screens wait for it, and the curtain stays down. */
	static boolean active() {
		return pending != null || Minecraft.getInstance().gui.screen() instanceof StoryIntroScreen;
	}

	/** Whether the narrator is still reading the intro's line (the tips screen's narrator waits for it). */
	static boolean speaking() {
		if (reading == null) {
			return false;
		}
		if (!Minecraft.getInstance().getSoundManager().isActive(reading) && System.currentTimeMillis() - outAtGlobal > 500L) {
			reading = null;
			return false;
		}
		return true;
	}

	/** When the narrator's line began (ms), so a sound not yet picked up by the engine still counts as reading. */
	private static long outAtGlobal;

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

	/** How many letters of the line are out {@code since} ms after typing began (pauses come between the pieces). */
	private int typed(long since) {
		int shown = 0;
		long t = since;
		for (int i = 0; i < this.pieces.size(); i++) {
			String piece = this.pieces.get(i);
			if (i > 0) {
				if (t < PAUSE_MS) {
					return shown;
				}
				t -= PAUSE_MS;
				// (the space before the next piece comes with its first letter)
				shown++;
			}
			long need = piece.length() * CHAR_MS;
			if (t < need) {
				return shown + (int)(t / CHAR_MS);
			}
			t -= need;
			shown += piece.length();
		}
		return this.full.length();
	}

	/** The line is all out: the narrator reads it, and the story's first page won't read its title over again. */
	private void out(long now) {
		if (this.outAt >= 0L) {
			return;
		}
		this.outAt = now;
		if (NarratorSetting.squelched()) {
			return;
		}
		Holder<SoundEvent> voice = this.reborn ? Voices.of("story.jaymoskingdoms.intro.reborn") : null;
		// (a rebirth's line not yet recorded: the narrator says the page's own "Who are you?")
		if (voice == null) {
			voice = Voices.of("story.jaymoskingdoms.gender.title");
		}
		if (voice != null) {
			reading = SimpleSoundInstance.forUI(voice.value(), 1.0F, 1.0F);
			outAtGlobal = now;
			Minecraft.getInstance().getSoundManager().play(reading);
			LifeStoryScreen.introSpoke();
		}
	}

	/** The line held long enough (or hurried on): into the story, or to the tips if the world's still loading. */
	private void goOn(long now) {
		if (this.goingAt >= 0L) {
			return;
		}
		this.goingAt = now;
		this.toStory = !StoryHoldScreen.holding();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		long now = System.currentTimeMillis();
		if (this.openedAt < 0L) {
			this.openedAt = now;
			this.typeFrom = now + (this.reborn ? WHITE_MS + WHITE_BEAT_MS : BLACK_MS);
		}
		graphics.fill(0, 0, this.width, this.height, StoryCurtain.BLACK);
		if (this.reborn && now - this.openedAt < WHITE_MS) {
			// the light they went into fades back down to black
			float white = 1.0F - ease((now - this.openedAt) / (float)WHITE_MS);
			graphics.fill(0, 0, this.width, this.height, alpha(white) | WHITE);
		}
		int shown = now < this.typeFrom ? 0 : typed(now - this.typeFrom);
		if (shown >= this.full.length()) {
			out(now);
		}
		if (this.outAt >= 0L && this.goingAt < 0L) {
			if (now - this.outAt >= HOLD_MS && (StoryHoldScreen.holding() || LifeStoryScreen.owed() || now - this.outAt >= GIVE_UP_MS)) {
				goOn(now);
			}
		}

		int scale = this.font.width(this.full) * 2 <= this.width - 16 ? 2 : 1;
		float s = scale, y = this.height / 2.0F - this.font.lineHeight * scale / 2.0F, colourMix = 0.0F, fade = 1.0F;
		float x = (this.width - this.font.width(this.full) * s) / 2.0F;
		if (this.goingAt >= 0L) {
			long into = now - this.goingAt;
			if (this.toStory) {
				// up and down to the page's title, gold as it is
				float t = ease(Math.min(1.0F, into / (float)GLIDE_MS));
				s = scale + (1.0F - scale) * t;
				y = y + (TITLE_Y - y) * t;
				x = (this.width - this.font.width(this.full) * s) / 2.0F;
				colourMix = t;
				// (a rebirth's line isn't the page's: it fades as it reaches the top, and the page's own title fades in)
				if (this.reborn) {
					fade = 1.0F - t;
				}
				if (into >= GLIDE_MS) {
					arrive(true);
					return;
				}
			} else {
				fade = 1.0F - Math.min(1.0F, into / (float)FADE_MS);
				if (into >= FADE_MS) {
					arrive(false);
					return;
				}
			}
		}
		if (shown > 0 && fade > 0.0F) {
			int colour = alpha(fade) | mix(WHITE, LifeStoryScreen.ACCENT & 0xFFFFFF, colourMix);
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(s, s);
			graphics.text(this.font, this.full.substring(0, shown), 0, 0, colour, false);
			graphics.pose().popMatrix();
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** The intro is over: the story's page comes up (fading in under its title), or the screen goes for the tips. */
	private void arrive(boolean story) {
		Minecraft minecraft = Minecraft.getInstance();
		if (story && LifeStoryScreen.owed()) {
			LifeStoryScreen.arriving(!this.reborn);
			minecraft.gui.setScreen(new LifeStoryScreen(true));
		} else {
			// (the tips screen, the story or MCA's creator open on the empty screen, as they always have)
			minecraft.gui.setScreen(null);
		}
	}

	/** A click or key: the line all out at once, or, once it is, on. */
	private void hurry() {
		long now = System.currentTimeMillis();
		if (this.openedAt < 0L || this.goingAt >= 0L) {
			return;
		}
		if (this.outAt < 0L) {
			// (whatever was left of the white or the black goes with the wait)
			this.typeFrom = now - Long.MAX_VALUE / 4;
			this.openedAt = Math.min(this.openedAt, now - WHITE_MS);
			out(now);
		} else {
			goOn(now);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		hurry();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		hurry();
		return true;
	}

	private static float ease(float t) {
		float c = Math.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	private static int alpha(float a) {
		return Math.clamp(Math.round(a * 255.0F), 0, 255) << 24;
	}

	private static int mix(int from, int to, float t) {
		int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
		int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
		int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
		return r << 16 | g << 8 | b;
	}
}
