package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/**
 * An operator's {@code /incursion}, for testing: {@code start <world> [living|dead]}, {@code near <percent>} (how much of its
 * way it has come; 100 brings it down), {@code stop}, {@code restore} (the worlds that were lost) and {@code status}.
 */
final class IncursionCommand {
	/** The worlds one can fall on, by name. The Maw is broken already. */
	private static final Map<String, Integer> WORLDS = new LinkedHashMap<>();

	static {
		WORLDS.put("home", SpaceFlight.HOME);
		for (int world : new int[] {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.VERDANT,
			ZFighterSpace.SOLMERE}) {
			WORLDS.put(ZFighterSpace.DESTS[world].key(), world);
		}
		for (com.jaymospowers.power.zfighter.farshore.ShoreWorld world : com.jaymospowers.power.zfighter.farshore.ShoreWorld.values()) {
			WORLDS.put(world.key, world.dest());
		}
	}

	private IncursionCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("incursion")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("start").then(Commands.argument("world", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(WORLDS.keySet(), b))
				.executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world"), Incursion.Kind.LIVING))
				.then(Commands.literal("living").executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world"), Incursion.Kind.LIVING)))
				.then(Commands.literal("dead").executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world"), Incursion.Kind.DEAD)))
				.then(Commands.literal("wroth").executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world"), Incursion.Kind.WROTH)))))
			.then(Commands.literal("near").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
				Incursion.State s = Incursion.state(c.getSource().getServer());
				if (!s.on()) {
					c.getSource().sendFailure(Component.literal("Nothing is falling."));
					return 0;
				}
				double gap = Incursion.FAR * (1.0 - IntegerArgumentType.getInteger(c, "percent") / 100.0);
				if (gap <= 0.0) {
					// (all the way is all the way: nobody stops this one)
					Endings.struck(c.getSource().getServer(), s.at(0.0));
					return 1;
				}
				Incursion.set(c.getSource().getServer(), s.at(gap));
				return status(c.getSource());
			})))
			.then(Commands.literal("stop").executes(c -> {
				Incursion.end(c.getSource().getServer());
				return status(c.getSource());
			}))
			.then(Commands.literal("land").executes(c -> {
				if (!Landing.drop(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.literal("Nothing is falling."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("raid").then(Commands.literal("bombers").executes(c -> raid(c.getSource(), true)))
				.then(Commands.literal("party").executes(c -> raid(c.getSource(), false))))
			.then(Commands.literal("restore").executes(c -> {
				LostWorlds.restore(c.getSource().getServer());
				Incursion.set(c.getSource().getServer(), Incursion.state(c.getSource().getServer()));
				c.getSource().sendSuccess(() -> Component.literal("Every lost world is whole again."), true);
				return 1;
			}))
			.then(Commands.literal("pace").then(Commands.argument("step", IntegerArgumentType.integer(0, Pace.MOST)).executes(c -> {
				Pace.step(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "step"));
				return pace(c.getSource());
			})).executes(c -> pace(c.getSource())))
			.then(Commands.literal("stars").then(Commands.argument("broken", IntegerArgumentType.integer(0, 10)).executes(c -> {
				Pace.broken(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "broken"));
				Incursion.set(c.getSource().getServer(), Incursion.state(c.getSource().getServer()));
				return pace(c.getSource());
			})))
			.then(Commands.literal("status").executes(c -> status(c.getSource()))));
	}

	/** How often they come now, how long till the next, and how many worlds' stars are out. */
	private static int pace(CommandSourceStack source) {
		net.minecraft.server.MinecraftServer server = source.getServer();
		int due = Incursion.due(server);
		source.sendSuccess(() -> Component.literal(String.format("One comes about every %d days (step %d of %d%s). %s The stars of %d worlds are out.",
			Pace.wait(server), Pace.count(server).step(), Pace.MOST, Orchestrator.gone(server) ? ", the Gatekeeper dead" : "",
			due == Integer.MAX_VALUE ? "Nobody has been to another planet, so none will yet." : "The next is due in " + due / 24000 + " days.", Pace.out(server))), false);
		return 1;
	}

	private static int raid(CommandSourceStack source, boolean bombs) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		net.minecraft.server.level.ServerPlayer player = source.getPlayerOrException();
		Incursion.State s = Incursion.state(source.getServer());
		if (!s.on() || Incursion.level(source.getServer(), s.target()) != player.level()) {
			source.sendFailure(Component.literal("Stand on the world something is falling on."));
			return 0;
		}
		Raids.begin(player, bombs);
		return 1;
	}

	private static int start(CommandSourceStack source, String name, Incursion.Kind kind) {
		Integer world = WORLDS.get(name);
		if (world == null) {
			source.sendFailure(Component.literal("No such world: " + String.join(", ", WORLDS.keySet())));
			return 0;
		}
		if (!Incursion.begin(source.getServer(), world, kind)) {
			source.sendFailure(Component.literal("One is falling already, or that world is gone (/incursion restore brings lost worlds back)."));
			return 0;
		}
		return status(source);
	}

	private static int status(CommandSourceStack source) {
		Incursion.State s = Incursion.state(source.getServer());
		if (!s.on()) {
			source.sendSuccess(() -> Component.literal("Nothing is falling."), false);
			return 0;
		}
		String on = WORLDS.entrySet().stream().filter(e -> e.getValue() == s.target()).map(Map.Entry::getKey).findFirst().orElse("?");
		long minutes = Math.round(s.gap() / Incursion.PACE / 1200.0);
		source.sendSuccess(() -> Component.literal(String.format("A %s world is falling on %s: %d%% of the way, %d blocks off, about %d minutes left%s.",
			s.what().name().toLowerCase(java.util.Locale.ROOT), on, Math.round(s.near() * 100.0F), Math.round(s.gap()), minutes,
			s.closing() ? ", closing in" : "")), false);
		return 1;
	}
}
