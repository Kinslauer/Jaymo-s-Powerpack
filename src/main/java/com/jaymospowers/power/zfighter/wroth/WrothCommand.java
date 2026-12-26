package com.jaymospowers.power.zfighter.wroth;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** {@code /wroth}, for operators: into the Wroth and out again. */
final class WrothCommand {
	/** A world by name, to be taken ({@code war}) or only gone to. */
	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> world(boolean war) {
		return Commands.argument("world", StringArgumentType.word())
			.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(WrothWorlds.WORLDS).mapToObj(WrothWorlds::key), b))
			.executes(c -> {
				int world = WrothWorlds.byKey(StringArgumentType.getString(c, "world"));
				ServerPlayer player = c.getSource().getPlayerOrException();
				player.setAttached(Wroth.OF_IT, true);
				return world != com.jaymospowers.power.zfighter.SpaceFlight.NONE && WrothWorlds.go(player, world, war) ? 1 : 0;
			});
	}

	private WrothCommand() {
	}

	private static int raid(CommandSourceStack source, boolean monsters) {
		ServerLevel level = Wroth.level(source.getServer());
		WrothHolds.Hold near = level == null || source.getLevel() != level ? null : WrothHolds.near(level, BlockPos.containing(source.getPosition()), WrothBuilds.NEAR);
		if (near == null || !WrothRaids.comes(level, near, monsters)) {
			source.sendFailure(Component.literal("Nobody can raid here: stand by a hold of the Wroth, with one of another side in reach."));
			return 0;
		}
		return 1;
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("wroth")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("go").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				ServerLevel level = Wroth.level(c.getSource().getServer());
				if (level == null) {
					c.getSource().sendFailure(Component.literal("The Wroth isn't in this world."));
					return 0;
				}
				player.setAttached(Wroth.OF_IT, true);
				BlockPos middle = Wroth.middle(c.getSource().getServer());
				player.teleportTo(level, middle.getX() + 0.5, Wroth.ground(c.getSource().getServer()) + 24, middle.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 300, 0, false, false, true));
				return 1;
			}))
			.then(Commands.literal("holds").executes(c -> {
				ServerLevel level = Wroth.level(c.getSource().getServer());
				List<WrothHolds.Hold> holds = level == null ? List.of() : WrothHolds.all(level);
				for (WrothHolds.Hold hold : holds) {
					WrothHolds.Life life = hold.life();
					c.getSource().sendSuccess(() -> Component.literal((life.camp() ? "Camp" : "Village") + " at " + hold.at().toShortString() + ": " + life.side().name().toLowerCase(java.util.Locale.ROOT)
						+ " (" + life.kin() + "), step " + life.step() + ", " + hold.people() + " people, drink " + Math.round(life.drink()) + ", food " + Math.round(life.food())
						+ ", " + life.herd() + " beasts, " + life.captives() + " captives, lives by " + String.join(" ", life.ways()) + ", " + life.built().size() + " built"), false);
				}
				return holds.size();
			}))
			.then(Commands.literal("days").then(Commands.argument("days", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 200)).executes(c -> {
				ServerLevel level = Wroth.level(c.getSource().getServer());
				for (int i = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "days"); level != null && i > 0; i--) {
					WrothHolds.all(level).forEach(was -> WrothHolds.put(level, WrothHolds.day(level, WrothHolds.at(level, was.at()))));
					WrothRaids.far(level);
				}
				return 1;
			})))
			.then(Commands.literal("camp").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				ServerLevel level = Wroth.level(c.getSource().getServer());
				BlockPos camp = level == null ? null : WrothHolds.all(level).stream().filter(h -> h.life().camp()).map(WrothHolds.Hold::at)
					.min(java.util.Comparator.comparingDouble(at -> Math.hypot(at.getX() - player.getX(), at.getZ() - player.getZ()))).orElse(null);
				if (camp == null) {
					c.getSource().sendFailure(Component.literal("There's no camp. They're pitched when somebody first comes to the Wroth."));
					return 0;
				}
				level.getChunk(camp);
				player.setAttached(Wroth.OF_IT, true);
				player.teleportTo(level, camp.getX() + 0.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, camp.getX(), camp.getZ()) + 1, camp.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
				return 1;
			}))
			.then(Commands.literal("raid").executes(c -> raid(c.getSource(), false)).then(Commands.literal("monsters").executes(c -> raid(c.getSource(), true))))
			.then(Commands.literal("soul").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				player.setAttached(Wroth.OF_IT, true);
				WrothUrge.begin(player);
				return 1;
			}))
			.then(Commands.literal("urge").then(Commands.argument("want", StringArgumentType.word())
				.suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(WrothUrge.Want.values()).map(WrothUrge.Want::key), b))
				.executes(c -> {
					ServerPlayer player = c.getSource().getPlayerOrException();
					for (WrothUrge.Want want : WrothUrge.Want.values()) {
						if (want.key().equals(StringArgumentType.getString(c, "want"))) {
							WrothUrge.begin(player);
							player.setAttached(WrothUrge.URGE, player.getAttached(WrothUrge.URGE).wanting(want, c.getSource().getServer().overworld().getGameTime()));
							return 1;
						}
					}
					return 0;
				})))
			.then(Commands.literal("take").executes(c -> WrothUrge.take(c.getSource().getPlayerOrException(), c.getSource().getServer().getTickCount()) ? 1 : 0))
			.then(Commands.literal("twin").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				return WrothTwin.comes(player, player.getAttachedOrElse(WrothTwin.TWIN, WrothTwin.Twin.NONE), c.getSource().getServer().getTickCount()) ? 1 : 0;
			}))
			.then(Commands.literal("take_world").then(world(true)))
			.then(Commands.literal("cross").then(world(false)))
			.then(Commands.literal("hunted").then(Commands.argument("held", com.mojang.brigadier.arguments.FloatArgumentType.floatArg(0.0F)).executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				WrothUrge.begin(player);
				player.setAttached(WrothHunted.NAME, new WrothHunted.Name(com.mojang.brigadier.arguments.FloatArgumentType.getFloat(c, "held"), 0L));
				c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Known to: " + WrothHunted.known(player)), false);
				return 1;
			})))
			.then(Commands.literal("farwatch").executes(c -> com.jaymospowers.power.zfighter.farwatch.FarwatchHunting.after(c.getSource().getPlayerOrException()) ? 1 : 0))
			.then(Commands.literal("leave").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				player.removeAttached(Wroth.OF_IT);
				BlockPos home = Wroth.middle(c.getSource().getServer());
				player.teleportTo(c.getSource().getServer().overworld(), home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
				return 1;
			})));
	}
}
