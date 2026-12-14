package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** Bosses of Mass Destruction's sounds (LGPL-3.0, miyo6032), each {@code jaymoskingdoms:bomd.<its name>}. */
public final class BomdSounds {
	public static SoundEvent COMET_SHOOT;
	public static SoundEvent COMET_PREPARE;
	public static SoundEvent MISSILE_SHOOT;
	public static SoundEvent MISSILE_PREPARE;
	public static SoundEvent TELEPORT_PREPARE;
	public static SoundEvent MINION_RUNE;
	public static SoundEvent MINION_SUMMON;
	public static SoundEvent RAGE_PREPARE;
	public static SoundEvent OBSIDILITH_BURST;
	public static SoundEvent WAVE_INDICATOR;
	public static SoundEvent SPIKE_INDICATOR;
	public static SoundEvent SPIKE;
	public static SoundEvent OBSIDILITH_PREPARE_ATTACK;
	public static SoundEvent ENERGY_SHIELD;
	public static SoundEvent GAUNTLET_IDLE;
	public static SoundEvent GAUNTLET_HURT;
	public static SoundEvent GAUNTLET_CAST;
	public static SoundEvent GAUNTLET_SPIN_PUNCH;
	public static SoundEvent GAUNTLET_LASER_CHARGE;
	public static SoundEvent GAUNTLET_DEATH;
	public static SoundEvent GAUNTLET_CLINK;
	public static SoundEvent LICH_DEATH;
	public static SoundEvent LICH_HURT;
	public static SoundEvent LICH_TELEPORT;
	public static SoundEvent BLUE_FIREBALL_LAND;
	public static SoundEvent OBSIDILITH_TELEPORT;
	public static SoundEvent OBSIDILITH_DEATH;
	public static SoundEvent OBSIDILITH_HURT;
	public static SoundEvent OBSIDILITH_WAVE;
	public static SoundEvent SOUL_STAR;
	public static SoundEvent VOID_BLOSSOM_SPIKE;
	public static SoundEvent SPORE_IMPACT;
	public static SoundEvent PETAL_BLADE;
	public static SoundEvent VOID_BLOSSOM_BURROW;
	public static SoundEvent SPORE_PREPARE;
	public static SoundEvent SPIKE_WAVE_INDICATOR;
	public static SoundEvent SPORE_BALL_LAND;
	public static SoundEvent VOID_SPIKE_INDICATOR;
	public static SoundEvent VOID_BLOSSOM_HURT;
	public static SoundEvent VOID_BLOSSOM_FALL;
	public static SoundEvent CHARGED_ENDER_PEARL;
	public static SoundEvent BRIMSTONE;

	private BomdSounds() {
	}

	static void register() {
		COMET_SHOOT = sound("comet_shoot");
		COMET_PREPARE = sound("comet_prepare");
		MISSILE_SHOOT = sound("missile_shoot");
		MISSILE_PREPARE = sound("missile_prepare");
		TELEPORT_PREPARE = sound("teleport_prepare");
		MINION_RUNE = sound("minion_rune");
		MINION_SUMMON = sound("minion_summon");
		RAGE_PREPARE = sound("rage_prepare");
		OBSIDILITH_BURST = sound("obsidilith_burst");
		WAVE_INDICATOR = sound("wave_indicator");
		SPIKE_INDICATOR = sound("spike_indicator");
		SPIKE = sound("spike");
		OBSIDILITH_PREPARE_ATTACK = sound("obsidilith_prepare_attack");
		ENERGY_SHIELD = sound("energy_shield");
		GAUNTLET_IDLE = sound("gauntlet_idle");
		GAUNTLET_HURT = sound("gauntlet_hurt");
		GAUNTLET_CAST = sound("gauntlet_cast");
		GAUNTLET_SPIN_PUNCH = sound("gauntlet_spin_punch");
		GAUNTLET_LASER_CHARGE = sound("gauntlet_laser_charge");
		GAUNTLET_DEATH = sound("gauntlet_death");
		GAUNTLET_CLINK = sound("gauntlet_clink");
		LICH_DEATH = sound("lich_death");
		LICH_HURT = sound("lich_hurt");
		LICH_TELEPORT = sound("lich_teleport");
		BLUE_FIREBALL_LAND = sound("blue_fireball_land");
		OBSIDILITH_TELEPORT = sound("obsidilith_teleport");
		OBSIDILITH_DEATH = sound("obsidilith_death");
		OBSIDILITH_HURT = sound("obsidilith_hurt");
		OBSIDILITH_WAVE = sound("obsidilith_wave");
		SOUL_STAR = sound("soul_star");
		VOID_BLOSSOM_SPIKE = sound("void_blossom_spike");
		SPORE_IMPACT = sound("spore_impact");
		PETAL_BLADE = sound("petal_blade");
		VOID_BLOSSOM_BURROW = sound("void_blossom_burrow");
		SPORE_PREPARE = sound("spore_prepare");
		SPIKE_WAVE_INDICATOR = sound("spike_wave_indicator");
		SPORE_BALL_LAND = sound("spore_ball_land");
		VOID_SPIKE_INDICATOR = sound("void_spike_indicator");
		VOID_BLOSSOM_HURT = sound("void_blossom_hurt");
		VOID_BLOSSOM_FALL = sound("void_blossom_fall");
		CHARGED_ENDER_PEARL = sound("charged_ender_pearl");
		BRIMSTONE = sound("brimstone");
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("bomd." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
