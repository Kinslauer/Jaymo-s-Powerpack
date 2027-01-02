package com.jaymospowers.client.sound;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.mixin.ChannelSourceAccessor;
import com.jaymospowers.client.mixin.SoundEngineAccessor;
import com.jaymospowers.client.mixin.SoundManagerAccessor;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.EXTEfx;

/**
 * The music, shaped by the fight (Andy's AAA polish tips, 2026-12-02): one low-pass filter (OpenAL's EFX) laid on the
 * music playing (the Music volume's sounds: the game's tracks and our scenes'; a jukebox's disc isn't touched).
 * <ul>
 * <li><b>Hit:</b> the music goes muffled for a moment, its high end cut to {@link #HIT_HF} and back over
 * {@link #HIT_RECOVER} ticks.</li>
 * <li><b>Your heavy:</b> while it's held back the music sinks a little ({@link #HOLD_GAIN}); as it's let go, a few ticks
 * before it lands, it dips to {@link #DIP_GAIN} and stays down until the blow has landed, then comes back over
 * {@link #DIP_RECOVER} ticks: the blow lands in the gap.</li>
 * </ul>
 * With no EFX on this machine's sound device, none of it happens. Each new sound's source has the filter taken off it
 * first ({@link #fresh}, from {@code BlastSoundEngineMixin}), so a source the music used and gave back is clean.
 */
public final class MusicFilter {
	// ===== the knobs ================================================================================================
	/** Hit: the high end left at its worst (0-1), and how many ticks it takes to come back. */
	static final float HIT_HF = 0.12F;
	static final int HIT_RECOVER = 24;
	/** A heavy held back: the music's loudness while it is (0-1). Let go: its loudness at the dip, the ticks it takes to come back after the blow lands. */
	static final float HOLD_GAIN = 0.8F, DIP_GAIN = 0.4F;
	static final int DIP_RECOVER = 20;
	/** How fast the hold's sink comes and goes (a share a tick). */
	static final float HOLD_EASE = 0.15F;
	/** Lying downed, the world's sounds are dulled again this often (ticks). */
	static final int WORLD_EVERY = 3;
	// ================================================================================================================

	/** How muffled (0-1, 1 at the hit), how far into its recovery; the dip: ticks still held down, ticks into its recovery. */
	private static float muffle;
	private static int dipHold, dipAge = Integer.MAX_VALUE / 2;
	/** The heavy's sink (0-1), and whether it was asked for this tick. */
	private static float sink;
	private static boolean holdingNow;
	/** What the music was last given (1, 1: untouched). */
	private static float sentGain = 1.0F, sentHf = 1.0F;
	/** The filter (made on the sound thread on first use; 0 none yet, -1 no EFX here), and whether it's ever been laid on. */
	private static volatile int filter;
	private static volatile boolean everLaid;

