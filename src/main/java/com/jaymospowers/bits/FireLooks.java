package com.jaymospowers.bits;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Livelier fire (Andy's smoke picks, 2026-12-02, after Physics Mod's fire look; our own code): the tongue of flame that
 * licks up off burning creatures, bodies and severed parts ({@code client/bits/BurningBodies}) and, through Jaymo's
 * Kingdoms, off burning blocks. Registered on both sides so its sprites load; only the client makes it.
 */
public final class FireLooks {
	/** A tongue of flame: bigger than vanilla's flame, rising fast, shrinking and reddening as it burns out. */
	public static final SimpleParticleType FLAME_LICK = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("flame_lick"),
		FabricParticleTypes.simple(false));

	private FireLooks() {
	}

	/** Loads the class (and so registers the type). */
	public static void init() {
	}
}
