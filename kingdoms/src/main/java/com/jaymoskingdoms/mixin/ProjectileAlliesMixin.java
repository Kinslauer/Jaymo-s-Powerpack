package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.tactics.Formations;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A soldier's shot passes over their own side: the archers behind a shield wall don't hit its front rank ({@link Formations#spares});
 * a camp's hired bowmen don't hit its own people, nor they them ({@code CampBeasts.spares}); a town's guards' shots pass over its
 * golems ({@code Golemworks.atPeace}).
 */
@Mixin(Projectile.class)
abstract class ProjectileAlliesMixin {
	@Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$overTheWall(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		Projectile self = (Projectile) (Object) this;
		if (!self.level().isClientSide()) {
			// (field battles) a battle's volleys pass over the shooters' own host, but for the odd one that falls short among them
			Boolean field = com.jaymoskingdoms.FieldBattles.shot(self, entity);
			if (field != null) {
				if (!field) {
					cir.setReturnValue(false);
				}
				return;
			}
		}
		if (!self.level().isClientSide() && (Formations.spares(self.getOwner(), entity) || com.jaymoskingdoms.CampBeasts.spares(self.getOwner(), entity)
			|| com.jaymoskingdoms.Golemworks.atPeace(self.getOwner(), entity))) {
			cir.setReturnValue(false);
		}
	}
}
