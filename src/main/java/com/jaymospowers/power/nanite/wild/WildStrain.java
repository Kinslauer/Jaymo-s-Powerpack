package com.jaymospowers.power.nanite.wild;

import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * The three strains of wild nanites (Andy's follow-up picks f1 to f4, 2026-12-22), like the symbiotes' black, red and
 * white. Each pulses from black up to its own colour and leaves its own footsteps.
 * <ul>
 * <li><b>Amethyst</b>, the usual: hungry; it hunts a host.</li>
 * <li><b>Crimson</b>, rare and wild: it goes for anything living near it, burns through the mobs it takes, and pushes a
 * player it takes to rage in a fight, like the red symbiote.</li>
 * <li><b>Silver</b>, calm: it never lashes first, slowly mends whoever it's in, and waits to be found.</li>
 * </ul>
 */
public enum WildStrain {
	AMETHYST(0xA861FF, 7),
	CRIMSON(0xE0303A, 2),
	SILVER(0xD8DEE6, 1);

	/** The colour it pulses up to (from black). */
	public final int color;
	/** Out of every ten swarms that fall, how many are this one (f3: 7, 2, 1). */
	public final int weight;

	WildStrain(final int color, final int weight) {
		this.color = color;
		this.weight = weight;
	}

	/** A strain for a swarm that just fell: seven in ten amethyst, two crimson, one silver. */
	public static WildStrain roll(final RandomSource random) {
		int pick = random.nextInt(10);
		for (WildStrain strain : values()) {
			if (pick < strain.weight) {
				return strain;
			}
			pick -= strain.weight;
		}
		return AMETHYST;
	}

	/** The strain kept as a number (its order here), or null for none or a number that names none. */
	public static @Nullable WildStrain of(final @Nullable Integer saved) {
		return saved == null || saved < 0 || saved >= values().length ? null : values()[saved];
	}

	/** Its colour at {@code time} (seconds, or any steady clock): from near-black up to its own colour and back, about every two seconds. */
	public int pulse(final double time) {
		return pulsed(this.color, 0.5F + 0.5F * (float) Math.sin(time * Math.PI)) & 0xFFFFFF;
	}

	/** A strain's {@code color} this far up from near-black (0 to 1; opaque). */
	public static int pulsed(final int color, final float t) {
		final int r = (int) (0x14 + (((color >> 16) & 0xFF) - 0x14) * t);
		final int g = (int) (0x0C + (((color >> 8) & 0xFF) - 0x0C) * t);
		final int b = (int) (0x1A + ((color & 0xFF) - 0x1A) * t);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}
}
