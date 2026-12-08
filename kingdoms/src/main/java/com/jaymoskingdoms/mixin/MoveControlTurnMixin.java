package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Pondering;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A calm person turns their body at most {@link Pondering#TURN} degrees a tick on a walk, not the game's 90: no snapping round. */
@Mixin(MoveControl.class)
abstract class MoveControlTurnMixin {
	@Shadow
	@Final
	protected Mob mob;

	@ModifyArg(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/control/MoveControl;rotlerp(FFF)F"), index = 2)
	private float jaymoskingdoms$turn(float most) {
		return Pondering.turn(this.mob, most);
	}
}
