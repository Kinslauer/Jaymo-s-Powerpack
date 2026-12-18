package com.jaymoskingdoms;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Spirit of Fight's hammer sounds (SolarMoon, GPL-3.0, {@code licenses/spirit-of-fight}; Andy's pick b3, 2026-12-18: their
 * sounds come into Kingdoms): the heavy swing and the heavy impact. Jaymo's Powers' hammer set (combat.HammerSet) plays
 * them by id as its blows go and land.
 */
public final class HammerSounds {
	public static final SoundEvent WIELD = sound("hammer_wield");
	public static final SoundEvent IMPACT = sound("hammer_impact");

	private HammerSounds() {
	}

	/** Loads the class, registering the sounds. */
	public static void register() {
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
