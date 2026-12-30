package com.jaymoskingdoms.client.music;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PlaceThemes;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * The music of the places, from the Medieval Music pack's tracks ({@code sounds/music/*.ogg} in the pack, reached
 * through {@code place_music.<track>} in sounds.json). The server says which place you are in ({@link PlaceThemes}); each
 * place has its own tracks ({@link #TRACKS}). Like the game's own music, a track comes now and then, not all the time:
 * after one ends (played through, or faded out as you left its place) the next waits as long as the game would wait
 * between songs ({@link #rest}: 10 to 20 minutes, shorter on the Music Frequency option's Frequent and Constant), and
 * none starts while the game's own music is playing. Leaving the place (or the server saying nothing for
 * {@link #SILENCE} ticks) fades a track out over {@link #FADE_OUT} ticks.
 * <p>Andy: music fades out after 3 minutes if it would play longer. A place track, and the game's own song, that has
 * played {@link #LONGEST} ticks fades out over {@link #LONGEST_FADE} ticks (the game's own is then stopped, which starts
 * its usual wait for the next song).</p>
 * <ul>
 * <li>Only when the pack's file is there: without the pack the sound events resolve to nothing, so nothing is played,
 * and the game's own music is left alone.</li>
 * <li>Every track is {@link SoundSource#MUSIC}, so the Music slider rules it. While one sounds, the game's own music is
 * stopped every {@link #DUCK_EVERY} ticks.</li>
 * <li>A great foe's theme ({@link FoeMusicClient}), a fight's music ({@link SkirmishMusic}) and a scene's music
 * ({@link SceneMusic}) win: this fades out under any of them, and rests after a fight's as after its own.</li>
 * <li>The festival's square plays its tracks louder close to the fire ({@link #FIRE_LOUDER}).</li>
 * <li>A landmark given a song ({@code Landmarks}) plays only that song, and coming to it starts it after
 * {@link #FIRST_WAIT} rather than the whole rest: it's that place's own song (Andy's pick "a song per landmark").</li>
 * </ul>
 */
public final class PlaceMusic {
	static final int FADE_IN = 80, FADE_OUT = 60, DUCK_EVERY = 20, SILENCE = PlaceThemes.REPEAT_TICKS * 2 + 20;
	/** The rest between one track and the next (ticks): the game's own between songs (Musics.GAME), capped by the Music Frequency option. */
	static final int REST_MIN = 12000, REST_MAX = 24000;
	/** The rest on the Music Frequency option's Constant (ticks), and the first track's wait after joining (both as the game's own music). */
	static final int REST_CONSTANT = 100, FIRST_WAIT = 100;
	/** The longest any track plays before it fades out (ticks; 3 minutes), and that fade (ticks). */
	static final int LONGEST = 3600, LONGEST_FADE = 100;
	/** Loudness of a track, and the festival's (and its fire's) share of it. */
	static final float VOLUME = 1.0F, FESTIVAL = 1.2F, FIRE_LOUDER = 1.6F;

	/** The pack's tracks (file names under {@code music/}) each place plays. */
	static final Map<String, String[]> TRACKS = Map.of(
		"town", new String[] {"townsong", "greenlands"},
		"tavern", new String[] {"now_we_feast", "celebration"},
		"festival", new String[] {"celebration", "bonfire"},
		"festival_fire", new String[] {"celebration", "bonfire"},
		"marked", new String[] {"marked"},
		"grundar", new String[] {"grundar"},
		"road", new String[] {"now_we_ride", "the_road_home"},
		"war", new String[] {"behind_the_sword", "might_magic"},
		"far_longbone", new String[] {"far_longbone"},
		"far_lastlight", new String[] {"far_lastlight"});

	/** The place you are told you are in ("" none), when you were told, and the tick clock. */
	private static String place = "";
	private static long lastTold;
	private static long age;
	private static long nextAt;
	private static @Nullable Track current;
	/** The game's own song now playing (its language key), since when, and whether its fade has the Music category turned down. */
	private static @Nullable String gameSong;
	private static long gameSongSince;
	private static boolean gameSongFading;
	private static String lastTrack = "";
	private static boolean fightWas;

	private PlaceMusic() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(PlaceThemes.Play.TYPE, (payload, context) -> {
			lastTold = age;
			String was = place;
			place = payload.place();
			if (!place.equals(was) && (place.startsWith(PlaceThemes.LANDMARK) || place.startsWith(PlaceThemes.PLAYED) || place.startsWith(PlaceThemes.FAR))
				&& (current == null || !current.group.equals(group(place)))) {
				// come to a landmark with a song, or a wayfarer Musician starts playing: it plays soon, not after the usual rest
				nextAt = Math.min(nextAt, age + FIRST_WAIT);
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(PlaceMusic::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> hush());
	}

	private static void hush() {
		if (current != null) {
			current.end();
		}
		current = null;
		place = "";
		nextAt = age + FIRST_WAIT;
		if (gameSongFading) {
			Minecraft.getInstance().getSoundManager().updateCategoryVolume(SoundSource.MUSIC, 1.0F);
			gameSongFading = false;
		}
		gameSong = null;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.isPaused()) {
			return;
		}
		if (minecraft.player == null || minecraft.level == null) {
			if (current != null || !place.isEmpty()) {
				hush();
			}
			return;
		}
		age++;
		capGameSong(minecraft);
		// a fight's music counts as a song: the next track rests after it as after one of ours
		boolean fight = SkirmishMusic.sounding();
		if (fightWas && !fight) {
			nextAt = Math.max(nextAt, age + rest(minecraft));
		}
		fightWas = fight;
		if (!place.isEmpty() && age - lastTold > SILENCE) {
			place = "";
		}
		// a track that ran out on its own is never told to stop by the sound engine: it is no longer active (not just after it starts)
		boolean over = current != null && (current.isStopped() || age - current.born > 40 && !minecraft.getSoundManager().isActive(current));
		if (current != null && (over || current.faded())) {
			nextAt = age + rest(minecraft);
			current.end();
			current = null;
		}
		if (current != null) {
			// a track of another place that is still sounding as you leave it fades out; the place's own runs on
			current.wanted = group(place).equals(current.group) && !FoeMusicClient.sounding() && !SkirmishMusic.sounding()
				&& SceneMusic.cover() <= 0.0F && age - current.born < LONGEST;
			current.fadeTicks = age - current.born < LONGEST ? FADE_OUT : LONGEST_FADE;
			if (age % DUCK_EVERY == 0 && minecraft.getMusicManager() != null) {
				minecraft.getMusicManager().stopPlaying();
			}
			return;
		}
		String[] tracks = tracks(place);
		if (tracks == null || age < nextAt || FoeMusicClient.sounding() || SkirmishMusic.sounding() || SceneMusic.cover() > 0.0F) {
			return;
		}
		if (minecraft.getMusicManager() != null && minecraft.getMusicManager().getCurrentMusicTranslationKey() != null) {
			// the game's own song is on: this one waits its turn, as if that song had been ours
			nextAt = age + rest(minecraft);
			return;
		}
		start(minecraft, tracks);
	}

	/** The game's own song fades out after {@link #LONGEST} ticks, then stops (its music manager then waits as usual). */
	private static void capGameSong(Minecraft minecraft) {
		MusicManager music = minecraft.getMusicManager();
		String song = music == null ? null : music.getCurrentMusicTranslationKey();
		if (song == null || !song.equals(gameSong)) {
			if (gameSongFading) {
				minecraft.getSoundManager().updateCategoryVolume(SoundSource.MUSIC, 1.0F);
				gameSongFading = false;
			}
			gameSong = song;
			gameSongSince = age;
			return;
		}
		long over = age - gameSongSince - LONGEST;
		if (over < 0) {
			return;
		}
		float gain = 1.0F - over / (float)LONGEST_FADE;
		if (gain <= 0.0F) {
			music.stopPlaying();
			minecraft.getSoundManager().updateCategoryVolume(SoundSource.MUSIC, 1.0F);
			gameSongFading = false;
			gameSong = null;
			return;
		}
		minecraft.getSoundManager().updateCategoryVolume(SoundSource.MUSIC, gain * gain);
		gameSongFading = true;
	}

	/** How long to rest before the next track (ticks): what the game waits between its own songs on the Music Frequency option. */
	private static int rest(Minecraft minecraft) {
		MusicManager.MusicFrequency frequency = minecraft.options.musicFrequency().get();
		if (frequency == MusicManager.MusicFrequency.CONSTANT) {
			return REST_CONSTANT;
		}
		int cap = frequency == MusicManager.MusicFrequency.FREQUENT ? 10 * 1200 : 20 * 1200;
		int min = Math.min(REST_MIN, cap), max = Math.min(REST_MAX, cap);
		return min + minecraft.level.getRandom().nextInt(max - min + 1);
	}

	/** The tracks {@code place} plays, or null: a landmark's own song, or the place's. */
	private static String @Nullable [] tracks(String place) {
		if (place.startsWith(PlaceThemes.LANDMARK) || place.startsWith(PlaceThemes.PLAYED)) {
			String song = place.substring(place.indexOf(':') + 1);
			return song.isEmpty() ? null : new String[] {song};
		}
		return TRACKS.get(place);
	}

	/** The festival's square and its fire share their tracks; a Musician's song is the landmark's song (it runs on as they stop). */
	private static String group(String place) {
		return place.startsWith("festival") ? "festival"
			: place.startsWith(PlaceThemes.PLAYED) ? PlaceThemes.LANDMARK + place.substring(PlaceThemes.PLAYED.length()) : place;
	}

	/** How loud a track is where you are now. */
	private static float loudness() {
		return VOLUME * (place.equals("festival_fire") ? FIRE_LOUDER : place.startsWith("festival") ? FESTIVAL : 1.0F);
	}

	/** Where {@code track} is kept: the Far Shore's are our own mod's (from Vis's The End Update), the rest the Medieval Music pack's. */
	static Identifier file(String track) {
		String path = "sounds/music/" + track + ".ogg";
		return track.startsWith(PlaceThemes.FAR) ? JaymosKingdoms.id(path) : Identifier.withDefaultNamespace(path);
	}

	private static void start(Minecraft minecraft, String[] tracks) {
		RandomSource random = minecraft.level.getRandom();
		String pick;
		do {
			pick = tracks[random.nextInt(tracks.length)];
		} while (pick.equals(lastTrack) && tracks.length > 1);
		// without the pack there is no file: nothing is played, and the game's own music goes on
		if (minecraft.getResourceManager().getResource(file(pick)).isEmpty()) {
			nextAt = age + REST_MAX;
			return;
		}
		lastTrack = pick;
		current = new Track(group(place), JaymosKingdoms.id("place_music." + pick));
		minecraft.getSoundManager().play(current);
		if (minecraft.getMusicManager() != null) {
			minecraft.getMusicManager().stopPlaying();
		}
	}

	/** One track, faded in as it starts and out when it is no longer wanted. */
	private static final class Track extends AbstractTickableSoundInstance {
		final String group;
		boolean wanted = true;
		int fadeTicks = FADE_OUT;
		float gain;
		final long born = age;

		Track(String group, Identifier event) {
			super(SoundEvent.createVariableRangeEvent(event), SoundSource.MUSIC, SoundInstance.createUnseededRandom());
			this.group = group;
			this.volume = 0.0001F;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
		}

		void end() {
			this.stop();
		}

		boolean faded() {
			return !this.wanted && this.gain <= 0.0F;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			this.gain = Mth.clamp(this.gain + (this.wanted ? 1.0F / FADE_IN : -1.0F / this.fadeTicks), 0.0F, 1.0F);
			this.volume = Math.max(0.0001F, loudness() * this.gain * this.gain);
		}
	}
}
