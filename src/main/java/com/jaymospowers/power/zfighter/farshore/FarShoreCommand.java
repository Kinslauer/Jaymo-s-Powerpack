package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farwatch.ShoreWatch;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** An operator's {@code /farshore}: go and look at it, come back, or shut and open the way. */
final class FarShoreCommand {
	private FarShoreCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("farshore")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("go").executes(c -> go(c.getSource())))
			.then(Commands.literal("tear").executes(c -> tear(c.getSource())))
			.then(Commands.literal("close").executes(c -> {
				FarShore.closes(c.getSource().getServer());
				c.getSource().sendSuccess(() -> Component.literal("The tear closes in " + FarShore.daysLeft(c.getSource().getServer()) + " days."), true);
				return 1;
			}))
			.then(Commands.literal("shut").executes(c -> {
				FarShore.set(c.getSource().getServer(), false);
				c.getSource().sendSuccess(() -> Component.literal("The tear is shut."), true);
				return 1;
			}))
			.then(Commands.literal("open").executes(c -> {
				FarShore.set(c.getSource().getServer(), true);
				c.getSource().sendSuccess(() -> Component.literal("The tear is open, and stays open."), true);
				return 1;
			})));
	}

	/** Onto the deck of the Farwatch's post out there. */
	private static int go(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel space = source.getServer().getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null || !FarShore.open()) {
			source.sendFailure(Component.literal(space == null ? "There's no deep space in this world." : "The tear is shut. /farshore open first."));
			return 0;
		}
		Vec3 at = ShoreWatch.stand(space);
		player.stopRiding();
		player.teleportTo(space, at.x, at.y, at.z, Set.of(), -90.0F, 0.0F, true);
		return 1;
	}

	/** Out in front of our end of the tear. */
	private static int tear(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel space = source.getServer().getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			source.sendFailure(Component.literal("There's no deep space in this world."));
			return 0;
		}
		player.stopRiding();
		Vec3 at = FarShore.NEAR.add(-FarShore.TEAR * 5.0, 0.0, 0.0);
		player.teleportTo(space, at.x, at.y, at.z, Set.of(), -90.0F, 0.0F, true);
		return 1;
	}
}
