package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoSettings;
import net.minecraft.util.Mth;

/**
 * How a resting nanite body glows this frame: a soft light seeping out between the cubes
 * (it slowly breathes), and now and then a brighter band of light sweeping up from the feet.
 * Right after the nanites are absorbed, that sweep is the body "booting up".
 *
 * @param core how bright the light between the cubes is (0..1)
 * @param scanHeight where the sweeping band is, in blocks above the feet
 * @param scanWidth how thick the band is (blocks)
 * @param scanStrength how bright the band is (0 = no band right now)
 * @param feetY height of the feet in camera space (the band is measured from here)
 * @param violet how far the light has turned violet (0 = nanite cyan; kinetic charge, see KineticLook)
 * @param tint the light's own color (RGB): nanite cyan, or a suited player's light color (see SuitColors)
 */
public record BodyGlow(float core, float scanHeight, float scanWidth, float scanStrength, float feetY, float violet, int tint) {
	public static final BodyGlow NONE = new BodyGlow(0.0F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, com.jaymospowers.power.nanite.form.SuitColors.OWN_LIGHTS);

	/** The same light in another color (suited up, the suit's lights' color). */
	public BodyGlow withTint(final int rgb) {
		return rgb == this.tint ? this : new BodyGlow(this.core, this.scanHeight, this.scanWidth, this.scanStrength, this.feetY, this.violet, rgb);
	}

	/** Light between the cubes while resting. */
	public static final float REST = 0.34F;
	/** Seconds between the gentle sweeps, and how long one takes. */
	private static final float SWEEP_EVERY = 7.0F;
	private static final float SWEEP_TIME = 1.1F;
	/** When the flowing-in of absorbed nanites is over (seconds after absorbing), and how long the boot-up sweep takes. */
	private static final float BOOT_AT = 1.45F;
	private static final float BOOT_TIME = 1.3F;

	public boolean any() {
		return this.core > 0.004F || this.scanStrength > 0.004F;
	}

	/** How strongly the band lights something at this height (0..1, times the band's strength). */
	public float band(final float heightAboveFeet) {
		if (this.scanStrength <= 0.0F) {
			return 0.0F;
		}
		final float d = (heightAboveFeet - this.scanHeight) / this.scanWidth;
		return d * d > 9.0F ? 0.0F : this.scanStrength * (float) Math.exp(-d * d);
	}

	/**
	 * @param seed something different per player, so everyone's sweeps don't line up
	 * @param seconds the player's age in seconds (game time)
	 * @param sinceAbsorbed seconds since this player turned into nanites on your screen (huge if you never saw it)
	 * @param height how tall the body is (blocks)
	 */
	public static BodyGlow resting(final int seed, final float seconds, final float sinceAbsorbed, final float height, final float feetY) {
		return resting(seed, seconds, sinceAbsorbed, height, feetY, KineticLook.Charge.NONE);
	}

	/** The same, with kinetic charge: brighter and more violet as it fills (pulsing quicker when full), flashing as it's let out. */
	public static BodyGlow resting(final int seed, final float seconds, final float sinceAbsorbed, final float height, final float feetY,
		final KineticLook.Charge kinetic) {
		if (!NanoSettings.glow) {
			return NONE;
		}
		float core = REST * (0.84F + 0.16F * Mth.sin(seconds * (Mth.TWO_PI / 3.6F) + seed * 0.7F));
		float scanHeight = 0.0F;
		float scanWidth = 0.16F;
		float scanStrength = 0.0F;

		final float boot = sinceAbsorbed - BOOT_AT;
		if (boot > -0.1F && boot < BOOT_TIME + 0.5F) {
			// just absorbed: a bright band climbs from the feet to the head, lighting the body up as it goes
			final float done = Mth.clamp(boot / BOOT_TIME, 0.0F, 1.0F);
			scanHeight = -0.2F + done * (height + 0.45F);
			scanWidth = 0.17F;
			scanStrength = 0.85F * (1.0F - smooth((boot - BOOT_TIME) / 0.5F));
			core *= smooth(boot / (BOOT_TIME * 0.8F));
		} else {
			final float cycle = ((seconds + (seed & 1023) * 0.731F) % SWEEP_EVERY + SWEEP_EVERY) % SWEEP_EVERY;
			if (cycle < SWEEP_TIME) {
				final float done = cycle / SWEEP_TIME;
				scanHeight = -0.15F + done * (height + 0.3F);
				// (soft: a shimmer passing up through the cubes, not a flash; in the dark it still shows)
				scanStrength = 0.36F * Mth.sin(done * Mth.PI);
			}
		}
		// your own scan pulse: the whole body flashes as every cube pings at once
		core += ScanPulse.bodyFlash(seed);
		float violet = 0.0F;
		if (kinetic.charge() > 0.0F || kinetic.flash() > 0.0F) {
			final float charge = kinetic.charge();
			final float pulse = charge >= 1.0F ? 0.75F + 0.25F * Mth.sin(seconds * Mth.TWO_PI * 1.6F + seed) : 1.0F;
			core += 0.5F * charge * pulse + 1.4F * kinetic.flash();
			violet = Math.min(1.0F, 0.35F + 0.65F * charge + kinetic.flash());
		}
		return new BodyGlow(core, scanHeight, scanWidth, scanStrength, feetY, violet, com.jaymospowers.power.nanite.form.SuitColors.OWN_LIGHTS);
	}

