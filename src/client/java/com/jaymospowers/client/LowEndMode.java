package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.brigadier.Command;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceType;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.56) Low-end mode, the pack's answer to Luxium (a 1.20.1-only shader replacement that can't run beside Iris):
 * shaders off and vanilla's Fast graphics preset (render distance 8, simulation 6, fast clouds, fewer particles, no
 * entity shadows or smooth lighting). Complementary's own settings are never touched (its licence counts that as
 * changing it), only whether Iris draws a shader pack at all.
 *
 * <p>Once per install, when the game has started and the graphics card is known, a weak PC gets it switched on: an
 * integrated, software or virtual graphics card, too little memory given to Java, or too few cores. The first world
 * joined after that says so in chat. {@code /lowend on|off} switches it any time; off puts back the graphics preset,
 * render and simulation distance and shaders as they were before it went on (a Custom preset comes back as Fancy, since
 * the preset alone can't say what was customised).
 *
 * <p>While it's on, Distant Horizons draws and generates no far terrain ({@link DistantHorizons}): its API overrides
 * aren't saved to its config, so they're set again each launch and on joining a world, and cleared when low-end mode
 * goes off.
 */
public final class LowEndMode {
	/** Java given less than this much memory (MB) counts as a weak PC. */
	static final long MIN_MEMORY_MB = 3500;
	/** This many cores or fewer counts as a weak PC. */
	static final int MIN_CORES = 2;

	/**
	 * AMD's built-in Radeons, which the game's own guess (it knows Intel's) calls OTHER under OpenGL: "AMD Radeon(TM)
	 * Graphics", "Radeon Vega 8 Graphics", "Radeon 780M", and the Steam Deck's "AMD Custom GPU 0932 (radeonsi, vangogh, ...)"
	 * (0405 on the first Deck; Mesa names its chip vangogh).
	 */
	static final Pattern AMD_BUILT_IN = Pattern.compile(
		"radeon(\\(tm\\))? (vega \\d+ )?graphics|radeon \\d{3}m\\b|amd custom gpu \\d{4}|\\bvangogh\\b");

	private static final String FILE = "jaymospowers-low-end.properties";
	/** Bump to check every install again (for a new rule in a later pack version). */
	private static final String CHECKED = "checked-v2";
	/**
	 * (v2, the Steam Deck rule) Checks before this one. An install one of them already found weak isn't switched on
	 * again: it had its turn, and if low-end mode is off there now, its player chose that with /lowend off.
	 */
	private static final String[] EARLIER_CHECKS = {"checked-v1"};
	/** Set once Cutout Leaves has been switched back on for this install ({@link #leavesOnce}). */
	private static final String LEAVES_CHECKED = "leaves-v1";

	private static boolean on;
	/** Why it switched itself on this launch, said once in chat on joining a world. */
	private static @Nullable String announce;

	private LowEndMode() {
	}

	/** True while low-end mode is on, for our own effects that want to do less. */
	public static boolean on() {
		return on;
	}

	public static void init() {
		LookSwitch.init();
		ClientLifecycleEvents.CLIENT_STARTED.register(LowEndMode::checkOnce);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			client.execute(() -> DistantHorizons.setRendering(!on));
			String why = announce;
			if (why != null) {
				announce = null;
				client.execute(() -> {
					if (client.player != null) {
						client.player.sendSystemMessage(Component.translatable("message.jaymospowers.low_end.auto", why));
					}
				});
			}
		});
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("lowend")
				.executes(c -> report(c.getSource()))
				.then(ClientCommands.literal("on").executes(c -> toggle(c.getSource(), true)))
				.then(ClientCommands.literal("off").executes(c -> toggle(c.getSource(), false)))));
	}

	private static int report(FabricClientCommandSource source) {
		source.sendFeedback(Component.translatable(on ? "message.jaymospowers.low_end.is_on" : "message.jaymospowers.low_end.is_off"));
		return Command.SINGLE_SUCCESS;
	}

	private static int toggle(FabricClientCommandSource source, boolean wanted) {
		set(source.getClient(), wanted);
		return Command.SINGLE_SUCCESS;
	}

	/** Switches low-end mode on or off, as {@code /lowend} does (the Settings page's switch). */
	public static void set(Minecraft client, boolean wanted) {
		client.execute(() -> LookSwitch.runWhenIdle(client, () -> {
			if (wanted != on) {
				Properties state = load();
				if (wanted) {
					switchOn(client, state, true);
				} else {
					switchOff(client, state, true);
				}
				save(state);
			} else {
				LookSwitch.begin(client);
			}
		}));
	}

	/** True when this install has never launched with the pack: no low-end file yet ({@link NewPlayerDefaults}). */
	static boolean newInstall() {
		return !Files.exists(path());
	}

	/** Switches low-end mode on for a new install ({@link NewPlayerDefaults}); /lowend off puts its starting settings back. */
	static void switchOnForNewPlayer(Minecraft client) {
		Properties state = load();
		if (!Boolean.parseBoolean(state.getProperty("on", "false"))) {
			switchOn(client, state, false);
			save(state);
		}
	}

	private static void checkOnce(Minecraft client) {
		Properties state = load();
		on = Boolean.parseBoolean(state.getProperty("on", "false"));
		DistantHorizons.setRendering(!on);
		leavesOnce(client, state);
		if (state.containsKey(CHECKED)) {
			return;
		}
		for (String earlier : EARLIER_CHECKS) {
			String found = state.getProperty(earlier);
			if (found != null && !found.equals("fine")) {
				state.setProperty(CHECKED, found);
				save(state);
				return;
			}
		}
		String why = weakness();
		state.setProperty(CHECKED, why == null ? "fine" : why);
		if (why != null && !on) {
			switchOn(client, state, false);
			announce = why;
			JaymosPowers.LOGGER.info("Low-end mode switched on: {}", why);
		}
		save(state);
	}

	/**
	 * Once per install, Cutout Leaves goes back on where the Fast preset (or low-end mode) had turned it off, so leaves
	 * aren't drawn solid (FastLeavesMixin keeps it on from now on). A Fast preset is applied again, which now includes
	 * it and changes nothing else; a Custom one only gets the leaves switched on. Turning it off later is the player's choice.
	 */
	private static void leavesOnce(Minecraft client, Properties state) {
		if (state.containsKey(LEAVES_CHECKED)) {
			return;
		}
		Options options = client.options;
		if (!options.cutoutLeaves().get()) {
			if (options.graphicsPreset().get() == GraphicsPreset.FAST) {
				options.applyGraphicsPreset(GraphicsPreset.FAST);
			} else {
				options.cutoutLeaves().set(true);
			}
			options.save();
		}
		state.setProperty(LEAVES_CHECKED, "true");
		save(state);
	}

	/** What makes this PC weak, or null if nothing does. */
	private static @Nullable String weakness() {
		try {
			DeviceInfo device = RenderSystem.getDevice().getDeviceInfo();
			DeviceType type = device.type();
			if (type == DeviceType.INTEGRATED || type == DeviceType.CPU || type == DeviceType.VIRTUAL
				|| (type == DeviceType.OTHER && AMD_BUILT_IN.matcher(device.name().toLowerCase(Locale.ROOT)).find())) {
				return "built-in graphics (" + device.name() + ")";
			}
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the graphics card", e);
		}
		long memory = Runtime.getRuntime().maxMemory() / (1024 * 1024);
		if (memory < MIN_MEMORY_MB) {
			return memory + " MB of memory for the game";
		}
		int cores = Runtime.getRuntime().availableProcessors();
		if (cores <= MIN_CORES) {
			return cores + " processor cores";
		}
		return null;
	}

	private static void switchOn(Minecraft client, Properties state, boolean interactive) {
		Options options = client.options;
		int oldMipmaps = options.mipmapLevels().get();
		int oldAnisotropy = options.maxAnisotropyBit().get();
		TextureFilteringMethod oldFiltering = options.textureFiltering().get();
		state.setProperty("before.preset", options.graphicsPreset().get().getSerializedName());
		state.setProperty("before.renderDistance", String.valueOf(options.renderDistance().get()));
		state.setProperty("before.simulationDistance", String.valueOf(options.simulationDistance().get()));
		Boolean shaders = Iris.shadersOn();
		if (shaders != null) {
			state.setProperty("before.shaders", String.valueOf(shaders));
		}
		// setting the preset applies it (Options.applyGraphicsPreset)
		options.graphicsPreset().set(GraphicsPreset.FAST);
		options.save();
		state.setProperty("on", "true");
		on = true;
		finishSwitch(client, oldMipmaps, oldAnisotropy, oldFiltering, interactive, () -> {
			Iris.setShaders(false);
			DistantHorizons.setRendering(false);
			if (client.level != null) {
				client.levelExtractor.allChanged();
			}
		});
	}

	private static void switchOff(Minecraft client, Properties state, boolean interactive) {
		Options options = client.options;
		int oldMipmaps = options.mipmapLevels().get();
		int oldAnisotropy = options.maxAnisotropyBit().get();
		TextureFilteringMethod oldFiltering = options.textureFiltering().get();
		GraphicsPreset preset = GraphicsPreset.FANCY;
		for (GraphicsPreset each : GraphicsPreset.values()) {
			if (each != GraphicsPreset.CUSTOM && each.getSerializedName().equals(state.getProperty("before.preset"))) {
				preset = each;
			}
		}
		options.graphicsPreset().set(preset);
		options.renderDistance().set(number(state, "before.renderDistance", options.renderDistance().get()));
		options.simulationDistance().set(number(state, "before.simulationDistance", options.simulationDistance().get()));
		options.save();
		boolean restoreShaders = Boolean.parseBoolean(state.getProperty("before.shaders", "false"));
		state.setProperty("on", "false");
		on = false;
		finishSwitch(client, oldMipmaps, oldAnisotropy, oldFiltering, interactive, () -> {
			if (restoreShaders) {
				Iris.setShaders(true);
			}
			DistantHorizons.setRendering(true);
			if (client.level != null) {
				client.levelExtractor.allChanged();
			}
		});
	}

	/**
	 * When applying a graphics preset changes mipmap levels, anisotropy or texture filtering, rebuilds the texture
	 * atlas (as VideoSettingsScreen does) before toggling Iris shaders so chunk meshes and GPU samplers stay in sync.
	 */
	private static void finishSwitch(Minecraft client, int oldMipmaps, int oldAnisotropy, TextureFilteringMethod oldFiltering,
			boolean interactive, Runnable applyRenderers) {
		Options options = client.options;
		boolean texturesChanged = options.mipmapLevels().get() != oldMipmaps
			|| options.maxAnisotropyBit().get() != oldAnisotropy
			|| options.textureFiltering().get() != oldFiltering;
		if (texturesChanged) {
			client.updateMaxMipLevel(options.mipmapLevels().get());
			if (interactive) {
				LookSwitch.reload(client, applyRenderers);
			} else {
				client.delayTextureReload();
				applyRenderers.run();
			}
		} else {
			if (interactive) {
				LookSwitch.begin(client);
			}
			applyRenderers.run();
		}
	}

	private static int number(Properties state, String key, int fallback) {
		try {
			return Integer.parseInt(state.getProperty(key, ""));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static Properties load() {
		Properties state = new Properties();
		if (Files.exists(path())) {
			try (InputStream in = Files.newInputStream(path())) {
				state.load(in);
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't read {}", path(), e);
			}
		}
		return state;
	}

	private static void save(Properties state) {
		try (OutputStream out = Files.newOutputStream(path())) {
			state.store(out, "Jaymo's Powers low-end mode (/lowend on|off). checked-v1 says what the first launch found.");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't write {}", path(), e);
		}
	}

	/** Iris's public API (net.irisshaders.iris.api.v0), looked up by name so the game runs without Iris. */
	private static final class Iris {
		private static final String API = "net.irisshaders.iris.api.v0.IrisApi";
		private static final String CONFIG = "net.irisshaders.iris.api.v0.IrisApiConfig";

		private static @Nullable Object config() {
			if (!FabricLoader.getInstance().isModLoaded("iris")) {
				return null;
			}
			try {
				Class<?> api = Class.forName(API);
				return api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't reach Iris", e);
				return null;
			}
		}

		static @Nullable Boolean shadersOn() {
			Object config = config();
			try {
				return config == null ? null : (Boolean) Class.forName(CONFIG).getMethod("areShadersEnabled").invoke(config);
			} catch (ReflectiveOperationException e) {
				JaymosPowers.LOGGER.warn("Couldn't ask Iris about shaders", e);
				return null;
			}
		}

		static void setShaders(boolean enabled) {
			Object config = config();
			try {
				if (config != null) {
					Class.forName(CONFIG).getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, enabled);
				}
			} catch (ReflectiveOperationException e) {
				JaymosPowers.LOGGER.warn("Couldn't switch Iris shaders {}", enabled ? "on" : "off", e);
			}
		}
	}

	/**
	 * Distant Horizons' public API (com.seibel.distanthorizons.api), looked up by name so the game runs without it.
	 * Off sets API overrides on its rendering and distant generation switches (not saved to config/DistantHorizons.toml);
	 * on clears them, so the player's own settings in its menu count again. Does nothing before DH has set up its API.
	 */
	private static final class DistantHorizons {
		private static final String DELAYED = "com.seibel.distanthorizons.api.DhApi$Delayed";
		private static final String VALUE = "com.seibel.distanthorizons.api.interfaces.config.IDhApiConfigValue";

		static void setRendering(boolean enabled) {
			if (!FabricLoader.getInstance().isModLoaded("distanthorizons")) {
				return;
			}
			try {
				Object configs = Class.forName(DELAYED).getField("configs").get(null);
				if (configs == null) {
					return;
				}
				Class<?> configClass = Class.forName("com.seibel.distanthorizons.api.interfaces.config.IDhApiConfig");
				Class<?> graphicsClass = Class.forName("com.seibel.distanthorizons.api.interfaces.config.client.IDhApiGraphicsConfig");
				Class<?> generationClass = Class.forName("com.seibel.distanthorizons.api.interfaces.config.both.IDhApiWorldGenerationConfig");
				Object graphics = configClass.getMethod("graphics").invoke(configs);
				Object generation = configClass.getMethod("worldGenerator").invoke(configs);
				Class<?> valueClass = Class.forName(VALUE);
				for (Object value : new Object[] {graphicsClass.getMethod("renderingEnabled").invoke(graphics),
					generationClass.getMethod("enableDistantWorldGeneration").invoke(generation)}) {
					if (enabled) {
						valueClass.getMethod("clearValue").invoke(value);
					} else {
						valueClass.getMethod("setValue", Object.class).invoke(value, Boolean.FALSE);
					}
				}
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.warn("Couldn't switch Distant Horizons {}", enabled ? "on" : "off", e);
			}
		}
	}
}
