package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.FightStances;
import com.jaymoskingdoms.NpcStamina;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After each step of an NPC's AI, its sprint and its stamina ({@link NpcStamina}) and its fighting stance ({@link FightStances}): only mobs whose AI runs, so only near players. */
@Mixin(Mob.class)
abstract class NpcStaminaMixin {
	@Inject(method = "serverAiStep", at = @At("TAIL"))
	private void jaymoskingdoms$stamina(CallbackInfo ci) {
		NpcStamina.aiStep((Mob) (Object) this);
		FightStances.aiStep((Mob) (Object) this);
	}
}
