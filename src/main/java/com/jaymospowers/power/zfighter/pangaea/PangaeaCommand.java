package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * An operator's {@code /pangaea}, for looking the joined land over before it can happen to a world: {@code walk [world]} puts you
 * on it, in the middle of the nearest piece of that world, and {@code here} says whose piece you're on. It's a place of its own
 * ({@link Pangaea#TRIAL}) and touches nothing of the world you came from.
 * <p>
 * {@code join test-world} puts it in the Overworld's place, whole, in the world you're in: for a world made for testing, so it
 * wants the words typed out. The worlds lost so far go in, with the Nether, the Aether and the one that fell; {@code join
 * test-world all} puts every world in. {@code undo} brings the old land back ({@link PangaeaSwitch}).
 * {@code cut} takes the Maw's two pieces out of it ahead of time, and says how far along they are ({@link PangaeaCuts}).
 * {@code raid} sends the next lord's band at the hold you're standing by ({@link PangaeaHolds}).
 */
final class PangaeaCommand {
	private PangaeaCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("pangaea")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("walk").executes(c -> walk(c.getSource(), World.OVERWORLD))
				.then(Commands.argument("world", StringArgumentType.word())
					.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(World.values()).map(PangaeaCommand::name), b))
					.executes(c -> {
						String name = StringArgumentType.getString(c, "world");
						for (World world : World.values()) {
							if (name(world).equals(name)) {
								return walk(c.getSource(), world);
							}
						}
						c.getSource().sendFailure(Component.literal("No such world."));
						return 0;
					})))
			.then(Commands.literal("join").then(Commands.literal("test-world").executes(c -> join(c.getSource(), false, false))
				.then(Commands.literal("all").executes(c -> join(c.getSource(), true, false)))
				.then(Commands.literal("film").executes(c -> join(c.getSource(), false, true)))))
			.then(Commands.literal("undo").executes(c -> {
				if (PangaeaSwitch.busy() || PangaeaJoined.now() == null) {
					c.getSource().sendFailure(Component.literal(PangaeaSwitch.busy() ? "The land is changing already." : "The Overworld is the old land."));
					return 0;
				}
				PangaeaSwitch.undo(false);
				c.getSource().sendSuccess(() -> Component.literal("The old land is coming back. Everyone in the Overworld leaves it for a minute or so."), true);
				return 1;
			}))
			.then(Commands.literal("cut").executes(c -> {
				PangaeaCuts.ask();
				c.getSource().sendSuccess(() -> Component.literal("The Maw's pieces: " + PangaeaCuts.said()), false);
				return 1;
			}))
			.then(Commands.literal("raid").executes(c -> {
				if (!PangaeaHolds.raid(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.literal("Nobody can raid here: stand by a hold whose fire is lit."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("bargain").executes(c -> {
				if (!DeadMansBargain.offered(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.literal("No bargain here: stand by a lord, with another world's piece near, and nobody else's bargain under way."));
					return 0;
				}
				return 1;
			}))
			.then(Commands.literal("here").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				PangaeaLand land = Pangaea.land(player.level());
				if (land == null) {
					c.getSource().sendFailure(Component.literal("You aren't on the joined land."));
					return 0;
				}
				PangaeaPlan.Spot spot = land.plan().at(player.getBlockX(), player.getBlockZ());
				c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "%s, piece %d %d, %.0f blocks to the next piece, %.0f to the sea, %.2f times as heavy as home",
					spot.land() ? name(spot.world()) : "sea", spot.cellX(), spot.cellZ(), spot.seam(), spot.shore(), PangaeaRules.weight(player))), false);
				return 1;
			})));
	}

	private static int join(CommandSourceStack source, boolean all, boolean seen) {
		if (PangaeaSwitch.busy() || PangaeaJoined.now() != null) {
			source.sendFailure(Component.literal(PangaeaSwitch.busy() ? "The land is changing already." : "The lands have joined already."));
			return 0;
		}
		PangaeaSwitch.join(source.getServer(), Pangaea.going(source.getServer(), false, all), seen);
		source.sendSuccess(() -> Component.literal("The lands are joining. Everyone in the Overworld leaves it for a minute or so. /pangaea undo brings the old land back."), true);
		return 1;
	}

	private static String name(World world) {
		return world.name().toLowerCase(Locale.ROOT);
	}

	private static int walk(CommandSourceStack source, World world) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel level = source.getServer().getLevel(Pangaea.TRIAL);
		PangaeaLand land = level == null ? null : Pangaea.land(level);
		if (land == null) {
			source.sendFailure(Component.literal("The joined land isn't there."));
			return 0;
		}
		double[] best = null;
		double least = Double.MAX_VALUE;
		boolean on = player.level() == level;
		double fromX = on ? player.getX() : land.plan().middleX(), fromZ = on ? player.getZ() : land.plan().middleZ();
		for (Map.Entry<Long, World> piece : land.plan().pieces().entrySet()) {
			if (piece.getValue() != world) {
				continue;
			}
			double[] at = land.plan().heart((int) (piece.getKey() >> 32), piece.getKey().intValue());
			PangaeaPlan.Spot spot = land.plan().at((int) at[0], (int) at[1]);
			double off = Math.hypot(at[0] - fromX, at[1] - fromZ);
			// (not the one you're standing on, so asking again takes you on to the next)
			if (spot.world() == world && spot.shore() > 60.0 && off < least && (!on || off > 200.0)) {
				least = off;
				best = at;
			}
		}
		if (best == null) {
			source.sendFailure(Component.literal("There's no piece of " + name(world) + " here."));
			return 0;
		}
		int x = (int) best[0], z = (int) best[1];
		level.getChunk(x >> 4, z >> 4);
		player.teleportTo(level, x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1.0, z + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
		return 1;
	}
}
