package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Winds;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick (Immersive Aircraft, 2026-12-23): its aircraft feel our wind, the layered wind the hot air balloon, the
 * balloon ships and the sails already feel ({@link Winds}), "so everything in the sky drifts the same way". Its own wind
 * was a wobble of its own weather; now, in the air (never landed or afloat, {@code mixin/aircraft/AircraftWindMixin}):
 * <ul>
 * <li>the wobble grows and falls with our wind's strength at the place (gusts, rain, storms and squalls included)
 * instead of its weather ({@link #turbulence});</li>
 * <li>the craft is pushed along the wind of its height ({@link Winds#aloft}), as hard as the wind blows, by as much as
 * its own wind stat lets it (a light gyrodyne or airship drifts as a balloon does, a warship hardly; its gyroscope
 * upgrades steady it) ({@link #push}).</li>
 * </ul>
 * Worked out on whichever side flies it (the pilot's client, or the server), from the wind both sides share.
 */
public final class AircraftWinds {
	/** How hard the wind pushes for each unit of its wind stat: a craft with the airship's 0.05 drifts like a balloon ship ({@code Ship.LAYER_PUSH}). */
	static final double PUSH = 0.24;

	private static @Nullable MethodHandle properties, statGet, upgrade;
	private static @Nullable Object windStat;
	/** Its settings (one object for the game's life) and their calm-weather wobble. */
	private static @Nullable Object config;
	private static java.lang.reflect.@Nullable Field clearWeather;
	private static boolean looked;

	private AircraftWinds() {
	}

	private static void look() {
		looked = true;
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> vehicle = Class.forName("immersive_aircraft.entity.InventoryVehicleEntity");
			Class<?> props = Class.forName("immersive_aircraft.entity.misc.VehicleProperties");
			Class<?> stat = Class.forName("immersive_aircraft.item.upgrade.VehicleStat");
			properties = lookup.findVirtual(vehicle, "getProperties", MethodType.methodType(props));
			statGet = lookup.findVirtual(props, "get", MethodType.methodType(float.class, stat));
			windStat = stat.getField("WIND").get(null);
			Class<?> settings = Class.forName(AircraftCompat.CONFIG);
			config = settings.getMethod("getInstance").invoke(null);
			clearWeather = settings.getField("windClearWeather");
		} catch (ReflectiveOperationException | LinkageError e) {
			properties = null;
			JaymosKingdoms.LOGGER.warn("Immersive Aircraft's wind stat couldn't be read: {}", e.toString());
		}
	}

	/** Its wind stat (how much the wind moves it, upgrades counted), or 0 if it couldn't be read. */
	static float sensitivity(Entity aircraft) {
		if (!looked) {
			look();
		}
		if (properties == null || statGet == null) {
			return 0.0F;
		}
		try {
			return (float) statGet.invoke(properties.invoke(aircraft), windStat);
		} catch (Throwable e) {
			properties = null;
			return 0.0F;
		}
	}

	/** How hard our wind blows at it (about 0.45 to 1.5), as this side knows the wind. */
	static float strength(Entity aircraft) {
		Level level = aircraft.level();
		return level.isClientSide() ? Winds.clientStrength(level, aircraft.getX(), aircraft.getZ()) : Winds.strength(level, aircraft.getX(), aircraft.getZ());
	}

	/** Its wobble: its stat, times its calm-weather wobble and its speed (its own terms), times our wind's strength. */
	public static float turbulence(Entity aircraft) {
		float sense = sensitivity(aircraft), clear = 1.0F;
		if (clearWeather != null && config != null) {
			try {
				clear = clearWeather.getFloat(config);
			} catch (IllegalAccessException e) {
				clearWeather = null;
			}
		}
		return sense * (clear + (float) aircraft.getDeltaMovement().length()) * strength(aircraft);
	}

	/** This tick's push along the wind of its height (blocks a tick). */
	public static Vec3 push(Entity aircraft) {
		float sense = sensitivity(aircraft);
		if (sense <= 0.0F) {
			return Vec3.ZERO;
		}
		Vec3 way = Winds.aloft(aircraft.level(), aircraft.getX(), aircraft.getY(), aircraft.getZ());
		return way.scale(PUSH * sense * strength(aircraft));
	}
}
