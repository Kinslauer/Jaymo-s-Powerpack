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
 * An operator's {@code /incursion}, for testing: {@code start <world> [living|dead]}, {@code near <percent> [world]} (how much of its
 * time has gone; 100 brings it down; the soonest if no world is named), {@code stop [world]} (or all of them), {@code seconds} (the soonest has fifteen seconds left), {@code push} and {@code break} (it's beaten that way, now), {@code restore} (the worlds that were lost), {@code charge} (one of a
 * living world's champions comes for the gun near you), {@code survivor} (one who got out of a broken world comes for you) and {@code status}.
 */
final class IncursionCommand {
	/** The worlds one can fall on, by name. The Maw is broken already. */
	private static final Map<String, Integer> WORLDS = new LinkedHashMap<>();

	static {
		WORLDS.put("home", SpaceFlight.HOME);
		for (int world : new int[] {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.VERDANT,
			ZFighterSpace.SOLMERE, ZFighterSpace.SPARED}) {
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
				.then(Commands.literal("wroth").executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world"), Incursion.Kind.WROTH)))
				.then(Commands.literal("stripped").executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world"), Incursion.Kind.STRIPPED)))
				.then(Commands.literal("last").executes(c -> startLast(c.getSource(), StringArgumentType.getString(c, "world"))))))
			.then(Commands.literal("near").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100))
				.then(world().executes(c -> near(c.getSource(), IntegerArgumentType.getInteger(c, "percent"), named(c))))
				.executes(c -> near(c.getSource(), IntegerArgumentType.getInteger(c, "percent"), Incursion.state(c.getSource().getServer())))))
			.then(Commands.literal("stop").then(world().executes(c -> {
				Incursion.end(c.getSource().getServer(), named(c).target());
				return status(c.getSource());
			})).executes(c -> {
				Incursion.end(c.getSource().getServer());
				return status(c.getSource());
			}))
			.then(Commands.literal("seconds").executes(c -> {
				Incursion.State s = Incursion.state(c.getSource().getServer());
				if (!s.on()) {
					c.getSource().sendFailure(Component.literal("Nothing is falling."));
					return 0;
				}
				Incursion.set(c.getSource().getServer(), s.at(Incursion.PACE * (Scorch.LASTS + 100)));
				return status(c.getSource());
			}))
			.then(Commands.literal("push").executes(c -> beaten(c.getSource(), false)))
			.then(Commands.literal("break").executes(c -> beaten(c.getSource(), true)))
			.then(Commands.literal("land").executes(c -> {
				if (!Landing.drop(c.getSource().getPlayerOrException(), Incursion.state(c.getSource().getServer()))) {
					c.getSource().sendFailure(Component.literal("Nothing is falling."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("raid").then(Commands.literal("bombers").executes(c -> raid(c.getSource(), true)))
				.then(Commands.literal("party").executes(c -> raid(c.getSource(), false))))
			.then(Commands.literal("charge").executes(c -> {
				Falls.Fall fall = Falls.on(c.getSource().getServer(), Incursion.on(c.getSource().getPlayerOrException().level()).target());
				if (fall == null || fall.state().what() != Incursion.Kind.LIVING || !Charge.comes(c.getSource().getServer(), fall)) {
					c.getSource().sendFailure(Component.literal("It takes a living world falling on this one, a star gun standing near you, and a champion left up there."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("survivor").executes(c -> {
				net.minecraft.server.level.ServerPlayer player = c.getSource().getPlayerOrException();
				if (!Survivor.comes(player, new Survivor.Grudge(player.getUUID(), 0L, "Maren", new net.minecraft.nbt.CompoundTag(), true, "wind", 0))) {
					c.getSource().sendFailure(Component.literal("Stand under the open sky on the Overworld, in survival, with nothing closing in."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("restore").executes(c -> {
				LostWorlds.restore(c.getSource().getServer());
				if (!LastIncursion.active(c.getSource().getServer())) {
					LastIncursion.forget(c.getSource().getServer());
				}
				Incursion.tell(c.getSource().getServer());
				c.getSource().sendSuccess(() -> Component.literal("Every lost world is whole again, and if the last incursion was over, others can come again."), true);
				return 1;
			}))
			.then(Commands.literal("pace").then(Commands.argument("step", IntegerArgumentType.integer(0, Pace.MOST)).executes(c -> {
				Pace.step(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "step"));
				return pace(c.getSource());
			})).executes(c -> pace(c.getSource())))
			.then(Commands.literal("stars").then(Commands.argument("broken", IntegerArgumentType.integer(0, 10)).executes(c -> {
				Pace.broken(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "broken"));
				Incursion.tell(c.getSource().getServer());
				return pace(c.getSource());
			})))
			.then(Commands.literal("status").executes(c -> status(c.getSource()))));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> world() {
		return Commands.argument("world", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(WORLDS.keySet(), b));
	}

	/** The one falling on the world that was named. */
	private static Incursion.State named(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c) {
		return Incursion.state(c.getSource().getServer(), WORLDS.getOrDefault(StringArgumentType.getString(c, "world"), Incursion.NONE));
	}

	private static int near(CommandSourceStack source, int percent, Incursion.State s) {
		if (!s.on()) {
			source.sendFailure(Component.literal("Nothing is falling."));
			return 0;
		}
		double gap = Incursion.FAR * (1.0 - percent / 100.0);
		if (gap <= 0.0) {
			// (all the way is all the way: nobody stops this one)
			Endings.struck(source.getServer(), s.at(0.0));
			return 1;
		}
		Incursion.set(source.getServer(), s.at(gap));
		return status(source);
	}

	/** The soonest is pushed away, or broken, as if somebody had just done the last of it; so what comes after can be looked at (broken from 90 on, it comes down in pieces). */
	private static int beaten(CommandSourceStack source, boolean breaks) {
		Incursion.State s = Incursion.state(source.getServer());
		if (!s.on()) {
			source.sendFailure(Component.literal("Nothing is falling."));
			return 0;
		}
		if (breaks) {
			Endings.broken(source.getServer(), s.fought(s.pushed(), 1.0F));
		} else {
			Endings.pushedAway(source.getServer(), s.fought(1.0F, s.cracked()));
		}
		return 1;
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
		if (!Incursion.on(player.level()).on()) {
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
			source.sendFailure(Component.literal("Two are falling already, or one is on that world, or it's the Wroth and it's falling, or that world is gone (/incursion restore brings lost worlds back)."));
			return 0;
		}
		return status(source);
	}

	private static int startLast(CommandSourceStack source, String name) {
		if (!"home".equals(name)) {
			source.sendFailure(Component.literal("The last incursion can only fall on home."));
			return 0;
		}
		if (!LastIncursion.start(source.getServer())) {
			source.sendFailure(Component.literal("Nothing can be falling already, and the Overworld must not have joined yet."));
			return 0;
		}
		return status(source);
	}

	private static int status(CommandSourceStack source) {
		java.util.List<Incursion.State> all = Incursion.all(source.getServer());
		if (all.isEmpty()) {
			source.sendSuccess(() -> Component.literal("Nothing is falling."), false);
		}
		all.forEach(s -> status(source, s));
		return all.size();
	}

	private static void status(CommandSourceStack source, Incursion.State s) {
		String on = WORLDS.entrySet().stream().filter(e -> e.getValue() == s.target()).map(Map.Entry::getKey).findFirst().orElse("?");
		long minutes = Math.round(s.gap() / Incursion.PACE / 1200.0);
		source.sendSuccess(() -> Component.literal(String.format("A %s world is falling on %s: %d%% of its time gone, %d blocks off, about %d minutes left%s.",
			s.what().name().toLowerCase(java.util.Locale.ROOT), on, Math.round(s.near() * 100.0F), Math.round(s.off()), minutes,
			s.closing() ? ", closing in" : "")), false);
	}
}
