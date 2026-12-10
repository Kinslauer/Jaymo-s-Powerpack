package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.mojang.brigadier.Command;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;

/**
 * The dark UI switch (Andy, 2026-12-10: "our UI is a bit bright, maybe add an alternate mode colored more like this, and the
 * contrast of the text is more apparent too"). {@code /uilook dark} puts the vanilla look's screens in charcoal: ours
 * ({@link UiStyle#NIGHT}, and Kingdoms' and Kitchen's copies of it), the other mods' panels and vanilla's containers
 * ({@link com.jaymospowers.client.packlook.DarkPanels}), the talk windows and the ] wheel, with white words. {@code /uilook
 * light} goes back to vanilla's light grey, which new players start on. A button in the pause menu's top left corner, where
 * the Nanites button was, does the same (Andy's pick); it shows on the vanilla look only, as the Reason look is dark already.
 *
 * <p>The pick is kept per player in {@link #FILE}, and every screen style reads it once at start, as {@link TextureLook}
 * does for our screens, so a switch shows the next time the game starts.
 */
public final class UiLook {
	static final String FILE = "jaymospowers-dark-ui";

	private UiLook() {
	}

	public static void init() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommands.literal("uilook")
				.executes(c -> report(c.getSource()))
				.then(ClientCommands.literal("dark").executes(c -> pick(c.getSource(), true)))
				.then(ClientCommands.literal("light").executes(c -> pick(c.getSource(), false)))));
		// the pause menu's corner button
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof PauseScreen && TextureLook.vanilla() && !Screens.getWidgets(screen).isEmpty()) {
				Button button = Button.builder(label(), b -> {
						set(!dark());
						b.setMessage(label());
					})
					.bounds(6, 6, 98, 20)
					.tooltip(Tooltip.create(Component.translatable("screen.jaymospowers.ui_look.button.tip")))
					.build();
				Screens.getWidgets(screen).add(button);
			}
		});
	}

	/** True while the dark UI is picked (it shows from the next start, and on the vanilla look). */
	public static boolean dark() {
		return Files.exists(marker());
	}

	private static Path marker() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	/** The button's words: which UI is picked, and "(restart)" while that isn't the one the game started with. */
	private static Component label() {
		boolean dark = dark();
		Component pick = Component.translatable(dark ? "screen.jaymospowers.ui_look.button.dark" : "screen.jaymospowers.ui_look.button.light");
		return dark == UiStyle.NIGHT ? pick : Component.translatable("screen.jaymospowers.ui_look.button.restart", pick);
	}

	/** Picks the dark UI or the light grey, from the next start (the pause menu button, /uilook, the Settings page). */
	public static void set(boolean dark) {
		try {
			if (dark) {
				Files.writeString(marker(), "The dark UI is picked (/uilook dark): the vanilla look's screens are drawn in charcoal from the next start. "
					+ "/uilook light, or deleting this file, goes back to the light grey.\n");
			} else {
				Files.deleteIfExists(marker());
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't change {}", marker(), e);
		}
	}

	private static int report(FabricClientCommandSource source) {
		source.sendFeedback(Component.translatable(dark() ? "message.jaymospowers.ui_look.is_dark" : "message.jaymospowers.ui_look.is_light"));
		return Command.SINGLE_SUCCESS;
	}

	private static int pick(FabricClientCommandSource source, boolean dark) {
		set(dark);
		source.sendFeedback(Component.translatable(dark ? "message.jaymospowers.ui_look.dark" : "message.jaymospowers.ui_look.light"));
		if (dark && !TextureLook.vanilla()) {
			source.sendFeedback(Component.translatable("message.jaymospowers.ui_look.on_reason"));
		}
		return Command.SINGLE_SUCCESS;
	}
}
