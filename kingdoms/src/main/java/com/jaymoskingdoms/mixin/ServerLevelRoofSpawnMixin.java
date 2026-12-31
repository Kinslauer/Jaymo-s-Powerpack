package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.OffRoofs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Nobody spawns on a roof ({@link OffRoofs#placed}): every new walker added to the world, by anything that spawns it, is put
 * on the ground near by if it was put on a roof. Entities loaded with their chunk don't come through here.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelRoofSpawnMixin {
	@Inject(method = "addFreshEntity", at = @At("HEAD"))
	private void jaymoskingdoms$offRoofs(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		OffRoofs.placed((ServerLevel) (Object) this, entity);
	}
}
