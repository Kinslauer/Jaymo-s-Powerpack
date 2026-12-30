package com.jaymoskingdoms;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;

/** An operator's {@code /skywatch}, for testing what those who watch the sky do ({@link SkyWatchers}): {@code letter <which>} ({@link SkyLetters}), {@code caller} ({@link HermitCaller}). */
final class SkyWatchCommand {
	private SkyWatchCommand() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("skywatch")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(SkyLetters.command())
			.then(HermitCaller.command())));
	}
}
