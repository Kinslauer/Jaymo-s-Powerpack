package com.jaymoskingdoms.reaped;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * The reaped's own voices: their idle, hurt and death sounds for the pillager, vindicator and evoker. Andy's Immersive
 * Pillagers pick (2026-12-24, "Give the Reaper's host his looks and voices"): the recordings are Conczin's undead
 * illagers' from Immersive Pillagers (GPL-3.0, with his permission; sounds/reaped/), played as he plays them.
 */
public final class ReapedVoices {
	public static final SoundEvent PILLAGER_AMBIENT = sound("entity.reaped_pillager.ambient");
	public static final SoundEvent PILLAGER_HURT = sound("entity.reaped_pillager.hurt");
	public static final SoundEvent PILLAGER_DEATH = sound("entity.reaped_pillager.death");
	public static final SoundEvent VINDICATOR_AMBIENT = sound("entity.reaped_vindicator.ambient");
	public static final SoundEvent VINDICATOR_HURT = sound("entity.reaped_vindicator.hurt");
	public static final SoundEvent VINDICATOR_DEATH = sound("entity.reaped_vindicator.death");
	public static final SoundEvent EVOKER_AMBIENT = sound("entity.reaped_evoker.ambient");
	public static final SoundEvent EVOKER_HURT = sound("entity.reaped_evoker.hurt");
	public static final SoundEvent EVOKER_DEATH = sound("entity.reaped_evoker.death");

	private ReapedVoices() {
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Loads the class, and so registers the sounds. */
	static void register() {
		JaymosKingdoms.LOGGER.debug("reaped voices: {}", PILLAGER_AMBIENT.location());
	}
}