	/** A lava shell this hot (0 to 1): molten light between the cubes, over whatever light they had. */
	public BodyGlow molten(final float heat) {
		return heat <= 0.0F || !NanoSettings.glow ? this
			: new BodyGlow(Math.max(this.core, 1.2F * heat), this.scanHeight, this.scanWidth, this.scanStrength, this.feetY, 0.0F, LavaShellLook.MOLTEN);
	}

	/** Below this share of a full pool the nanites are nearly out: their light stutters, and a resting body shows its cubes now and then. */
	public static final float LOW = 0.15F;

	/**
	 * How bright the nanites' light is for this much energy (0 to 1 of a full pool): there's no energy bar, the light is the
	 * gauge. Full shines as normal, it dims as the pool runs down, and nearly out it stutters.
	 */
	public static float energyLight(final float energy, final float seconds, final int seed) {
		float light = 0.35F + 0.65F * Mth.clamp(energy, 0.0F, 1.0F);
		if (energy < LOW) {
			final float t = seconds * 7.3F + (seed & 255) * 0.37F;
			if (Mth.sin(t) * Mth.sin(t * 2.71F + 1.3F) > 0.3F) {
				light *= 0.15F;
			}
		}
		return light;
	}

	/** Nearly out: for a few ticks every two and a half seconds the skin slips and the cubes show through (see PlayerFrame.realSkin). */
	public static boolean slipping(final float energy, final float ageTicks, final int seed) {
		return energy < LOW && Math.floorMod((int) ageTicks + seed * 13, 50) < 3;
	}

	/** This light, as bright as the energy left allows (see {@link #energyLight}). */
	public BodyGlow withEnergy(final float light) {
		return light >= 0.999F ? this
			: new BodyGlow(this.core * light, this.scanHeight, this.scanWidth, this.scanStrength * light, this.feetY, this.violet, this.tint);
	}

	/**
	 * The skin closing over the cubes just after a change: a bright band runs up the body from the feet ({@code done} 0 to 1), and the
	 * light between the cubes goes out behind it.
	 */
	public BodyGlow fusing(final float done, final float height) {
		final float d = Mth.clamp(done, 0.0F, 1.0F);
		return new BodyGlow(this.core * (1.0F - d), -0.15F + d * (height + 0.3F), 0.2F, 0.9F * Mth.sin(Math.max(0.15F, d) * Mth.PI),
			this.feetY, this.violet, this.tint);
	}

	/** Just the steady light (your first-person arm). */
	public static BodyGlow steady(final float seconds) {
		if (!NanoSettings.glow) {
			return NONE;
		}
		return new BodyGlow(REST * (0.84F + 0.16F * Mth.sin(seconds * (Mth.TWO_PI / 3.6F))), 0.0F, 1.0F, 0.0F, 0.0F, 0.0F,
			com.jaymospowers.power.nanite.form.SuitColors.OWN_LIGHTS);
	}

	private static float smooth(final float x) {
		if (x <= 0.0F) {
			return 0.0F;
		}
		if (x >= 1.0F) {
			return 1.0F;
		}
		return x * x * (3.0F - 2.0F * x);
	}
}
