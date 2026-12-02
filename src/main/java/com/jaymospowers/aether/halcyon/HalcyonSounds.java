package com.jaymospowers.aether.halcyon;

import com.jaymospowers.JaymosPowers;
import net.minecraft.sounds.SoundEvent;

/** Halcyon's and Malgrin's sounds: Duskreach's own, carried over with credit (sounds/halcyon/, sounds.json halcyon.*). */
public final class HalcyonSounds {
	public static final SoundEvent WHALE_SONG = sound("halcyon.song"), WHALE_GROAN = sound("halcyon.groan"), WHALE_WHOOSH = sound("halcyon.whoosh"),
		WHALE_FREED = sound("halcyon.freed"), BELL = sound("halcyon.bell"),
		MALGRIN_VOICE = sound("halcyon.malgrin.voice"), MALGRIN_LAUGH = sound("halcyon.malgrin.laugh"), MALGRIN_HURT = sound("halcyon.malgrin.hurt"),
		MALGRIN_EYE_POP = sound("halcyon.malgrin.eye_pop"), MALGRIN_ROAR = sound("halcyon.malgrin.roar"), MALGRIN_DEATH = sound("halcyon.malgrin.death"),
		MALGRIN_CHARGE = sound("halcyon.malgrin.charge"), MALGRIN_SLAM = sound("halcyon.malgrin.slam"), MALGRIN_CLANG = sound("halcyon.malgrin.clang"),
		GLOAMLING_AMBIENT = sound("halcyon.gloamling.ambient"), GLOAMLING_HURT = sound("halcyon.gloamling.hurt"), GLOAMLING_DEATH = sound("halcyon.gloamling.death"),
		SHARD = sound("halcyon.shard"), REVEAL = sound("halcyon.reveal"), VICTORY = sound("halcyon.victory"), FIGHT_MUSIC = sound("halcyon.music.fight");

	private HalcyonSounds() {
	}

	private static SoundEvent sound(String name) {
		return SoundEvent.createVariableRangeEvent(JaymosPowers.id(name));
	}
}
