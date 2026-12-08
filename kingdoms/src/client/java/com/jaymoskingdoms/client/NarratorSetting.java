package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundSource;

/**
 * Andy: "can you make a button in the story to squelch the narrator?" Whether the story's narrator is squelched: the voice
 * reading the life story and its loading screen ({@link LifeStoryScreen}, {@link StoryHoldScreen}). The button stops the
 * line being read at once, and the choice is kept for every later story (a one-line file in the config folder), until
 * the button is pressed again. Spirits' voices aren't the narrator, and aren't touched.
 * <p>Andy (2026-12-04): "left clicking the top right icon should stop the narration, right click should stop music." The
 * same button's right click stops the music while the story is up ({@link #musicStopped}): the game's own songs aren't
 * picked while a story screen is open ({@code tweaks.StoryMusicMixin}), and any music already sounding (the game's, or a
 * place's or scene's track) is stopped every tick. It is kept like the narrator's (its own file), and only rules the
 * story's screens: once the player is set down, music comes as it always does. The tooltip says which click does what.</p>
 */
public final class NarratorSetting {
	/** The button's size: a square with the note on it. */
	static final int SIZE = 16;

	private static boolean loaded, squelched, musicLoaded, musicStopped;

	private NarratorSetting() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(NarratorSetting::tick);
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymoskingdoms-narrator.txt");
	}

	private static Path musicFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymoskingdoms-story-music.txt");
	}

	/** Whether the narrator keeps quiet. */
	static boolean squelched() {
		if (!loaded) {
			loaded = true;
			try {
				Path file = file();
				squelched = Files.exists(file) && Files.readString(file).trim().equals("squelched");
			} catch (IOException | RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't read the narrator setting", e);
			}
		}
		return squelched;
	}

	/** The narrator squelched, or let speak again, and kept so. */
	static void flip() {
		squelched = !squelched();
		try {
			Files.writeString(file(), squelched ? "squelched\n" : "speaking\n");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the narrator setting", e);
		}
		if (squelched) {
			LifeStoryScreen.hush();
			StoryHoldScreen.hush(Minecraft.getInstance());
		}
	}

	/** Whether the music is stopped while the story is up. */
	static boolean musicStopped() {
		if (!musicLoaded) {
			musicLoaded = true;
			try {
				Path file = musicFile();
				musicStopped = Files.exists(file) && Files.readString(file).trim().equals("stopped");
			} catch (IOException | RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't read the story music setting", e);
			}
		}
		return musicStopped;
	}

	/** The story's music stopped, or let play again (a song started at once if the game has one for here), and kept so. */
	static void flipMusic() {
		musicStopped = !musicStopped();
		try {
			Files.writeString(musicFile(), musicStopped ? "stopped\n" : "playing\n");
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't save the story music setting", e);
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (musicStopped) {
			hushMusic(minecraft);
			return;
		}
		MusicManager music = minecraft.getMusicManager();
		Music situational = minecraft.getSituationalMusic();
		if (music != null && situational != null && music.getCurrentMusicTranslationKey() == null) {
			music.startPlaying(situational);
		}
	}

	/** Whether the game's own songs are held off now: the music is stopped and a story screen is up (read by {@code tweaks.StoryMusicMixin}). */
	public static boolean holdsMusic() {
		if (!musicStopped()) {
			return false;
		}
		Screen screen = Minecraft.getInstance().gui.screen();
		return screen instanceof LifeStoryScreen || screen instanceof StoryHoldScreen || StoryCurtain.up();
	}

	private static void tick(Minecraft minecraft) {
		if (holdsMusic()) {
			hushMusic(minecraft);
		}
	}

	/** Every music sound stopped: the game's song (so it waits its usual while), and our own tracks. */
	private static void hushMusic(Minecraft minecraft) {
		MusicManager music = minecraft.getMusicManager();
		if (music != null && music.getCurrentMusicTranslationKey() != null) {
			music.stopPlaying();
		}
		minecraft.getSoundManager().stop(null, SoundSource.MUSIC);
	}

	/** The button at {@code x, y}: a note, dim while the narrator is squelched, struck through while the music is stopped. */
	static Button button(int x, int y) {
		Button b = new FlatButton(x, y, SIZE, SIZE, label(), button -> {
			flip();
			refresh(button);
		}, Ui.DIM) {
			/** Left click (and Enter or Space) squelches the narrator, as any press; right click stops the music. */
			@Override
			public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
				if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && this.active && this.visible && isMouseOver(event.x(), event.y())) {
					playDownSound(Minecraft.getInstance().getSoundManager());
					flipMusic();
					refresh(this);
					return true;
				}
				return super.mouseClicked(event, doubleClick);
			}
		};
		refresh(b);
		return b;
	}

	/** The button's note and tooltip, as the settings stand: which click does what, and what each would do now. */
	static void refresh(Button b) {
		b.setMessage(label());
		b.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.story.sound.title"), Component.translatable(
			squelched() ? "gui.jaymoskingdoms.story.narrator.unsquelch" : "gui.jaymoskingdoms.story.narrator.squelch").append("\n")
			.append(Component.translatable(musicStopped() ? "gui.jaymoskingdoms.story.music.play" : "gui.jaymoskingdoms.story.music.stop")).append("\n")
			.append(Component.translatable("gui.jaymoskingdoms.story.sound.kept"))));
	}

	private static Component label() {
		Component note = Component.literal("♪");
		if (musicStopped()) {
			note = note.copy().withStyle(ChatFormatting.STRIKETHROUGH);
		}
		return squelched() ? note.copy().withColor(Ui.DIM) : note;
	}
}
