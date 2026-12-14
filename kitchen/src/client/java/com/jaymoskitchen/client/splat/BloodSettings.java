package com.jaymoskitchen.client.splat;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.blood.Splatter;
import com.jaymoskitchen.client.corpse.StreamerSafe;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;

/**
 * How much of Kitchen's landing blood this player sees ({@code /kitchenblood normal|low|off}, kept in
 * {@code config/jaymoskitchen-blood.txt}): all of it, a lighter version (fewer drops and stains, drawn less far), or none.
 * The lighter version also comes on by itself with a shader pack in use or Fast graphics. The Kitchen's gore switch
 * ({@code ViewToggles.gore}) and streamer safe turn it off too, and with Jaymo's Powers it never runs (Powers' blood does).
 */
public final class BloodSettings {
	/** All of it, the lighter version, or none. */
	public enum Level {
		NORMAL, LOW, OFF
	}

	private static final String FILE = "jaymoskitchen-blood.txt", KEY = "blood";
	private static Level level = Level.NORMAL;
	private static boolean loaded;
	/** Whether a shader pack was in use when last asked, and when that was (game ticks counted here). */
	private static boolean shaders;
	private static int askedShaders = -1000;
	private static int ticks;

	private BloodSettings() {
	}

	public static Level level() {
		load();
		return level;
	}

	public static void set(Level to) {
		load();
		level = to;
		save();
	}

	/** Whether any of it runs. */
	public static boolean on() {
		return Splatter.ON && level() != Level.OFF && !StreamerSafe.on();
	}

	/** Whether the lighter version runs: picked, or a shader pack, or Fast graphics. */
	public static boolean reduced() {
		if (level() == Level.LOW) {
			return true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.options.graphicsPreset().get() == GraphicsPreset.FAST) {
			return true;
		}
		if (ticks - askedShaders >= 100) {
			askedShaders = ticks;
			shaders = shadersInUse();
		}
		return shaders;
	}

	/** Counts client ticks (for asking about shaders now and then, not every frame). */
	static void tick() {
		ticks++;
	}

	/** Iris's {@code IrisApi.getInstance().isShaderPackInUse()}, by name so the game runs without Iris. */
	private static boolean shadersInUse() {
		if (!FabricLoader.getInstance().isModLoaded("iris")) {
			return false;
		}
		try {
			Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			Object instance = api.getMethod("getInstance").invoke(null);
			return (Boolean) api.getMethod("isShaderPackInUse").invoke(instance);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			return false;
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		try {
			Path file = file();
			if (Files.exists(file)) {
				for (String line : Files.readAllLines(file)) {
					String[] kv = line.trim().split("=", 2);
					if (kv.length == 2 && kv[0].trim().equals(KEY)) {
						try {
							level = Level.valueOf(kv[1].trim().toUpperCase(Locale.ROOT));
						} catch (IllegalArgumentException e) {
							level = Level.NORMAL;
						}
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			JaymosKitchen.LOGGER.warn("Couldn't read the blood setting; it stays at normal", e);
		}
	}

	private static void save() {
		try {
			Files.write(file(), List.of(KEY + "=" + level.name().toLowerCase(Locale.ROOT)));
		} catch (IOException e) {
			JaymosKitchen.LOGGER.warn("Couldn't save the blood setting", e);
		}
	}
}
