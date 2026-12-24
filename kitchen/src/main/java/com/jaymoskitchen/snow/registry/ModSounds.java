package com.jaymoskitchen.snow.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import com.jaymoskitchen.snow.Snow;

public final class ModSounds {
    public static final SoundEvent SNOW_CRUNCH = ModSounds.register("snow_crunch");
    public static final SoundEvent SNOW_CRUNCH_LOUD = ModSounds.register("snow_crunch_loud");

    private static SoundEvent register(String name) {
        Identifier id = Snow.id(name);
        return (SoundEvent)Registry.register((Registry)BuiltInRegistries.SOUND_EVENT, (Identifier)id, SoundEvent.createVariableRangeEvent((Identifier)id));
    }

    private ModSounds() {
    }

    public static void init() {
    }
}

