package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * What a ship's engine sounds like (tools/gen_ship_sounds.py): the works ticking over, the engine pushing, the boost's roar
 * over it, and the boost lighting. The first three are loops the client plays from every ship under way ({@code ShipEngine}).
 */
public final class ShipSounds {
	public static final SoundEvent HUM = register("ship.hum"), BURN = register("ship.burn"), ROAR = register("ship.roar"), LIGHT = register("ship.light");
	/** The jump winding up (a loop, its pitch climbing), the leap, and a raider snare taking hold. */
	public static final SoundEvent CHARGE = register("ship.charge"), LEAP = register("ship.leap"), SNARE = register("ship.snare");

	private ShipSounds() {
	}

	private static SoundEvent register(String name) {
		Identifier id = JaymosPowers.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** Loads the class while the registries are open. */
	static void init() {
	}
}
