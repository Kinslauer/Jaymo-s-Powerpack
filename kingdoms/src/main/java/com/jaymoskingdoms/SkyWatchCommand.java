package com.jaymoskingdoms;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import com.jaymoskingdoms.astronomy.FallPages;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** An operator's {@code /skywatch}, for testing what those who watch the sky do ({@link SkyWatchers}): {@code letter <which>} ({@link SkyLetters}), {@code caller} ({@link HermitCaller}), {@code look} (a page in
 * your journal for everything that's falling, as if you'd watched it through a telescope: {@link FallPages}), {@code gunner} ({@link HermitGunner}), {@code patrol}
 * ({@link PatrolLetters}), {@code believed} ({@link SkyBelief}), {@code told} (as if you'd told a hermit who was on all of them). */
final class SkyWatchCommand {
	private SkyWatchCommand() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("skywatch")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(SkyLetters.command())
			.then(HermitCaller.command())
			.then(HermitGunner.command())
			.then(PatrolLetters.command())
			.then(SkyBelief.command())
			.then(Commands.literal("told").executes(c -> {
				c.getSource().getPlayerOrException().setAttached(SkyLetters.TOLD, (1 << SkyLetters.KINDS) - 1);
				return 1;
			}))
			.then(Commands.literal("look").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				int written = 0;
				for (SkyWord.Fall fall : SkyWord.falls(c.getSource().getServer())) {
					written += FallPages.watched(player, fall.target(), fall.kind()) ? 1 : 0;
				}
				int pages = written;
				c.getSource().sendSuccess(() -> Component.translatable("commands.jaymoskingdoms.skywatch.look", pages), false);
				return pages;
			}))));
	}
}
