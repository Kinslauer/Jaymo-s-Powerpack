package com.jaymoskingdoms;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import org.jspecify.annotations.Nullable;

/**
 * What a camp's people sound, by whose camp it is: the alarm ({@link CampAlarm}), a camp-mate's answer to it, and the call of a
 * band on the march as it first comes into sight ({@link WarDrums}). Andy, 2026-12-23: "all the encampment blares should be
 * layered and longer, the orcs the longest, playing the drums as they crest the hill". The sounds are our own
 * ({@code tools/gen_camp_alarm_sounds.py}), and their lengths here (ticks) are the script's.
 */
enum CampCalls {
	GOBLIN("goblin", 160, 70, 80, 96.0),
	BARBARIAN("barbarian", 220, 100, 120, 96.0),
	ORC("orc", 300, 140, 180, 144.0);

	/** How long each lasts (ticks). */
	final int alarmTicks, answerTicks, crestTicks;
	/** How far its alarm, answers and marching call carry (blocks). */
	final double reach;
	final Identifier alarmId;
	final Holder<SoundEvent> alarm, answer, crest;

	CampCalls(String name, int alarmTicks, int answerTicks, int crestTicks, double reach) {
		this.alarmTicks = alarmTicks;
		this.answerTicks = answerTicks;
		this.crestTicks = crestTicks;
		this.reach = reach;
		this.alarmId = JaymosKingdoms.id("camp_alarm." + name);
		this.alarm = sound(this.alarmId);
		// (sounds of their own, so cutting the alarm short leaves them playing)
		this.answer = sound(JaymosKingdoms.id("camp_alarm." + name + "_answer"));
		this.crest = sound(JaymosKingdoms.id("camp_alarm." + name + "_crest"));
	}

	private static Holder<SoundEvent> sound(Identifier id) {
		return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Loads the class, and so registers the sounds. */
	static void register() {
		JaymosKingdoms.LOGGER.debug("camp calls: {}", values().length);
	}

	/** The volume that carries {@link #reach} blocks (16 blocks a unit). */
	float volume() {
		return (float)(this.reach / 16.0);
	}

	/** The calls of a camp of {@code kind} ({@link Camps#kind}), or null if its people have none (illagers, pirates). */
	static @Nullable CampCalls of(String kind) {
		return OrcCamps.KIND.equals(kind) ? ORC : GoblinVillages.KIND.equals(kind) ? GOBLIN : Camps.BARBARIAN.equals(kind) ? BARBARIAN : null;
	}
}
