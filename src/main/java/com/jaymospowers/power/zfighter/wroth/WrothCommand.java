package com.jaymospowers.power.zfighter.wroth;

import com.mojang.brigadier.CommandDispatcher;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** {@code /wroth}, for operators: into the Wroth and out again. */
final class WrothCommand {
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
			.then(Commands.literal("leave").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				player.removeAttached(Wroth.OF_IT);
				BlockPos home = Wroth.middle(c.getSource().getServer());
				player.teleportTo(c.getSource().getServer().overworld(), home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
				return 1;
			})));
	}
}
