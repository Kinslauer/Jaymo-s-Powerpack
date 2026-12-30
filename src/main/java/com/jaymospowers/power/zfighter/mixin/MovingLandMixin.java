package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.farshore.land.LandHand;
import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Land that moves ({@link LandPiece}, {@link LandHand}) is solid, and takes what stands on it along. With none about, each costs a look at an empty list. */
@Mixin(Entity.class)
abstract class MovingLandMixin {
	@Inject(method = "baseTick", at = @At("HEAD"))
	private void jaymospowers$landCarries(CallbackInfo ci) {
		LandPiece.carry((Entity) (Object) this);
		LandHand.pushes((Entity) (Object) this);
	}

	@ModifyExpressionValue(method = "collide",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private List<VoxelShape> jaymospowers$landIsSolid(List<VoxelShape> found, Vec3 movement) {
		Entity self = (Entity) (Object) this;
		AABB area = self.getBoundingBox().expandTowards(movement).expandTowards(0.0, self.maxUpStep(), 0.0).inflate(0.1);
		return LandHand.solid(self, area, LandPiece.solid(self, area, found));
	}
}
