package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.power.zfighter.SpaceFlight;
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
import net.minecraft.world.phys.Vec3;

/** For trying the {@link OuterWorld}s out (operators): {@code /uncharted go <world>}, {@code weather <spell>}, {@code ship <ship>}, {@code trouble <what>}, {@code beast <kind>}, {@code mind}, {@code find}. */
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
			.then(Commands.literal("ship").then(Commands.argument("ship", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(OuterShips.ALL.stream().map(OuterShips.Ship::key), b))
				.executes(c -> ship(c.getSource(), StringArgumentType.getString(c, "ship")))))
			.then(Commands.literal("trouble").then(Commands.argument("what", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(OuterTrouble.What.values()).map(OuterTrouble.What::key), b))
				.executes(c -> trouble(c.getSource(), StringArgumentType.getString(c, "what")))))
			.then(Commands.literal("beast").then(Commands.argument("kind", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(OuterBeast.Kind.values()).map(kind -> kind.key), b))
				.executes(c -> beast(c.getSource(), StringArgumentType.getString(c, "kind")))))
			.then(Commands.literal("raiders").executes(c -> com.jaymospowers.power.zfighter.pod.SpaceSolo.raidersNow(c.getSource().getPlayerOrException(), 2) ? 1 : 0))
			.then(Commands.literal("mind").executes(c -> OuterMinds.comes(c.getSource().getPlayerOrException()) == null ? 0 : 1))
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
				BlockPos at = Outer.down(level, world, 0);
				player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
				return 1;
			}
		}
		source.sendFailure(Component.literal("No such world: " + key));
		return 0;
	}

	/** Beside one of the traders' ships, out in deep space (or where it will come out of its leap). */
	private static int ship(CommandSourceStack source, String key) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel space = source.getServer().getLevel(SpaceFlight.DEEP_SPACE);
		for (OuterShips.Ship ship : OuterShips.ALL) {
			if (space != null && ship.key().equals(key)) {
				Vec3 at = OuterCrews.where(space, ship).at().add(0.0, 6.0, 40.0);
				player.teleportTo(space, at.x, at.y, at.z, java.util.Set.of(), 180.0F, 10.0F, true);
				return 1;
			}
		}
		source.sendFailure(Component.literal("No such ship: " + key));
		return 0;
	}

	/** Some trouble, a little way off whoever's out in deep space. */
	private static int trouble(CommandSourceStack source, String key) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		for (OuterTrouble.What what : OuterTrouble.What.values()) {
			if (what.key().equals(key) && player.level().dimension() == SpaceFlight.DEEP_SPACE) {
				OuterTrouble one = OuterTroubles.make(player.level(), player.position(), what, player.level().getGameTime());
				source.sendSuccess(() -> one == null ? Component.literal("No room for it here") : one.title().copy().append(" " + (int) one.at().distanceTo(player.position())), false);
				return one == null ? 0 : 1;
			}
		}
		source.sendFailure(Component.literal("Only out in deep space, or no such trouble: " + key));
		return 0;
	}

	private static int beast(CommandSourceStack source, String key) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		for (OuterBeast.Kind kind : OuterBeast.Kind.values()) {
			if (kind.key.equals(key)) {
				Vec3 look = player.getLookAngle();
				return OuterLife.put(player.level(), kind, player.position().add(look.x * 12.0, kind.flies ? 3.0 : 0.5, look.z * 12.0), player) == null ? 0 : 1;
			}
		}
		source.sendFailure(Component.literal("No such creature: " + key));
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
