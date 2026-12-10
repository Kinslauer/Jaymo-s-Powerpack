package com.jaymoskitchen.rest.mixin;

import com.jaymoskitchen.rest.LieDown;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** One on the floor ({@link LieDown}) awake, or asleep away from a fire, isn't counted among the sleepers: they don't bring the morning. */
@Mixin(SleepStatus.class)
abstract class FloorSleepStatusMixin {
	@Redirect(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSleeping()Z"))
	private boolean jaymoskitchen$floorCounts(ServerPlayer player) {
		return player.isSleeping() && LieDown.counts(player);
	}
}
