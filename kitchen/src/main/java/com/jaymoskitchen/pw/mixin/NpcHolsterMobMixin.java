package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.CombatStance;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An armed mob draws its weapon when it has someone to fight, holsters it once calm ({@link NpcHolster}), and syncs its fighting stance ({@link CombatStance}). */
@Mixin(Mob.class)
abstract class NpcHolsterMobMixin {
	@Inject(method = "aiStep", at = @At("TAIL"))
	private void jaymoskitchen$holster(CallbackInfo ci) {
		Mob mob = (Mob) (Object) this;
		CombatStance.tick(mob);
	}
}
