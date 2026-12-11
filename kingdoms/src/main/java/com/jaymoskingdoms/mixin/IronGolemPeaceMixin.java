package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Golemworks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A village's iron golem never turns on the town's own people ({@link Golemworks#atPeace}), not even on a guard whose stray
 * blow landed on it: set on that guard, it was taken by every guard for a foe, and they fought on. Only the vanilla kind:
 * the clockwork golems, earth golems and goblin robots built on it keep their own rules.
 */
@Mixin(IronGolem.class)
abstract class IronGolemPeaceMixin {
	@Inject(method = "canAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$atPeace(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
		IronGolem self = (IronGolem) (Object) this;
		if (self.getType() == EntityTypes.IRON_GOLEM && Golemworks.townsOwn(target)) {
			cir.setReturnValue(false);
		}
	}
}
