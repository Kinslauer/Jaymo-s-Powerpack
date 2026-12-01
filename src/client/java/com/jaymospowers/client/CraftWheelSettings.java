package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Beezz Craft's crafting wheel (MIT, shipped unchanged; reached by reflection only), for players who'd rather not use JEI
 * or the crafting book: a button in Controls ({@code CraftWheelControlsMixin}) that is Beezz's own on/off switch. Off until
 * a player turns it on: a game with no {@code config/beezzcraft.json} yet starts with one that says so, written before
 * Beezz reads it.
 */
public final class CraftWheelSettings implements PreLaunchEntrypoint {
	private static boolean looked;
	private static Method get, save, changed;
	private static Field enabled;

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("beezzcraft") || loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path config = loader.getConfigDir().resolve("beezzcraft.json");
		if (Files.exists(config)) {
			return;
		}
		try {
			Files.createDirectories(config.getParent());
			Files.writeString(config, "{\n  \"enabled\": false\n}\n");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't write {}; the crafting wheel starts on", config, e);
		}
	}

	/** Whether the wheel is installed and its switch was found. */
	public static boolean available() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("beezzcraft")) {
				try {
					Class<?> config = Class.forName("land.beezz.craft.Config");
					Method getter = config.getDeclaredMethod("get");
					save = config.getDeclaredMethod("save");
					enabled = config.getDeclaredField("enabled");
					changed = Class.forName("land.beezz.craft.BeezzCraft").getMethod("onConfigChanged");
					getter.setAccessible(true);
					save.setAccessible(true);
					enabled.setAccessible(true);
					get = getter;
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosPowers.LOGGER.warn("Beezz Craft's switch wasn't found: the crafting wheel has no button", e);
				}
			}
		}
		return get != null;
	}

	public static boolean on() {
		try {
			return available() && enabled.getBoolean(get.invoke(null));
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	public static void set(boolean on) {
		if (!available()) {
			return;
		}
		try {
			Object config = get.invoke(null);
			enabled.setBoolean(config, on);
			save.invoke(config);
			changed.invoke(null);
		} catch (ReflectiveOperationException e) {
			JaymosPowers.LOGGER.warn("Couldn't switch the crafting wheel", e);
		}
	}
}
