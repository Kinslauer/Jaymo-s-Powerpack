package com.jaymospowers.power.web;

import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/** For operators, to try the {@link BlackShell} without waiting for it: {@code /blackshell}. */
final class ShellCommand {
	private ShellCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("blackshell").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("start").executes(c -> {
				MinecraftServer server = c.getSource().getServer();
				server.overworld().removeAttached(BlackShell.FINISHED);
				if (!BlackShell.here(server)) {
					BlackShell.comes(server);
				}
				return say(c.getSource(), "The black is here. /blackshell shut 100 closes the sky at once.");
			}))
			.then(Commands.literal("shut").then(Commands.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
				ServerLevel home = c.getSource().getServer().overworld();
				if (!BlackShell.here(c.getSource().getServer())) {
					return fail(c.getSource(), "The black isn't here: /blackshell start first.");
				}
				int percent = IntegerArgumentType.getInteger(c, "percent");
				home.setAttached(BlackShell.SINCE, home.getGameTime() - (long) BlackShell.CLOSES * percent / 100);
				return say(c.getSource(), percent + "% of the sky is shut.");
			})))
			.then(Commands.literal("raid").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!BlackShell.here(c.getSource().getServer()) || player.level() != c.getSource().getServer().overworld() || ShellNights.raiding()) {
					return fail(c.getSource(), "Stand on the Overworld with the black here (/blackshell start) and no raid on already.");
				}
				return ShellNights.falls(player.level(), player) ? say(c.getSource(), "His drakes are coming down (night " + ShellNights.nights(c.getSource().getServer()) + ").")
					: fail(c.getSource(), "They found nowhere to come down.");
			}))
			.then(Commands.literal("thing").then(Commands.argument("which", StringArgumentType.word())
				.suggests((c, builder) -> SharedSuggestionProvider.suggest(ShellThings.ids(), builder)).executes(c -> {
					ServerPlayer player = c.getSource().getPlayerOrException();
					String which = StringArgumentType.getString(c, "which");
					if (!BlackShell.here(c.getSource().getServer()) || player.level() != c.getSource().getServer().overworld()) {
						return fail(c.getSource(), "Stand on the Overworld with the black here (/blackshell start).");
					}
					return ShellThings.start(player.level(), which, player) ? say(c.getSource(), "Begun: " + which + ". It's over by itself, or in five minutes.")
						: fail(c.getSource(), "There's no place for that here, or no such thing: " + String.join(", ", ShellThings.ids()));
				})))
			.then(Commands.literal("spire").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!BlackShell.here(c.getSource().getServer()) || player.level() != c.getSource().getServer().overworld()) {
					return fail(c.getSource(), "Stand on the Overworld with the black here (/blackshell start).");
				}
				return ShellSpire.raisesBy(player.level(), player) ? say(c.getSource(), "It's up, near you. Put an empty hand on it, wearing a symbiote.")
					: fail(c.getSource(), "It needs open, nearly level earth 9 to 20 blocks from you.");
			}))
			.then(Commands.literal("hound").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!BlackShell.here(c.getSource().getServer()) || player.level() != c.getSource().getServer().overworld() || !ShellNights.dark(player.level())) {
					return fail(c.getSource(), "It has to be night, on the Overworld, with the black here.");
				}
				return PaleHound.comes(player.level(), player) != null ? say(c.getSource(), "It's beside you. It leads you to whoever's held (/blackshell thing nest).") : fail(c.getSource(), "It couldn't come.");
			}))
			.then(Commands.literal("hunters").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (player.level() != c.getSource().getServer().overworld() || !ShellHunted.hunted(player)) {
					return fail(c.getSource(), "Stand on the Overworld in survival, wearing a symbiote.");
				}
				return hunters("tries", player) ? say(c.getSource(), "A band of Bellwardens is coming for you.") : fail(c.getSource(), "They found nowhere to come from (it needs Jaymo's Kingdoms and MCA).");
			}).then(Commands.literal("hall").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				return player.level() == c.getSource().getServer().overworld() && hunters("digs", player) ? say(c.getSource(), "Their hall is dug, near where you're looking: find the stair.")
					: fail(c.getSource(), "They have one already, or there's no dry ground for it 24 to 58 blocks the way you're looking.");
			})))
			.then(Commands.literal("nether").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!BlackShell.here(c.getSource().getServer()) || !com.jaymospowers.compat.Stacked.players(c.getSource().getServer(), net.minecraft.world.level.Level.NETHER).contains(player)) {
					return fail(c.getSource(), "You have to be in the Nether, with the black here (/blackshell start).");
				}
				return ShellNether.starts(player.level(), player) ? say(c.getSource(), "It's in them. Their Master comes in a few seconds.") : fail(c.getSource(), "There's nothing here for it, or it's here already.");
			}))
			.then(Commands.literal("hole").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				return ShellHoles.opens(player.level(), player.blockPosition()) ? say(c.getSource(), "The sky is open here till night.")
					: fail(c.getSource(), "It has to be day, on the Overworld, with the black here and no hole already.");
			}))
			.then(Commands.literal("king").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				return ShellNights.descends(player.level(), player.position()) ? say(c.getSource(), "He's down.") : fail(c.getSource(), "He found nowhere to stand.");
			}))
			.then(Commands.literal("giant").executes(c -> {
				// (beside you, King or no King)
				ServerPlayer player = c.getSource().getPlayerOrException();
				ServerLevel level = player.level();
				if (Pallbearer.on(level) != null) {
					return fail(c.getSource(), "It's up already. /blackshell giant down breaks its knees, /blackshell giant end takes it apart.");
				}
				net.minecraft.world.phys.Vec3 ahead = net.minecraft.world.phys.Vec3.directionFromRotation(0.0F, player.getYRot()).scale(60.0).add(player.position());
				return Pallbearer.raise(level, new net.minecraft.world.phys.Vec3(ahead.x, Pallbearer.earth(level, ahead.x, ahead.z, player.getY()), ahead.z), player.position()) != null
					? say(c.getSource(), "It's getting up, 60 blocks the way you're looking. By itself it comes with him once the sky is all shut (/blackshell shut 100, /blackshell king).") : fail(c.getSource(), "It couldn't come.");
			}).then(Commands.literal("down").executes(c -> {
				Pallbearer giant = Pallbearer.on(c.getSource().getPlayerOrException().level());
				return giant != null && giant.brought() ? say(c.getSource(), "Both its knees are broken. Put an empty hand on its chest, as a Tinkerer or with nanites in you.") : fail(c.getSource(), "There isn't one on its feet.");
			})).then(Commands.literal("end").executes(c -> {
				Pallbearer.over(c.getSource().getPlayerOrException().level());
				return say(c.getSource(), "It's done.");
			})))
			.then(Commands.literal("unburied").executes(c -> {
				// (to the first of them still asleep, or to the thread)
				ServerPlayer player = c.getSource().getPlayerOrException();
				MinecraftServer server = c.getSource().getServer();
				ServerLevel reef = ReefWorld.of(server);
				if (reef == null) {
					return fail(c.getSource(), "There's no Reef in this world.");
				}
				if (Unburied.sleepers(server).isEmpty()) {
					server.overworld().setAttached(Unburied.SLEEPERS, Unburied.chosen(server, reef.getRandom()));
				}
				net.minecraft.world.phys.Vec3 to = net.minecraft.world.phys.Vec3.atBottomCenterOf(com.jaymospowers.power.web.reef.ReefLand.neck(reef).above(18));
				for (int i = Unburied.sleepers(server).size() - 1; i >= 0; i--) {
					if (!Unburied.sleepers(server).get(i).awake()) {
						to = Unburied.beside(reef, i);
					}
				}
				player.teleportTo(reef, to.x, to.y, to.z, java.util.Set.of(), 0.0F, 0.0F, true);
				return say(c.getSource(), Unburied.cut(server) ? "Its thread is cut: he dies where he falls. /blackshell unburied reset puts it back." : Unburied.asleep(server) + " of "
					+ Unburied.sleepers(server).size() + " are asleep. Use your hand on a cocoon. /blackshell unburied wake wakes them all.");
			}).then(Commands.literal("wake").executes(c -> {
				MinecraftServer server = c.getSource().getServer();
				for (int i = 0; i < Unburied.sleepers(server).size(); i++) {
					Unburied.wakes(server, i);
				}
				return Unburied.sleepers(server).isEmpty() ? fail(c.getSource(), "Nobody has been near it yet: /blackshell unburied first.") : say(c.getSource(), "They're awake. Use a Star Piece on the thread under its neck.");
			})).then(Commands.literal("cut").executes(c -> {
				c.getSource().getServer().overworld().setAttached(Unburied.CUT, true);
				return say(c.getSource(), "It's cut: he dies where he falls, and whoever beat him has his place.");
			})).then(Commands.literal("reset").executes(c -> {
				Unburied.reset(c.getSource().getServer());
				return say(c.getSource(), "It's whole again, and others are asleep on it.");
			})))
			.then(Commands.literal("inside").executes(c -> {
				// (as if their wounds had finished them, whatever they wear and whatever the sky's doing)
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (player.hasAttached(InsideBlack.AWAY) || c.getSource().getServer().getLevel(InsideBlack.where) == null) {
					return fail(c.getSource(), "You're inside already, or there's no such place in this world.");
				}
				InsideBlack.falls(player, true);
				return say(c.getSource(), "You're going in. /blackshell inside home brings you out alive, /blackshell inside free breaks the drake's chains.");
			}).then(Commands.literal("home").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (!player.hasAttached(InsideBlack.AWAY)) {
					return fail(c.getSource(), "You aren't inside: /blackshell inside first.");
				}
				InsideBlack.home(player);
				return say(c.getSource(), "You're back in your body.");
			})).then(Commands.literal("free").executes(c -> InsideBlack.frees(c.getSource().getPlayerOrException()) ? say(c.getSource(), "It's loose. Use your hand on it to climb on.")
				: fail(c.getSource(), "You aren't inside, or the drake isn't there yet."))))
			.then(Commands.literal("dimmet").executes(c -> Dimmet.visit(c.getSource().getPlayerOrException()) ? say(c.getSource(), "This is Dimmet. /blackshell dimmet seen brings the drakes.")
				: fail(c.getSource(), "There's no Dimmet in this world.")).then(Commands.literal("seen").executes(c -> {
					ServerPlayer player = c.getSource().getPlayerOrException();
					if (!Dimmet.is(player.level())) {
						return fail(c.getSource(), "You aren't on Dimmet: /blackshell dimmet first.");
					}
					Dimmet.seen(player.level(), player.position());
					return say(c.getSource(), "The Reef has seen you.");
				})))
			.then(Commands.literal("champion").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				Mob mob = ShellNights.strongest(player.level(), player.position());
				if (mob == null) {
					return fail(c.getSource(), "There's nobody about for him to take.");
				}
				ShellNights.crown(player.level(), mob);
				return say(c.getSource(), mob.getName().getString() + " is his now.");
			}))
			.then(Commands.literal("kneel").executes(c -> {
				// (the nearest King, beaten as if by you; under the shell or on the Reef he can be taken hold of)
				ServerPlayer player = c.getSource().getPlayerOrException();
				for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(80.0), ReefKing::is)) {
					if (ShellShadow.is(mob)) {
						continue;
					}
					if (KingSeized.can(player.level())) {
						mob.removeAttached(ReefKing.KING);
						KingSeized.kneel(player.level(), mob);
						return say(c.getSource(), "He can't stand. Use your hand on him.");
					}
				}
				return fail(c.getSource(), "No King near, or his cage has never been opened (/blackshell start).");
			}))
			.then(Commands.literal("crown").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (ReefCrown.has(player)) {
					ReefCrown.lose(player);
					return say(c.getSource(), "You aren't the Reef's King any more.");
				}
				ReefCrown.give(player);
				return say(c.getSource(), "You're the Reef's King.");
			}))
			.then(Commands.literal("allblack").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (AllBlack.won(player)) {
					AllBlack.lose(player);
					return say(c.getSource(), "The All-Black isn't yours any more.");
				}
				AllBlack.win(player);
				return say(c.getSource(), "It's yours, as if you'd beaten him. Put on Living Armor, with a black or red symbiote.");
			}))
			.then(Commands.literal("star").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (StarHost.is(player)) {
					StarHost.leaves(player);
					return say(c.getSource(), "The star has left you.");
				}
				if (!BlackShell.here(c.getSource().getServer())) {
					return fail(c.getSource(), "It only stays while the black is here (/blackshell start).");
				}
				StarHost.settles(player);
				return say(c.getSource(), "The star is in you. By itself it needs " + StarHost.NIGHTS + " nights shut and a Star Piece held up on the Overworld.");
			}))
			.then(Commands.literal("stop").executes(c -> {
				BlackShell.breaks(c.getSource().getServer());
				return say(c.getSource(), "The sky is open.");
			}))
			.then(Commands.literal("reset").executes(c -> {
				ServerLevel home = c.getSource().getServer().overworld();
				BlackShell.breaks(c.getSource().getServer());
				Unburied.reset(c.getSource().getServer());
				home.removeAttached(BlackShell.OPENED);
				home.removeAttached(BlackShell.FINISHED);
				return say(c.getSource(), "The cage is shut again, as if nobody had ever been there.");
			}))
			.then(Commands.literal("status").executes(c -> status(c.getSource()))));
	}

	/** Kingdoms' {@code ShellHunters}, for {@code player}. */
	private static boolean hunters(String what, ServerPlayer player) {
		return Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("ShellHunters", what, new Class<?>[] {ServerLevel.class, ServerPlayer.class}, false, player.level(), player));
	}

	private static int status(CommandSourceStack source) {
		MinecraftServer server = source.getServer();
		ServerLevel home = server.overworld();
		if (BlackShell.here(server)) {
			Entity champion = ShellNights.championNow(server);
			return say(source, String.format("%d%% of the sky is shut. Nights of it: %d%s. His champion: %s. Freed ones take %d%% off him.", Math.round(BlackShell.over(server) * 100.0F), ShellNights.nights(server),
				(ShellNights.raiding() ? ", and his drakes are down now" : "") + (ShellThings.on() != null ? ", with " + ShellThings.on() : ""), champion != null ? champion.getName().getString() : home.hasAttached(ShellNights.CHAMPION) ? "somewhere far off" : "nobody", Math.round(Taken.weakens(server) * 100.0)));
		}
		Long comes = home.getAttached(BlackShell.COMES);
		return say(source, BlackShell.finished(server) ? "The King is finished for good."
			: comes != null ? String.format("The cage is open. The black gets here in %d minutes of play.", Math.max(0L, (comes - home.getGameTime()) / 1200L))
			: String.format("The cage is shut. He gets out by himself on day %d; this is day %d.", BlackShell.LATE_DAYS, home.getGameTime() / 24_000L));
	}

	private static int say(CommandSourceStack source, String words) {
		source.sendSuccess(() -> Component.literal(words), true);
		return 1;
	}

	private static int fail(CommandSourceStack source, String words) {
		source.sendFailure(Component.literal(words));
		return 0;
	}
}
