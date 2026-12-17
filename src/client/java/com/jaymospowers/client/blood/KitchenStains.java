package com.jaymospowers.client.blood;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Powers' blood painted into Jaymo's Kitchen's block-pixel stains (Andy's pick, 2026-12-17, after the "minecraft but
 * it's BLOODY" video: "the spray, water coloring, and ground decals look great"). Our pools, wall and ceiling marks,
 * prints and lasting stains keep all they decide (where they lie, how they grow, trails mobs follow, surfaces, rain,
 * burning, wiping, blood magic), but are no longer drawn as round sprites: they paint Kitchen's stains, which lie in the
 * blocks' own pixels. Our drops fly as Kitchen's streaks, and blood in water clouds and reddens it Kitchen's way.
 *
 * <p>Kitchen's {@code client.splat.StainApi}, found by name (Powers builds against an older Kitchen); without it (an
 * old Kitchen) {@link #on} is false and our sprites draw as before.
 */
public final class KitchenStains {
	private static final String API = "com.jaymoskitchen.client.splat.StainApi";
	private static MethodHandle claim, on, settings, pool, print, wall, ceiling, splat, jet, erode, fade, near, cloud, streak;
	private static boolean ready;
	private static int sentAmount = -1, sentOpacity = -1;
	private static boolean sentOff;

	private KitchenStains() {
	}

	static void init() {
		try {
			Class<?> api = Class.forName(API);
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			claim = lookup.findStatic(api, "claim", MethodType.methodType(void.class));
			on = lookup.findStatic(api, "on", MethodType.methodType(boolean.class));
			settings = lookup.findStatic(api, "settings", MethodType.methodType(void.class, int.class, int.class, boolean.class));
			pool = lookup.findStatic(api, "pool", MethodType.methodType(void.class, ClientLevel.class, double.class, double.class, double.class,
				int.class, float.class, float.class, float.class, float.class, boolean.class));
			print = lookup.findStatic(api, "print", MethodType.methodType(void.class, ClientLevel.class, double.class, double.class, double.class,
				float.class, int.class, float.class, float.class));
			wall = lookup.findStatic(api, "wall", MethodType.methodType(void.class, ClientLevel.class, Direction.class, Vec3.class, int.class,
				float.class, int.class));
			ceiling = lookup.findStatic(api, "ceiling", MethodType.methodType(void.class, ClientLevel.class, Vec3.class, int.class, float.class));
			splat = lookup.findStatic(api, "splat", MethodType.methodType(void.class, ClientLevel.class, BlockHitResult.class, Vec3.class, int.class,
				float.class));
			jet = lookup.findStatic(api, "jet", MethodType.methodType(void.class, ClientLevel.class, BlockHitResult.class, Vec3.class, int.class,
				float.class));
			erode = lookup.findStatic(api, "erode", MethodType.methodType(void.class, ClientLevel.class, double.class, double.class, double.class,
				float.class, float.class));
			fade = lookup.findStatic(api, "fade", MethodType.methodType(void.class, ClientLevel.class, double.class, double.class, double.class,
				double.class, int.class));
			near = lookup.findStatic(api, "near", MethodType.methodType(boolean.class, ClientLevel.class, double.class, double.class, double.class,
				double.class));
			cloud = lookup.findStatic(api, "cloud", MethodType.methodType(void.class, ClientLevel.class, double.class, double.class, double.class,
				int.class, float.class));
			streak = lookup.findStatic(api, "streak", MethodType.methodType(void.class, double.class, double.class, double.class, double.class,
				double.class, double.class, int.class, float.class));
			claim.invoke();
			ready = true;
			push();
			ClientTickEvents.END_CLIENT_TICK.register(client -> push());
		} catch (Throwable e) {
			// an older Kitchen with no pixel stains: our own sprites draw
			ready = false;
		}
	}

	/** Our blood settings, given to Kitchen whenever they change. */
	private static void push() {
		int amount = BloodSettings.percent(), opacity = BloodSettings.opacity();
		boolean off = BloodSettings.off();
		if (amount == sentAmount && opacity == sentOpacity && off == sentOff) {
			return;
		}
		sentAmount = amount;
		sentOpacity = opacity;
		sentOff = off;
		try {
			settings.invoke(amount, opacity, off);
		} catch (Throwable e) {
			ready = false;
		}
	}

	/** Whether our blood is painted into Kitchen's stains now (else our sprites draw). */
	public static boolean on() {
		if (!ready) {
			return false;
		}
		try {
			return (boolean) on.invoke();
		} catch (Throwable e) {
			ready = false;
			return false;
		}
	}

	/** Whether Kitchen's stains are there at all (on or off by the settings). */
	public static boolean present() {
		return ready;
	}

	static void pool(ClientLevel level, double x, double y, double z, int color, float radius, float stretchX, float stretchZ, float thick, boolean glow) {
		call(pool, level, x, y, z, color, radius, stretchX, stretchZ, thick, glow);
	}

	static void print(ClientLevel level, double x, double y, double z, float yaw, int color, float strength, float size) {
		call(print, level, x, y, z, yaw, color, strength, size);
	}

	static void wall(ClientLevel level, Direction face, Vec3 at, int color, float size, int run) {
		call(wall, level, face, at, color, size, run);
	}

	static void ceiling(ClientLevel level, Vec3 at, int color, float size) {
		call(ceiling, level, at, color, size);
	}

	static void splat(ClientLevel level, BlockHitResult hit, Vec3 velocity, int color, float size) {
		call(splat, level, hit, velocity, color, size);
	}

	static void jet(ClientLevel level, BlockHitResult hit, Vec3 velocity, int color, float size) {
		call(jet, level, hit, velocity, color, size);
	}

	static void erode(ClientLevel level, double x, double y, double z, float reach, float keep) {
		call(erode, level, x, y, z, reach, keep);
	}

	static void fade(ClientLevel level, double x, double y, double z, double range, int ticks) {
		call(fade, level, x, y, z, range, ticks);
	}

	static boolean near(ClientLevel level, Vec3 at, double range) {
		if (!ready) {
			return false;
		}
		try {
			return (boolean) near.invoke(level, at.x, at.y, at.z, range);
		} catch (Throwable e) {
			ready = false;
			return false;
		}
	}

	static void cloud(ClientLevel level, double x, double y, double z, int color, float amount) {
		call(cloud, level, x, y, z, color, amount);
	}

	static void streak(double x, double y, double z, double vx, double vy, double vz, int color, float size) {
		if (!ready) {
			return;
		}
		try {
			// (every drop, every frame: called exactly, no boxing)
			streak.invokeExact(x, y, z, vx, vy, vz, color, size);
		} catch (Throwable e) {
			ready = false;
		}
	}

	private static void call(MethodHandle handle, Object... args) {
		if (!ready) {
			return;
		}
		try {
			handle.invokeWithArguments(args);
		} catch (Throwable e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Kitchen's blood stains failed; drawing our own from here", e);
			ready = false;
		}
	}
}
