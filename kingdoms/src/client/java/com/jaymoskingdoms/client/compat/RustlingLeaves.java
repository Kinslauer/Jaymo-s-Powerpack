package com.jaymoskingdoms.client.compat;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.sailing.Winds;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Rustling Leaves (by Pocky; MIT, shipped unchanged, build.gradle) simulates falling leaves, piles and raking on each
 * client. On its own it blows them with a wind of its own and times leaf fall by Serene Seasons, which we don't ship. This
 * hooks it to ours ({@code RustlingLeavesMixin}), read and called by reflection, so the mod isn't needed to build or run:
 * <ul>
 * <li>Wind: the leaves blow the way our wind does (the one that fills sails and drifts smoke, {@link Winds} /
 * {@link Storms#clientWindAngle}), as hard as it blows here, in the overworld. Its own gusts, squalls and whirlwinds stay.
 * Its "follow world wind" setting still switches this off.</li>
 * <li>Seasons: Jaymo's Kitchen's year runs leaf fall (an autumn thing: the trees shed from early autumn, most in mid and
 * late autumn, the last brown leaves in early winter), cherry blossom in spring, and how long litter lies. Only in lands
 * with seasons (temperate ones, as Kitchen's crops and tints go); elsewhere leaves fall at the set rate all year.</li>
 * </ul>
 */
public final class RustlingLeaves {
	public static final String MOD_ID = "rustling_leaves";
	/** Blocks a tick of its wind for each unit of our wind's strength (a breeze 0.3, a gale about 1.1). */
	static final float SPEED_PER_STRENGTH = 0.1F;
	/** Its year has 12 sub-seasons from early spring, as Kitchen's has 12 parts of 7 days. */
	static final int SUB_SEASONS = 12;
	static final int DAYS_PER_PART = 7;
	static final long DAY_TICKS = 24000L;

	private static boolean looked, broken;
	private static Class<?> windSource;
	private static Object windNone;
	private static Object settings;
	private static Field seasonsOn;
	private static MethodHandle apply;

	private RustlingLeaves() {
	}

	/** Finds its classes once; false when it isn't installed or isn't what this expects. */
	private static boolean ready() {
		if (looked) {
			return !broken;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			broken = true;
			return false;
		}
		try {
			windSource = Class.forName("com.pockyl.rustling_leaves.sim.WindSource");
			windNone = windSource.getField("NONE").get(null);
			Class<?> leafSettings = Class.forName("com.pockyl.rustling_leaves.sim.LeafSettings");
			Field field = Class.forName("com.pockyl.rustling_leaves.client.LeafManager").getDeclaredField("SETTINGS");
			field.setAccessible(true);
			settings = field.get(null);
			seasonsOn = leafSettings.getField("seasons");
			apply = MethodHandles.publicLookup().findStatic(Class.forName("com.pockyl.rustling_leaves.sim.SeasonCurve"), "apply",
				MethodType.methodType(void.class, leafSettings, float.class, int.class));
			JaymosKingdoms.LOGGER.info("Rustling Leaves blows with our wind and falls by Kitchen's seasons");
			return true;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			broken = true;
			JaymosKingdoms.LOGGER.warn("Rustling Leaves is installed, but its wind and seasons could not be found; it keeps its own", e);
			return false;
		}
	}

	/**
	 * Its wind source as it chose it (another mod's world wind, or none), wrapped so our wind comes first. Returned as is
	 * when the player turned "follow world wind" off (it gives none then) or when its classes aren't as expected.
	 */
	public static Object wind(Object theirs) {
		if (!ready() || theirs == windNone) {
			return theirs;
		}
		try {
			MethodHandle read = MethodHandles.publicLookup().findVirtual(windSource, "read", MethodType.methodType(boolean.class, float[].class));
			return Proxy.newProxyInstance(windSource.getClassLoader(), new Class<?>[] {windSource}, (proxy, method, args) -> {
				if ("read".equals(method.getName()) && args != null && args.length == 1 && args[0] instanceof float[] out) {
					return ours(out) || theirs != null && (boolean) read.invoke(theirs, out);
				}
				return switch (method.getName()) {
					case "hashCode" -> System.identityHashCode(proxy);
					case "equals" -> proxy == args[0];
					case "toString" -> "Jaymo's Kingdoms wind";
					default -> null;
				};
			});
		} catch (ReflectiveOperationException | RuntimeException e) {
			broken = true;
			JaymosKingdoms.LOGGER.warn("Couldn't hand our wind to Rustling Leaves", e);
			return theirs;
		}
	}

	/** Our wind at the camera, as its wind source writes it: heading (x, z) it blows towards, then blocks a tick. */
	private static boolean ours(float[] out) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || level.dimension() != Level.OVERWORLD) {
			return false;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		float strength = Winds.clientStrength(level, eye.x, eye.z);
		if (!Float.isFinite(strength) || !Float.isFinite(Storms.clientWindAngle)) {
			return false;
		}
		out[0] = Mth.cos(Storms.clientWindAngle);
		out[1] = Mth.sin(Storms.clientWindAngle);
		out[2] = strength * SPEED_PER_STRENGTH;
		return true;
	}

	/**
	 * Right after it set its season (none, without Serene Seasons): Kitchen's season at the camera instead, where the land
	 * has seasons. Left alone where it has none, or when the player turned seasons off in its settings.
	 */
	public static void season(Vec3 camera) {
		if (!ready()) {
			return;
		}
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || level.dimension() != Level.OVERWORLD) {
			return;
		}
		try {
			if (!seasonsOn.getBoolean(settings)) {
				return;
			}
			BlockPos at = BlockPos.containing(camera);
			int day = KitchenCompat.dayOfYear(level);
			if (day < 0 || !KitchenCompat.temperate(level.getBiome(at).value().getBaseTemperature())) {
				return;
			}
			float position = (day + (float) Math.floorMod(level.getOverworldClockTime(), DAY_TICKS) / DAY_TICKS) / DAYS_PER_PART;
			apply.invoke(settings, Math.min(position, SUB_SEASONS - 1.0E-3F), (int) (DAYS_PER_PART * DAY_TICKS));
		} catch (Throwable e) {
			broken = true;
			JaymosKingdoms.LOGGER.warn("Setting Rustling Leaves' season failed; its leaves fall all year from now on", e);
		}
	}
}
