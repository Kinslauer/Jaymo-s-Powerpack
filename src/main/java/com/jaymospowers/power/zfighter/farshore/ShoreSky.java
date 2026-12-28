package com.jaymospowers.power.zfighter.farshore;

import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;

/**
 * The light and the stars over the Far Shore's worlds, as whoever is looking stands ({@link ShoreWorld#light}): it never changes with
 * the hour, only, on Halfday, with how far you've walked toward the noon side or the night side. Only what's seen; nothing is told to the server.
 */
public final class ShoreSky {
	/** (Client) How far east whoever is looking stands. */
	private static volatile double eye;

	private ShoreSky() {
	}

	/** (Client) They stand at {@code x}. */
	public static void at(double x) {
		eye = x;
	}

	/** (From the environment's own layers, for every level as it's made.) */
	public static void addLayers(EnvironmentAttributeSystem.Builder builder, Level level) {
		ShoreWorld world = level.isClientSide() ? ShoreWorld.of(level) : null;
		if (world == null) {
			return;
		}
		builder.addTimeBasedLayer(EnvironmentAttributes.SKY_LIGHT_FACTOR, (light, tick) -> world.light(eye));
		builder.addTimeBasedLayer(EnvironmentAttributes.STAR_BRIGHTNESS, (stars, tick) -> stars(world));
	}

	private static float stars(ShoreWorld world) {
		return switch (world) {
			case HALFDAY -> (float) Math.clamp(1.0 - ShoreWorld.day(eye) * 2.2, 0.0, 1.0);
			case TWAIN -> 0.25F;
			default -> 0.0F;
		};
	}
}
