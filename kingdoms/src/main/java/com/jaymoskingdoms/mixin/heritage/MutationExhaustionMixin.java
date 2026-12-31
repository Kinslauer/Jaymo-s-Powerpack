package com.jaymoskingdoms.mixin.heritage;

import com.jaymoskingdoms.world.hunters.MutationGifts;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A hollow body is slow to hunger ({@link MutationGifts#exhaustion}). */
@Mixin(Player.class)
abstract class MutationExhaustionMixin {
	@ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$hollowHunger(float exhaustion) {
		return exhaustion * MutationGifts.exhaustion((Player) (Object) this);
	}
}
