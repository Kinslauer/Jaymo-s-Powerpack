package com.jaymoskitchen.mixin;

import com.jaymoskitchen.ragdoll.BodyBlocks;
import com.jaymoskitchen.ragdoll.BodyWalker;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

/**
 * Dead bodies block the living ({@link BodyBlocks}): their points are solid to a walker's move, a heap or a big body
 * can't be stepped up (only jumped or vaulted), and a walker standing on a body goes slowly.
 */
@Mixin(Entity.class)
abstract class EntityBodyBlockMixin implements BodyWalker {
	@Unique
	private float jaymoskitchen$stepCap = Float.NaN;
	@Unique
	private int jaymoskitchen$onBodyAt = Integer.MIN_VALUE / 2;

	@WrapOperation(method = "collide", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private List<VoxelShape> jaymoskitchen$bodies(Level level, Entity entity, AABB area, Operation<List<VoxelShape>> original) {
		return BodyBlocks.collisions((Entity) (Object) this, area, original.call(level, entity, area));
	}

	/** The step up, after the bodies in the way are known: no higher than a heap's or a big body's top. */
	@WrapOperation(method = "collide",
		slice = @Slice(from = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;")),
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;maxUpStep()F"))
	private float jaymoskitchen$stepOverBodies(Entity entity, Operation<Float> original) {
		float step = original.call(entity);
		float cap = this.jaymoskitchen$stepCap;
		return Float.isNaN(cap) ? step : Math.min(step, cap);
	}

	@WrapOperation(method = "move", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getBlockSpeedFactor()F"))
	private float jaymoskitchen$slowOverBodies(Entity entity, Operation<Float> original) {
		return BodyBlocks.speedFactor(entity, original.call(entity));
	}

	@Override
	public float jaymoskitchen$stepCap() {
		return this.jaymoskitchen$stepCap;
	}

	@Override
	public void jaymoskitchen$setStepCap(float cap) {
		this.jaymoskitchen$stepCap = cap;
	}

	@Override
	public int jaymoskitchen$onBodyAt() {
		return this.jaymoskitchen$onBodyAt;
	}

	@Override
	public void jaymoskitchen$setOnBodyAt(int tick) {
		this.jaymoskitchen$onBodyAt = tick;
	}
}
