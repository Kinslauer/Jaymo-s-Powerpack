package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The snow's sounds (Hoarfrost by Pocky, MIT; its CC0 Freesound recordings, credited in {@code ports/hoarfrost/PORT.md}):
 * the beds of wind and hush the client plays by grade ({@code SnowSoundsClient}), and footsteps on snow that crunch in soft
 * snow and squeak on packed snow and in deep cold ({@link #step}, from {@code SnowStepMixin}).
 */
public final class SnowSounds {
	/** Below this biome temperature (bitter cold) every step on snow squeaks. */
	static final float SQUEAK_COLD = -0.3F;
	/** A step's volume and the spread of its pitch. */
	static final float STEP_VOLUME = 0.22F, STEP_PITCH = 0.12F;

	public static Holder<SoundEvent> BREEZE, WIND, STORM, HOWL, GUST, STEP_POWDER, STEP_PACKED;

	private SnowSounds() {
	}

	private static Holder<SoundEvent> sound(String name) {
		return Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, JaymosKingdoms.id(name), SoundEvent.createVariableRangeEvent(JaymosKingdoms.id(name)));
	}

	static void register() {
		BREEZE = sound("snow.breeze");
		WIND = sound("snow.wind");
		STORM = sound("snow.storm");
		HOWL = sound("snow.howl");
		GUST = sound("snow.gust");
		STEP_POWDER = sound("snow.step.powder");
		STEP_PACKED = sound("snow.step.packed");
	}

	/** A player's step on {@code state}: true if it was snow and our crunch played instead of the game's. */
	public static boolean step(Entity e, BlockPos pos, BlockState state) {
		if (!(e instanceof Player) || STEP_POWDER == null || e.isSilent()) {
			return false;
		}
		boolean soft = state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW);
		boolean packed = state.is(Blocks.SNOW_BLOCK);
		if (!soft && !packed) {
			return false;
		}
		if (soft && e.level().getBiome(pos).value().getBaseTemperature() < SQUEAK_COLD) {
			packed = true;
		}
		float pitch = 1.0F + (e.getRandom().nextFloat() - 0.5F) * 2.0F * STEP_PITCH;
		e.playSound((packed ? STEP_PACKED : STEP_POWDER).value(), STEP_VOLUME, pitch);
		return true;
	}
}