	private MusicFilter() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(MusicFilter::tick);
	}

	/** You were hit. */
	public static void hit() {
		muffle = 1.0F;
	}

	/** Your heavy is held back (asked each tick it is). */
	public static void holding() {
		holdingNow = true;
	}

	/** Your heavy was let go and lands in {@code landsIn} ticks. */
	public static void dip(int landsIn) {
		dipHold = landsIn + 1;
		dipAge = 0;
	}

	private static void tick(Minecraft minecraft) {
		if (muffle > 0.0F) {
			muffle = Math.max(0.0F, muffle - 1.0F / HIT_RECOVER);
		}
		sink = Mth.clamp(sink + (holdingNow ? HOLD_EASE : -HOLD_EASE), 0.0F, 1.0F);
		holdingNow = false;
		float dipped;
		if (dipHold > 0) {
			dipHold--;
			dipped = 1.0F;
		} else {
			dipAge++;
			dipped = dipAge >= DIP_RECOVER ? 0.0F : 1.0F - dipAge / (float) DIP_RECOVER;
		}
		float gain = Math.min(Mth.lerp(sink, 1.0F, HOLD_GAIN), Mth.lerp(dipped * dipped, 1.0F, DIP_GAIN));
		// the high end eases back like a breath let out: quick at first, slow at the end
		float hf = Mth.lerp(muffle * muffle, 1.0F, HIT_HF);
		boolean neutral = gain >= 0.999F && hf >= 0.999F;
		if (neutral && sentGain >= 0.999F && sentHf >= 0.999F || filter < 0) {
			return;
		}
		sentGain = neutral ? 1.0F : gain;
		sentHf = neutral ? 1.0F : hf;
		lay(minecraft, sentGain, sentHf);
	}

	/** Lays the filter at this loudness and high end on every music channel playing (or takes it off at 1, 1). */
	private static void lay(Minecraft minecraft, float gain, float hf) {
		SoundEngine engine = ((SoundManagerAccessor) minecraft.getSoundManager()).jaymospowers$engine();
		SoundEngineAccessor access = (SoundEngineAccessor) engine;
		List<SoundInstance> music = new ArrayList<>(access.jaymospowers$bySource().get(SoundSource.MUSIC));
		for (SoundInstance sound : music) {
			ChannelAccess.ChannelHandle handle = access.jaymospowers$channels().get(sound);
			if (handle != null && !handle.isStopped()) {
				handle.execute(channel -> set(((ChannelSourceAccessor) channel).jaymospowers$source(), gain, hf));
			}
		}
	}

	/** How dulled the world's sounds were last made (0: not at all), and ticks since they were laid. */
	private static float worldDull;
	private static int worldAge;

	/**
	 * Lying downed ({@code DownFeel}, each tick): every sound but the music, the menus and the heartbeat loses its high end by
	 * {@code down} (0-1). Laid again every few ticks, as new sounds start; taken off once, when it's over. Costs nothing
	 * while nobody's down; down, one pass over the sounds playing every {@code WORLD_EVERY} ticks.
	 */
	public static void world(Minecraft minecraft, float down) {
		// (under the Maelstrom's water everything's heard through it)
		float dull = Math.max(down, com.jaymospowers.client.power.darktide.DarktideWaterClient.dull(minecraft));
		if (dull <= 0.0F && worldDull <= 0.0F || filter < 0) {
			return;
		}
		if (dull > 0.0F && ++worldAge < WORLD_EVERY) {
			return;
		}
		worldAge = 0;
		worldDull = dull;
		SoundEngine engine = ((SoundManagerAccessor) minecraft.getSoundManager()).jaymospowers$engine();
		SoundEngineAccessor access = (SoundEngineAccessor) engine;
		for (SoundSource source : SoundSource.values()) {
			if (source == SoundSource.MUSIC || source == SoundSource.UI || source == SoundSource.MASTER) {
				continue;
			}
			for (SoundInstance sound : new ArrayList<>(access.jaymospowers$bySource().get(source))) {
				ChannelAccess.ChannelHandle handle = access.jaymospowers$channels().get(sound);
				if (handle != null && !handle.isStopped() && !com.jaymospowers.client.wounds.BlackoutHush.cue(sound)) {
					handle.execute(channel -> set(((ChannelSourceAccessor) channel).jaymospowers$source(), 1.0F, 1.0F - dull));
				}
			}
		}
	}

	/** On the sound thread: the filter onto {@code source} (or off it, at 1, 1). */
	private static void set(int source, float gain, float hf) {
		try {
			if (gain >= 0.999F && hf >= 0.999F) {
				AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
				return;
			}
			if (filter == 0) {
				int made = EXTEfx.alGenFilters();
				EXTEfx.alFilteri(made, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
				filter = made;
			}
			// a filter's settings are copied as it's laid on, so it's set and laid again each time
			EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, Mth.clamp(gain, 0.0F, 1.0F));
			EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, Mth.clamp(hf, 0.0F, 1.0F));
			AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter);
			everLaid = true;
			AL10.alGetError();
		} catch (RuntimeException | LinkageError e) {
			if (filter >= 0) {
				JaymosPowers.LOGGER.info("No OpenAL EFX here: the music won't dip or muffle in a fight ({})", e.toString());
			}
			filter = -1;
		}
	}

	/** On the sound thread, as any sound's channel is set up: a source the music once had is handed over clean. */
	public static void fresh(int source) {
		if (everLaid) {
			try {
				AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
				AL10.alGetError();
			} catch (RuntimeException | LinkageError ignored) {
				// nothing was laid, so nothing to take off
			}
		}
	}
}
