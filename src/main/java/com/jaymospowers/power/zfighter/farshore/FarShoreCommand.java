package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneRun;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneShelter;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneSplinter;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneTurn;
import com.jaymospowers.power.zfighter.farwatch.ShoreWatch;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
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
			.then(Commands.literal("land").then(Commands.argument("world", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(ShoreWorld.values()).map(w -> w.key), b)).executes(c -> land(c.getSource(), StringArgumentType.getString(c, "world")))))
			.then(Commands.literal("town").executes(c -> to(c.getSource(), ShoreWorld.HALFDAY, ShoreTown.middle().offset(4, 0, 7))))
			.then(Commands.literal("camp").then(Commands.argument("world", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(ShoreCamp.values()).map(w -> w.world.key), b)).executes(c -> camp(c.getSource(), StringArgumentType.getString(c, "world")))))
			.then(Commands.literal("cradle").executes(c -> to(c.getSource(), ShoreWorld.WORKS, ShoreCradle.brake().offset(6, -1, 0))))
			.then(Commands.literal("dig").executes(c -> to(c.getSource(), ShoreWorld.LONGBONE, new BlockPos(LongboneDig.X + 6, LongboneDig.Y + 1, LongboneDig.Z)))
				.then(Commands.literal("wake").executes(c -> {
					if (LongboneDig.wakesNow(c.getSource().getPlayerOrException())) {
						return 1;
					}
					c.getSource().sendFailure(Component.literal("Stand at Longbone's dig (/farshore dig), and not while it's waking."));
					return 0;
				}))
				.then(Commands.literal("forget").executes(c -> {
					LongboneDig.forget(c.getSource().getServer());
					c.getSource().sendSuccess(() -> Component.literal("Longbone has never woken."), true);
					return 1;
				}))
				.then(Commands.literal("swell").executes(c -> swell(c.getSource(), false)))
				.then(Commands.literal("chase").executes(c -> swell(c.getSource(), true)))
				.then(Commands.literal("run").executes(c -> {
					if (LongboneRun.begins(c.getSource().getPlayerOrException(), false)) {
						return 1;
					}
					c.getSource().sendFailure(Component.literal("Stand at Longbone's dig (/farshore dig), and not while it's waking or somebody's running already."));
					return 0;
				}))
				.then(Commands.literal("hand").executes(c -> {
					if (LongboneShelter.begins(c.getSource().getPlayerOrException(), false)) {
						return 1;
					}
					c.getSource().sendFailure(Component.literal("Stand at Longbone's dig (/farshore dig), and not while it's waking or anything else is going on there."));
					return 0;
				}))
				.then(Commands.literal("splinter").executes(c -> {
					if (LongboneSplinter.begins(c.getSource().getPlayerOrException(), false)) {
						return 1;
					}
					c.getSource().sendFailure(Component.literal("Stand at Longbone's dig (/farshore dig), and not while it's waking or anything else is going on there."));
					return 0;
				}))
				.then(Commands.literal("turn").executes(c -> LongboneTurn.shows(c.getSource().getPlayerOrException()) ? 1 : 0))
				.then(Commands.literal("lay").executes(c -> {
					LongboneDig.layAnyway();
					c.getSource().sendSuccess(() -> Component.literal("Longbone's dig is laid over whatever stands there, while somebody's near enough for it to be loaded."), true);
					return 1;
				})))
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

	/** A swell through Longbone's hide, now: a heartbeat's, or ({@code chase}) one to run from, from behind the way you look. */
	private static int swell(CommandSourceStack source, boolean chase) throws CommandSyntaxException {
		if (ShoreSwell.now(source.getPlayerOrException(), chase)) {
			return 1;
		}
		source.sendFailure(Component.literal("Stand on Longbone's bare hide first, away from the camps."));
		return 0;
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

	/** Down on one of its worlds, where anyone landing there would come down. */
	private static int land(CommandSourceStack source, String key) throws CommandSyntaxException {
		ShoreWorld world = Arrays.stream(ShoreWorld.values()).filter(w -> w.key.equals(key)).findFirst().orElse(null);
		ServerLevel level = world == null ? null : source.getServer().getLevel(world.level());
		if (level == null) {
			source.sendFailure(Component.literal("There's no world called " + key + "."));
			return 0;
		}
		return to(source, world, world.landing(level));
	}

	/** By the fire of one of the survivors' camps. */
	private static int camp(CommandSourceStack source, String key) throws CommandSyntaxException {
		ShoreCamp camp = Arrays.stream(ShoreCamp.values()).filter(c -> c.world.key.equals(key)).findFirst().orElse(null);
		if (camp == null) {
			source.sendFailure(Component.literal("There's no camp on " + key + "."));
			return 0;
		}
		return to(source, camp.world, camp.middle().offset(4, 0, 4));
	}

	private static int to(CommandSourceStack source, ShoreWorld world, BlockPos at) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		ServerLevel level = source.getServer().getLevel(world.level());
		if (level == null) {
			source.sendFailure(Component.literal(world.key + " isn't in this world."));
			return 0;
		}
		player.stopRiding();
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 90.0F, 0.0F, true);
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
