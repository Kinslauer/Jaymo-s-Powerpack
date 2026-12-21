package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * Short retro cues made with jsfxr (Unlicense, so they ship with no credit), picked by Andy on 2026-12-21 from a pick page
 * of three candidates per spot. Events are {@code jaymospowers:retro.<name>}, files under {@code sounds/retro/}; the
 * candidates, their jsfxr settings and the script that made them are kept outside the repo with the pick page.
 * New menus take {@link #WHEEL_TICK_RIG} for their tick (Andy: "B only for rig and future menus").
 */
public final class RetroSounds {
	/** A wheel's highlight moving: the action, stance and scouter wheels, the nanite power wheel and the space pod's map. */
	public static final SoundEvent WHEEL_TICK = register("wheel_tick");
	/** The same for the Rig's menus, and for menus made from now on. */
	public static final SoundEvent WHEEL_TICK_RIG = register("wheel_tick_rig");
	/** Snapping or stepping the lock-on to a target. */
	public static final SoundEvent LOCK_ON = register("lock_on");
	/** The Rig's HUD locking on to a target, or marking one for a volley. */
	public static final SoundEvent LOCK_ON_RIG = register("lock_on_rig");
	/** The orb hunt's radar ping. */
	public static final SoundEvent RADAR_PING = register("radar_ping");
	/** The beam clash timing grade (played higher for perfect, lower for good and miss). */
	public static final SoundEvent BEAM_CLASH = register("beam_clash");
	/** A hit streak reaching ready or double. */
	public static final SoundEvent STREAK_READY = register("streak_ready");
	/** A swing learnt by watching or practice. */
	public static final SoundEvent MOVE_LEARNT = register("move_learnt");
	/** The future sentry drone locking on before it fires. */
	public static final SoundEvent SENTRY_LOCK = register("sentry_lock");
	/** A Xenoform power blocked by a jammer (two candidates layered, Andy's note). */
	public static final SoundEvent XENO_JAM = register("xeno_jam");
	/** The Within string editor: a click that adds, moves or changes a move. */
	public static final SoundEvent EDITOR_PLACE = register("editor_place");
	/** Arriving in the Within, layered over the amethyst ring (Andy's note). */
	public static final SoundEvent WITHIN_ARRIVE = register("within_arrive");

	private RetroSounds() {
	}

	public static void init() {
		// the fields above register themselves when this class loads
	}

	private static SoundEvent register(String name) {
		Identifier id = JaymosPowers.id("retro." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
