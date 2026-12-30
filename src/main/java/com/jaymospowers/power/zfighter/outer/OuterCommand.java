package com.jaymospowers.power.zfighter.outer;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** For trying the {@link OuterWorld}s out (operators): {@code /uncharted go <world>}, {@code weather <spell>}, {@code find}. */
final class OuterCommand {
	private OuterCommand() {
	}

	static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(Commands.literal("uncharted")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("go").then(Commands.argument("world", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(OuterWorld.values()).map(world -> world.key), b))
				.executes(c -> go(c.getSource(), StringArgumentType.getString(c, "world")))))
			.then(Commands.literal("weather").then(Commands.argument("spell", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(OuterWeather.Spell.values()).map(OuterWeather.Spell::key), b))
				.executes(c -> weather(c.getSource(), StringArgumentType.getString(c, "spell")))))
			.then(Commands.literal("find").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				for (OuterWorld world : OuterWorld.values()) {
					Outer.find(player, world);
				}
				return 1;
			}))));
	}

	private static int go(CommandSourceStack source, String key) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel level = Outer.level(source.getServer());
		for (OuterWorld world : OuterWorld.values()) {
			if (level != null && world.key.equals(key)) {
				BlockPos at = world.landing(level.getSeed(), world.middle(), 0);
				player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
				return 1;
			}
		}
		source.sendFailure(Component.literal("No such world: " + key));
		return 0;
	}

	private static int weather(CommandSourceStack source, String key) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		OuterWorld world = OuterWorld.of(player);
		for (OuterWeather.Spell spell : OuterWeather.Spell.values()) {
			if (world != null && spell.key().equals(key)) {
				OuterWeather.call((ServerLevel) player.level(), world, spell);
				return 1;
			}
		}
		source.sendFailure(Component.literal(world == null ? "Only on an uncharted world" : "No such weather: " + key));
		return 0;
	}
}
