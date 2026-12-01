package com.jaymospowers.mixin;

import com.jaymospowers.aether.halcyon.HalcyonDeck;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Halcyon's back is solid: her deck's boxes join the entity collisions anything moving near her checks against. */
@Mixin(Entity.class)
public abstract class HalcyonDeckMixin {
	@ModifyExpressionValue(method = "collide",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private List<VoxelShape> jaymospowers$halcyonDeck(List<VoxelShape> original, Vec3 movement) {
		Entity self = (Entity) (Object) this;
		AABB area = self.getBoundingBox().expandTowards(movement).expandTowards(0.0, self.maxUpStep(), 0.0).inflate(0.5);
		return HalcyonDeck.addShapes(self, self.level(), area, original);
	}
}
