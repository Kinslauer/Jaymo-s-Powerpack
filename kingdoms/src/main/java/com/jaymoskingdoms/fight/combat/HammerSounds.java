package com.jaymoskingdoms.fight.combat;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Spirit of Fight's hammer sounds (SolarMoon, GPL-3.0, {@code licenses/spirit-of-fight}; Andy's pick b3, 2026-12-18: their
 * sounds come into Kingdoms): the heavy swing and the heavy impact, and the axe's sharp swing and cut. Jaymo's Powers'
 * hammer and axe sets (combat.HammerSet) play them by id as their blows go and land.
 */
public final class HammerSounds {
	public static final SoundEvent WIELD = sound("hammer_wield");
	public static final SoundEvent IMPACT = sound("hammer_impact");
	/** The axe set's: the sharp swing and the cut landing. */
	public static final SoundEvent AXE_WIELD = sound("axe_wield");
	public static final SoundEvent AXE_IMPACT = sound("axe_impact");
	/** (m5) The near miss: a blow slipped at the last instant (Powers' NearMiss, Agility 20 and up). */
	public static final SoundEvent PERFECT_DODGE = sound("perfect_dodge");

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
