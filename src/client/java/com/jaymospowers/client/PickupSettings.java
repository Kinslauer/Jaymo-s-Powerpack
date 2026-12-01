package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.PickupChoice;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Whether right-clicking an item on the ground picks it up (Interactic Renewed), for this player only: a button in
 * Controls ({@code PickupControlsMixin}, shown only when Interactic is installed). Off, the click goes on to what's
 * behind the item or in hand, and items are picked up by walking over them, which the server is told
 * ({@link PickupChoice}) on joining and on every change. Interactic's own pickup key works either way. Its
 * own option isn't used for this: read at start-up, it also decides whether the server answers that key. Saved in
 * {@code config/jaymospowers-pickup.properties}.
 */
public final class PickupSettings {
	private static final String FILE = "jaymospowers-pickup.properties", KEY_RIGHT_CLICK = "right_click";
	private static boolean rightClick = true;
	private static boolean loaded;

	private PickupSettings() {
	}

	static void init() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> send());
	}

	/** Tells the server, if we're on one that has the mod. */
	private static void send() {
		if (Minecraft.getInstance().getConnection() != null && ClientPlayNetworking.canSend(PickupChoice.SetWalkOver.TYPE)) {
			ClientPlayNetworking.send(new PickupChoice.SetWalkOver(!rightClick()));
		}
	}

	/** Whether Interactic is installed, so there's something to switch off. */
	public static boolean available() {
		return FabricLoader.getInstance().isModLoaded("interactic");
	}

	/** Whether right-clicking picks items up. */
	public static boolean rightClick() {
		if (!loaded) {
			loaded = true;
			load();
		}
		return rightClick;
	}

	public static void setRightClick(boolean on) {
		loaded = true;
		rightClick = on;
		Properties props = new Properties();
		props.setProperty(KEY_RIGHT_CLICK, Boolean.toString(on));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: whether right-clicking picks items up off the ground (true/false)");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the pickup setting", e);
		}
		send();
	}

	private static void load() {
		if (!Files.isRegularFile(file())) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(file())) {
			props.load(in);
			rightClick = Boolean.parseBoolean(props.getProperty(KEY_RIGHT_CLICK, "true").trim());
		} catch (IOException | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the pickup setting; right-click pickup stays on", e);
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}
