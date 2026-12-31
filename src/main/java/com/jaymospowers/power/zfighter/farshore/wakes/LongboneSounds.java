package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** What Longbone sounds like: recordings from The End Update by Vis, with their permission ({@code licenses/end-update/PERMISSION.md}). */
public final class LongboneSounds {
	/** It breathes; it stirs, looking; and the lids come up. */
	public static final SoundEvent BREATH = register("breath"), LOOK = register("look"), WAKE = register("wake");
	/** Everything giving at once: a knock in the bone, and what follows it up out of the ground. */
	public static final SoundEvent CLICK = register("click"), THUMP = register("thump"), RUBBLE = register("rubble");
	/** Out on the hide: the wind over it, and the ribs taking its weight. */
	public static final SoundEvent WIND = register("wind"), CREAK = register("creak");
	/** Its hand: shutting, opening, and one finger of it coming down on something. */
	public static final SoundEvent CLOSE = register("close"), OPEN = register("open"), FLICK = register("flick");

	private LongboneSounds() {
	}

	static void init() {
		// (the fields register themselves as this class loads)
	}

	private static SoundEvent register(String name) {
		Identifier id = JaymosPowers.id("longbone." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}
