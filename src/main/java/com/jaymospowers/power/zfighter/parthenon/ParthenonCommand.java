package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Arrays;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * An operator's {@code /parthenon}, for testing: {@code start <world>} (it's over that world, coming in), {@code day <1-20>} (that day of
 * its hold), {@code leave} (it lets go and looks for the next), {@code stop} (it's been beaten), {@code reset} (as if it had never come)
 * and {@code status}.
 */
final class ParthenonCommand {
	private ParthenonCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("parthenon")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("start").then(Commands.argument("world", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Parthenon.WORLDS).mapToObj(ParthenonCommand::name), b))
				.executes(c -> start(c.getSource(), StringArgumentType.getString(c, "world")))))
			.then(Commands.literal("day").then(Commands.argument("day", IntegerArgumentType.integer(1, Parthenon.HOLD_DAYS))
				.executes(c -> day(c.getSource(), IntegerArgumentType.getInteger(c, "day")))))
			.then(Commands.literal("leave").executes(c -> {
				Parthenon.leave(c.getSource().getServer());
				return status(c.getSource());
			}))
			.then(Commands.literal("stop").executes(c -> {
				Parthenon.stop(c.getSource().getServer());
				return status(c.getSource());
			}))
			.then(Commands.literal("reset").executes(c -> {
				Parthenon.set(c.getSource().getServer(), Parthenon.Star.QUIET);
				Roots.over(c.getSource().getServer());
				GreyLand.green(c.getSource().getServer());
				return status(c.getSource());
			}))
			.then(Commands.literal("inside").executes(c -> {
				ServerLevel inside = c.getSource().getServer().getLevel(Inside.LEVEL);
				if (inside == null || !Parthenon.at(c.getSource().getServer()).holds()) {
					c.getSource().sendFailure(Component.literal("It has to have hold of a world first: /parthenon start, then /parthenon day 1."));
					return 0;
				}
				Inside.enter(inside, c.getSource().getPlayerOrException(), new BlockPos(0, HullLand.FLOOR + 1, 3), 0.0F);
				return 1;
			}))
			.then(Commands.literal("copy").executes(c -> {
				Copies.send(c.getSource().getServer(), c.getSource().getLevel(), c.getSource().getPlayerOrException(), Copies.Fight.NONE);
				return 1;
			}))
			.then(Commands.literal("keep").executes(c -> {
				SmallStar.left(c.getSource().getLevel(), c.getSource().getPosition(), 0);
				return 1;
			}))
			.then(Commands.literal("grow").then(Commands.argument("size", IntegerArgumentType.integer(0, SmallStar.FULL)).executes(c -> {
				if (SmallStar.grow(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()), IntegerArgumentType.getInteger(c, "size"))) {
					return 1;
				}
				c.getSource().sendFailure(Component.literal("There's no part set down near you."));
				return 0;
			})))
			.then(Commands.literal("roots").executes(c -> roots(c.getSource())))
			.then(Commands.literal("status").executes(c -> status(c.getSource()))));
	}

	private static String name(int world) {
		return ZFighterSpace.DESTS[world].key();
	}

	private static int start(CommandSourceStack source, String name) {
		int world = Arrays.stream(Parthenon.WORLDS).filter(w -> name(w).equals(name)).findFirst().orElse(Parthenon.NONE);
		if (!Parthenon.come(source.getServer(), world)) {
			source.sendFailure(Component.literal("It takes one of rustfall, glacia, cinder or verdant, not gone, with nothing falling and the Parthenon over none already."));
			return 0;
		}
		return status(source);
	}

	private static int day(CommandSourceStack source, int day) {
		MinecraftServer server = source.getServer();
		Parthenon.Star star = Parthenon.at(server);
		if (!star.on()) {
			source.sendFailure(Component.literal("The Parthenon isn't over any world."));
			return 0;
		}
		Parthenon.set(server, star.held((day - 1) * Parthenon.DAY + Parthenon.DAY / 2));
		return status(source);
	}

	/** Where its roots stand, to go to. */
	private static int roots(CommandSourceStack source) {
		Roots.Site site = Roots.at(source.getServer());
		if (site.roots().isEmpty()) {
			source.sendFailure(Component.literal("No roots yet: they come down once somebody stands on the world it has hold of."));
			return 0;
		}
		for (Roots.Root root : site.roots()) {
			String line = String.format("Root at %d %d %d: %s. Its knot is on the south side, two blocks up.", root.foot().getX(), root.foot().getY(), root.foot().getZ(),
				!root.seated() ? "not down yet, go near" : root.down() ? "broken, " + root.metal() + " of " + Roots.MENDS + " metal toward mending" : "standing");
			source.sendSuccess(() -> Component.literal(line), false);
		}
		source.sendSuccess(() -> Component.literal("People taken up them: " + site.taken()), false);
		return 1;
	}

	private static int status(CommandSourceStack source) {
		Parthenon.Star star = Parthenon.at(source.getServer());
		String line = star.on() ? star.holds() ? String.format("The Parthenon has hold of %s: day %d of %d, %d%% grey. It has had %d before it.", name(star.world()), star.day(),
			Parthenon.HOLD_DAYS, Math.round(star.drained() * 100.0F), star.visits()) : String.format("The Parthenon is coming in over %s.", name(star.world()))
			: star.due() < 0 ? "The Parthenon isn't coming: nobody here has settled Rustfall yet."
			: String.format("The Parthenon comes in %.1f days of play.", star.due() / (float) Parthenon.DAY);
		source.sendSuccess(() -> Component.literal(line), false);
		return 1;
	}
}
