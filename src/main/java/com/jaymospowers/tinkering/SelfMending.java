package com.jaymospowers.tinkering;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

/**
 * What mendsteel does ({@link Trait#SELF_MENDING}): a tool or a piece of armour with any of it in mends {@link #MENDS} every {@link #EVERY}
 * ticks, worn, held or carried, so long as whoever has it has struck nobody and been hurt by nobody for {@link #QUIET}. A broken one comes back too.
 */
public final class SelfMending {
	/** (few and far between: a held tool that changes is lifted again in the hand) */
	static final int EVERY = 200, MENDS = 5, QUIET = 200;

	/** When each was last in a fight (server ticks). */
	private static final Map<UUID, Integer> FOUGHT = new HashMap<>();

	private SelfMending() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
			if (!(source.getEntity() instanceof LivingEntity by) || by == target) {
				return;
			}
			if (target instanceof ServerPlayer hurt) {
				FOUGHT.put(hurt.getUUID(), hurt.level().getServer().getTickCount());
			}
			if (by instanceof ServerPlayer striker) {
				FOUGHT.put(striker.getUUID(), striker.level().getServer().getTickCount());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			int now = server.getTickCount();
			if (now % EVERY != 0) {
				return;
			}
			FOUGHT.values().removeIf(at -> now - at > QUIET);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!FOUGHT.containsKey(player.getUUID()) && player.isAlive() && !player.isUsingItem()) {
					mend(player);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FOUGHT.clear());
	}

	/** Everything of it that {@code player} has on them mends once. Returns how many did. */
	public static int mend(Player player) {
		Inventory has = player.getInventory();
		int mended = 0;
		for (int i = 0; i < has.getContainerSize(); i++) {
			ItemStack stack = has.getItem(i);
			if (stack.isEmpty() || stack.getDamageValue() <= 0 || !ToolStats.tool(stack) || Trait.SELF_MENDING.level(stack) <= 0) {
				continue;
			}
			ToolDamageUtil.repair(ToolStack.from(stack), MENDS);
			mended++;
		}
		return mended;
	}
}
