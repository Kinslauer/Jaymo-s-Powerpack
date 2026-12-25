package com.jaymospowers.mixin;

import com.jaymospowers.core.wounds.BrittleArrows;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Right after an arrow has hurt a player and stuck in them, notes whether it's one that always snaps ({@link BrittleArrows}). */
@Mixin(AbstractArrow.class)
abstract class BrittleArrowMixin {
	@Inject(method = "onHitEntity", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/projectile/arrow/AbstractArrow;doPostHurtEffects(Lnet/minecraft/world/entity/LivingEntity;)V"))
	private void jaymospowers$stuckInPlayer(EntityHitResult hit, CallbackInfo ci) {
		AbstractArrow self = (AbstractArrow) (Object) this;
		// (one that goes on through doesn't stay in)
		if (hit.getEntity() instanceof Player player && !self.level().isClientSide() && self.getPierceLevel() <= 0) {
			BrittleArrows.wentIn(player, self);
		}
	}
}
