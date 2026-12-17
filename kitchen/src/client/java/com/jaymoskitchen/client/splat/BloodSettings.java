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
 * ({@code ViewToggles.gore}) and streamer safe turn it off too.
 *
 * <p>How much blood (0 to 200%, 0 is off) and how opaque its stains are (30 to 100%), Andy's sliders: {@code /kitchenblood
 * amount|opacity}, kept in the same file. With Jaymo's Powers its own blood settings give all of these instead
 * ({@link StainApi#settings}), and its blood is drawn here.
 */
public final class BloodSettings {
	/** All of it, the lighter version, or none. */
	public enum Level {
		NORMAL, LOW, OFF
	}

	private static final String FILE = "jaymoskitchen-blood.txt", KEY = "blood", AMOUNT = "amount", OPACITY = "opacity";
	/** The sliders' ends (percent). */
	public static final int AMOUNT_MOST = 200, OPACITY_LEAST = 30, OPACITY_MOST = 100;
	private static Level level = Level.NORMAL;
	private static int amount = 100, opacity = 100;
	/** Powers' settings, once it has given them: its amount and opacity (percent) and whether its blood is off. */
	private static boolean fromPowers, powersOff;
	private static int powersAmount = 100, powersOpacity = 100;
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
		if (fromPowers) {
			return !powersOff && powersAmount > 0;
		}
		return Splatter.ON && level() != Level.OFF && !StreamerSafe.on() && amount > 0;
	}

	/** How much blood, as a share (0 to 2). */
	public static float amount() {
		load();
		return (fromPowers ? powersAmount : amount) / 100.0F;
	}

	/** How opaque stains are drawn, as a share (0.3 to 1). */
	public static float opacity() {
		load();
		return (fromPowers ? powersOpacity : opacity) / 100.0F;
	}

	public static int amountPercent() {
		load();
		return amount;
	}

	public static int opacityPercent() {
		load();
		return opacity;
	}

	public static void setAmount(int percent) {
		load();
		amount = Math.clamp(percent, 0, AMOUNT_MOST);
		save();
	}

	public static void setOpacity(int percent) {
		load();
		opacity = Math.clamp(percent, OPACITY_LEAST, OPACITY_MOST);
		save();
	}

	/** Powers' blood settings, which stand in for these while it's there. */
	static void fromPowers(int amountPercent, int opacityPercent, boolean off) {
		fromPowers = true;
		powersAmount = Math.clamp(amountPercent, 0, AMOUNT_MOST);
		powersOpacity = Math.clamp(opacityPercent, OPACITY_LEAST, OPACITY_MOST);
		powersOff = off;
	}

	/** Whether Powers gives these. */
	static boolean powers() {
		return fromPowers;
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
					} else if (kv.length == 2 && (kv[0].trim().equals(AMOUNT) || kv[0].trim().equals(OPACITY))) {
						try {
							int value = Integer.parseInt(kv[1].trim());
							if (kv[0].trim().equals(AMOUNT)) {
								amount = Math.clamp(value, 0, AMOUNT_MOST);
							} else {
								opacity = Math.clamp(value, OPACITY_LEAST, OPACITY_MOST);
							}
						} catch (NumberFormatException e) {
							// (left as it was)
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
			Files.write(file(), List.of(KEY + "=" + level.name().toLowerCase(Locale.ROOT), AMOUNT + "=" + amount, OPACITY + "=" + opacity));
		} catch (IOException e) {
			JaymosKitchen.LOGGER.warn("Couldn't save the blood setting", e);
		}
	}
}
