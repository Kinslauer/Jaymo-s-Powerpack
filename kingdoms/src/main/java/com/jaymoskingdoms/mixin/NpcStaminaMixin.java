package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.tactics.FightStances;
import com.jaymoskingdoms.fight.tactics.NpcStamina;
import com.jaymoskingdoms.Pondering;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After each step of an NPC's AI, its sprint and its stamina ({@link NpcStamina}), its fighting stance ({@link FightStances}), its footwork ({@code Duellists}), its pondering ({@link Pondering}) and its build ({@code StrongBodies}): only mobs whose AI runs, so only near players. */
@Mixin(Mob.class)
abstract class NpcStaminaMixin {
	@Inject(method = "serverAiStep", at = @At("TAIL"))
	private void jaymoskingdoms$stamina(CallbackInfo ci) {
		NpcStamina.aiStep((Mob) (Object) this);
		FightStances.aiStep((Mob) (Object) this);
		com.jaymoskingdoms.bosses.Duellists.aiStep((Mob) (Object) this);
		Pondering.aiStep((Mob) (Object) this);
		// its build: taller and broader with its Might
		com.jaymoskingdoms.player.skills.StrongBodies.aiStep((Mob) (Object) this);
	}
}
