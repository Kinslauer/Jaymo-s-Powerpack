package com.jaymoskingdoms.mixin.gritshell;

import com.jaymoskingdoms.gritshell.ShellHiding;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Hiding in the gritshell's Shell, you heal {@link ShellHiding#HEAL_SLOWER} times slower (both the quick and the slow heal). */
@Mixin(FoodData.class)
abstract class FoodDataShellMixin {
	@ModifyConstant(method = "tick", constant = @Constant(intValue = 10))
	private int jaymoskingdoms$shellQuickHeal(int ticks, ServerPlayer player) {
		return ShellHiding.hiding(player) ? ticks * ShellHiding.HEAL_SLOWER : ticks;
	}

	@ModifyConstant(method = "tick", constant = @Constant(intValue = 80, ordinal = 0))
	private int jaymoskingdoms$shellSlowHeal(int ticks, ServerPlayer player) {
		return ShellHiding.hiding(player) ? ticks * ShellHiding.HEAL_SLOWER : ticks;
	}
}
