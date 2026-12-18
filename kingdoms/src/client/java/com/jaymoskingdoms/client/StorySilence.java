package com.jaymoskingdoms.client;

import com.jaymoskingdoms.StoryStasis;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

/**
 * (Andy 2026-12-16: "it seems the models are being simulated by the real character in world, and i can hear them
 * shivering, can you mute all sound and stop all effects until the player spawns") While the server holds the player
 * over the world to make their character ({@link StoryStasis#SILENCED}), the world is silent: only the story's own
 * sounds are heard, its narrator and button clicks (UI), the music and the voice channel. Everything else (the body
 * shivering, mobs, blocks, weather, ambience, jukeboxes) is played at no volume until they're let down at their start.
 * (Andy 2026-12-18: a shimmering spell sound looped behind "Your start is far off"; picked "mute the world until you
 * land") The silence also lasts through the loading hold that follows ({@link StoryHoldScreen#holding}): the far-start
 * wait, the land coming in and Begin Journey, so the world is first heard once they're let go.
 */
public final class StorySilence {
	/** The sound channels still heard while held, by {@code SoundSource} name. */
	static final Set<String> HEARD = Set.of("master", "music", "ui", "voice");

	private StorySilence() {
	}

	/** Whether the player is held while making their character, or behind the loading hold until they're let go. */
	public static boolean held() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && (Boolean.TRUE.equals(mc.player.getAttached(StoryStasis.SILENCED)) || StoryHoldScreen.holding());
	}

	/** The share of its volume {@code sound} keeps: none for a world sound while held. */
	public static float share(SoundInstance sound) {
		return held() && !HEARD.contains(sound.getSource().getName()) ? 0.0F : 1.0F;
	}
}
