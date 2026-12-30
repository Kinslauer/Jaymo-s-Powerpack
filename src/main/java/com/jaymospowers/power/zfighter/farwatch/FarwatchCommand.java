package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** {@code /farwatch}, for operators: brings one of them, to try them out. */
final class FarwatchCommand {
	private FarwatchCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("farwatch")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("beside").then(Commands.argument("who", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Farwatch.Who.values()).map(Farwatch.Who::key), b))
				.executes(c -> beside(c.getSource(), StringArgumentType.getString(c, "who")))))
			.then(Commands.literal("fall").then(Commands.argument("who", StringArgumentType.greedyString())
				.executes(c -> fall(c.getSource(), StringArgumentType.getString(c, "who")))))
			.then(Commands.literal("speak").then(Commands.argument("who", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Farwatch.Who.values()).map(Farwatch.Who::key), b))
				.executes(c -> speak(c.getSource(), StringArgumentType.getString(c, "who")))))
			.then(Commands.literal("rank").then(Commands.argument("worlds", IntegerArgumentType.integer(0, 3)).executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				player.setAttached(FarwatchJoining.JOINED, new FarwatchJoining.Joined(IntegerArgumentType.getInteger(c, "worlds"), -FarwatchJoining.CALL_EVERY));
				if (!StarIronToken.carried(player)) {
					StarIronToken.give(player);
				}
				return 1;
			})))
			.then(Commands.literal("leave").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				player.removeAttached(FarwatchJoining.JOINED);
				player.removeAttached(FarwatchJoining.SPOKEN);
				return 1;
			}))
			.then(Commands.literal("trial").executes(c -> {
				if (!FarwatchTrial.now(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.literal("Nobody could come: stand in the open, with MCA in the game."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("rock").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				net.minecraft.world.phys.Vec3 door = FarwatchStation.ready(c.getSource().getServer());
				player.teleportTo(c.getSource().getServer().getLevel(SpaceFlight.DEEP_SPACE), door.x, door.y, door.z, java.util.Set.of(), 0.0F, 0.0F, true);
				return 1;
			}))
			.then(Commands.literal("hold").executes(c -> FarwatchHold.put(c.getSource().getPlayerOrException(), HoldPlan.door()) ? 1 : 0))
			.then(Commands.literal("recruit").executes(c -> {
				if (!com.jaymospowers.power.zfighter.ZFighterPatrol.enlistNow(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.literal("Nobody within 40 blocks has it in them, or there's nowhere to land. Try a bigger town you don't rule."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("start").executes(c -> com.jaymospowers.power.zfighter.PatrolStart.begin(c.getSource().getPlayerOrException()) ? 1 : 0))
			.then(Commands.literal("cell").executes(c -> {
				PatrolCells.take(c.getSource().getServer(), new PatrolCells.Held("Somebody", new net.minecraft.nbt.CompoundTag(), "wanted", false));
				return 1;
			}))
			.then(Commands.literal("station").executes(c -> {
				BlockPos at = FarwatchStation.centre(c.getSource().getServer());
				c.getSource().sendSuccess(() -> Component.literal("The Farwatch's station is at " + at.toShortString() + " in deep space."), false);
				return 1;
			}))
			.then(Commands.literal("bread").then(Commands.argument("how", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(PassTheBread.HOWS, b))
				.executes(c -> {
					String how = StringArgumentType.getString(c, "how");
					if (!PassTheBread.HOWS.contains(how)) {
						c.getSource().sendFailure(Component.literal("One of " + String.join(", ", PassTheBread.HOWS) + "."));
						return 0;
					}
					PassTheBread.put(c.getSource().getServer(), how);
					c.getSource().sendSuccess(() -> Component.literal("Vesna and Ondric: " + how + ". (will and warning play at the station's table)"), true);
					return 1;
				})))
			.then(Commands.literal("whole").executes(c -> {
				Farwatch.set(c.getSource().getServer(), Farwatch.Roll.FULL);
				c.getSource().sendSuccess(() -> Component.literal("Everyone of the Farwatch is alive again."), true);
				return 1;
			})));
	}

	private static int beside(CommandSourceStack source, String who) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		Farwatch.Who one = Farwatch.Who.byKey(who);
		if (one == null || player.level().dimension() != SpaceFlight.DEEP_SPACE || !FarwatchMeetings.join(player, one)) {
			source.sendFailure(Component.literal("Be out in deep space, and name one who's alive and not about already (they need MCA)."));
			return 0;
		}
		return 1;
	}

	private static int speak(CommandSourceStack source, String who) throws CommandSyntaxException {
		Farwatch.Who one = Farwatch.Who.byKey(who);
		if (one == null) {
			source.sendFailure(Component.literal("Nobody of that name."));
			return 0;
		}
		FarwatchJoining.speaks(source.getPlayerOrException(), one, 0);
		return 1;
	}

	private static int fall(CommandSourceStack source, String names) {
		List<String> there = Arrays.stream(names.split("[ ,]+")).filter(n -> Farwatch.Who.byKey(n) != null).distinct().toList();
		if (there.isEmpty() || !Incursion.falling(source.getServer())) {
			source.sendFailure(Component.literal("Nothing is falling, or none of those is one of them."));
			return 0;
		}
		FarwatchMeetings.come(source.getServer(), Incursion.state(source.getServer()).target(), there);
		source.sendSuccess(() -> Component.literal("At the falling world: " + String.join(", ", there)), true);
		return there.size();
	}
}
