package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import com.mojang.brigadier.Command;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * The HUD style switch (Andy's UI overhaul picks, 2026-12-30: "people can still choose whether to keep the hud and indicators
 * in vanilla style or ours"). {@code /hudlook ours} draws every HUD piece of the three mods in the kit (warm plates, a bronze
 * line, six colours), {@code /hudlook vanilla} in the game's own tooltip box and text colours, and {@code /hudlook auto}
 * follows the texture look again (vanilla on the vanilla look, ours on the Reason look), which is where everyone starts.
 * The Settings page has the same three.
 *
 * <p>The pick is kept in {@link #FILE}; {@link HudStyle} (and Kingdoms' and Kitchen's copies) read it once at start, so a
 * switch shows the next time the game starts, as the screens' look does.
 */
public final class HudLook {
	static final String FILE = "jaymospowers-hud-look";
	/** The picks, in the Settings page's order. */
	public static final int AUTO = 0, OURS = 1, VANILLA = 2;

	private HudLook() {
	}

	public static void init() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("hudlook")
				.executes(c -> report(c.getSource()))
				.then(ClientCommands.literal("auto").executes(c -> pick(c.getSource(), AUTO)))
				.then(ClientCommands.literal("ours").executes(c -> pick(c.getSource(), OURS)))
				.then(ClientCommands.literal("vanilla").executes(c -> pick(c.getSource(), VANILLA)))));
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	/** What's picked: {@link #AUTO}, {@link #OURS} or {@link #VANILLA} (it shows from the next start). */
	public static int picked() {
		try {
			if (Files.exists(file())) {
				String said = Files.readString(file()).trim();
				if (said.startsWith("vanilla")) {
					return VANILLA;
				}
				if (said.startsWith("ours")) {
					return OURS;
				}
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't read {}", file(), e);
		}
		return AUTO;
	}

	/** Picks a HUD style from the next start (/hudlook, the Settings page). */
	public static void set(int pick) {
		try {
			if (pick == AUTO) {
				Files.deleteIfExists(file());
			} else {
				Files.writeString(file(), (pick == VANILLA ? "vanilla" : "ours")
					+ "\nThe HUD style (/hudlook): \"ours\" or \"vanilla\" on the first line. Deleting this file (/hudlook auto) follows the texture look.\n");
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't change {}", file(), e);
		}
	}

	private static String name(int pick) {
		return pick == VANILLA ? "vanilla" : pick == OURS ? "ours" : "auto";
	}

	private static int report(FabricClientCommandSource source) {
		source.sendFeedback(Component.translatable("message.jaymospowers.hud_look.is",
			Component.translatable("setting.jaymospowers.hud_look." + name(picked())),
			Component.translatable("setting.jaymospowers.hud_look." + (HudStyle.VANILLA ? "vanilla" : "ours"))));
		return Command.SINGLE_SUCCESS;
	}

	private static int pick(FabricClientCommandSource source, int pick) {
		set(pick);
		source.sendFeedback(Component.translatable("message.jaymospowers.hud_look.picked",
			Component.translatable("setting.jaymospowers.hud_look." + name(pick))));
		return Command.SINGLE_SUCCESS;
	}
}
