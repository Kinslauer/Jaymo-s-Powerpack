// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** {@code /nethermaw status|dive|surface|dock|depart} (operators): read or push the nearest Nethermaw, for testing. */
final class NethermawCommand {
	private NethermawCommand() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext access, Commands.CommandSelection env) {
		dispatcher.register(Commands.literal("nethermaw").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("status").executes(ctx -> act(ctx, "status",
				maw -> ctx.getSource().sendSuccess(() -> Component.literal("Nethermaw: " + maw.describe()), false))))
			.then(Commands.literal("dive").executes(ctx -> act(ctx, "warning", maw -> maw.forceState(NethermawEntity.STATE_WARNING))))
			.then(Commands.literal("surface").executes(ctx -> act(ctx, "surfacing", maw -> maw.forceState(NethermawEntity.STATE_SURFACING))))
			.then(Commands.literal("dock").executes(ctx -> act(ctx, "docked", maw -> maw.forceState(NethermawEntity.STATE_DOCKED))))
			.then(Commands.literal("depart").executes(ctx -> act(ctx, "departing", maw -> maw.forceState(NethermawEntity.STATE_DEPARTING)))));
	}

	private static int act(CommandContext<CommandSourceStack> ctx, String name, Consumer<NethermawEntity> action) {
		CommandSourceStack source = ctx.getSource();
		Vec3 pos = source.getPosition();
		List<NethermawEntity> maws = source.getLevel().getEntitiesOfClass(NethermawEntity.class, new AABB(pos, pos).inflate(128.0), e -> !e.isDeadOrDying());
		if (maws.isEmpty()) {
			source.sendFailure(Component.translatable("commands.jaymoskingdoms.nethermaw.none"));
			return 0;
		}
		NethermawEntity maw = maws.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(pos))).get();
		action.accept(maw);
		if (!name.equals("status")) {
			source.sendSuccess(() -> Component.translatable("commands.jaymoskingdoms.nethermaw.state", name), true);
		}
		return 1;
	}
}
