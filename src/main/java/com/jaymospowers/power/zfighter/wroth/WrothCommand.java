package com.jaymospowers.power.zfighter.wroth;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Arrays;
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
