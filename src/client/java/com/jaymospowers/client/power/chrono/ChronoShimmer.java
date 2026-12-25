package com.jaymospowers.client.power.chrono;

import com.jaymospowers.JaymosPowers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The shimmer of a Chrono's glyphs ({@link ChronoGlyphs}): one soft glassy loop that goes with him, faint while he stands
 * and rising as he moves. How loud it is hangs on how near the camera is (Andy: "heard louder whenever the camera is
 * close"), so he hears more of it himself in first person than in third.
 */
final class ChronoShimmer extends AbstractTickableSoundInstance {
	static final SoundEvent SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("chrono.glyph_shimmer"));
	/** Full within {@code NEAR} blocks of the camera, silent by {@code FAR}. */
	static final double NEAR = 3.0, FAR = 16.0;
	/** Its volume and pitch standing still, and at {@code FULL_SPEED} (blocks a tick, a sprint) and over. */
	static final float STILL_VOLUME = 0.12F, MOVING_VOLUME = 0.6F, STILL_PITCH = 0.95F, MOVING_PITCH = 1.12F;
	static final double FULL_SPEED = 0.28;
	/** How fast it eases toward what it should be (share a tick), and the volume a dying one stops at. */
	static final float EASE = 0.2F, SILENT = 0.004F;

	private final ChronoGlyphs.Swarm swarm;
	private int age;

	private ChronoShimmer(ChronoGlyphs.Swarm swarm) {
		super(SOUND, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
		this.swarm = swarm;
		this.looping = true;
		this.delay = 0;
		// the reach is worked out here, from the camera; the engine only places it left and right
		this.attenuation = SoundInstance.Attenuation.NONE;
		this.volume = SILENT;
		this.pitch = STILL_PITCH;
		this.follow();
	}

	/** Keeps {@code swarm}'s shimmer going while the camera is in reach (call every tick; the engine can drop a sound). */
	static void keep(ChronoGlyphs.Swarm swarm) {
		if (near(cameraDistance(swarm)) <= 0.0F) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		ChronoShimmer playing = swarm.shimmer;
		if (playing == null || playing.isStopped() || playing.age > 20 && !minecraft.getSoundManager().isActive(playing)) {
			if (playing != null && !playing.isStopped()) {
				playing.stop();
			}
			swarm.shimmer = new ChronoShimmer(swarm);
			minecraft.getSoundManager().play(swarm.shimmer);
		}
	}

	private static double cameraDistance(ChronoGlyphs.Swarm swarm) {
		return Minecraft.getInstance().gameRenderer.mainCamera().position().distanceTo(swarm.middle());
	}

	/** How much of it is heard {@code distance} blocks from the camera (0-1). */
	static float near(double distance) {
		float share = (float)Mth.clamp((FAR - distance) / (FAR - NEAR), 0.0, 1.0);
		return share * share;
	}

	/** How much he is moving, 0 standing to 1 at a sprint. */
	static float moving(double speed) {
		return (float)Mth.clamp(speed / FULL_SPEED, 0.0, 1.0);
	}

	private void follow() {
		Vec3 at = this.swarm.middle();
		this.x = at.x;
		this.y = at.y;
		this.z = at.z;
	}

	@Override
	public void tick() {
		this.age++;
		this.follow();
		float moving = moving(this.swarm.speed);
		float near = near(cameraDistance(this.swarm));
		float volume = this.swarm.live ? near * Mth.lerp(moving, STILL_VOLUME, MOVING_VOLUME) : 0.0F;
		this.volume += (volume - this.volume) * EASE;
		this.pitch += (Mth.lerp(moving, STILL_PITCH, MOVING_PITCH) - this.pitch) * EASE;
		if (this.volume < SILENT && (!this.swarm.live || near <= 0.0F)) {
			this.stop();
		}
	}
}
