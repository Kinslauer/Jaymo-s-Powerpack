package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.Sorties;
import java.util.List;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.brain.tasks.ArcherMovementTask;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An archer closing on a far foe goes as its band does ({@link Sorties#approach}). */
@Mixin(ArcherMovementTask.class)
abstract class McaArcherSortieMixin {
	@Inject(method = "publishApproach", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$band(VillagerEntityMCA villager, LivingEntity foe, List<? extends LivingEntity> threats, CallbackInfo ci) {
		if (Sorties.approach(villager)) {
			ci.cancel();
		}
	}
}
