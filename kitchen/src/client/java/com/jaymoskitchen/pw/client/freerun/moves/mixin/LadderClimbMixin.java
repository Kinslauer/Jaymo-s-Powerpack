package com.jaymoskitchen.pw.client.freerun.moves.mixin;

import com.jaymoskitchen.pw.client.freerun.moves.LadderMoves;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ladders, vines, scaffolding and ropes, on vanilla's own climbing ({@link LadderMoves}). Ported in shape from Better
 * Climbing (CC0, Artemis): sideways at walking pace, no bump from brushing a ladder, and Jump from the foot of one is a real
 * jump; the climb's pace is ours (vanilla, Sneak slower, Sprint faster, eased). Every hook reads the local player only, so
 * mobs and other players climb as they always did.
 */
@Mixin(LivingEntity.class)
abstract class LadderClimbMixin {
	/** Vanilla clamps sideways speed on a climbable to 0.15 (a crawl): not any more, unless sneaking in the air. */
	@WrapOperation(method = "handleOnClimbable(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(DDD)D"))
	private double jaymoskitchen$walkingPace(double value, double min, double max, Operation<Double> original) {
		if ((Object)this instanceof LocalPlayer player && LadderMoves.walksFree(player)) {
			return value;
		}
		return original.call(value, min, max);
	}

	/** The fastest it may slide down: vanilla's, or quicker with Sprint held (Sneak still holds you, vanilla checks that after). */
	@WrapOperation(method = "handleOnClimbable(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
		at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D"))
	private double jaymoskitchen$slide(double y, double vanillaMin, Operation<Double> original) {
		if ((Object)this instanceof LocalPlayer player) {
			return original.call(y, LadderMoves.slideSpeed(player, vanillaMin));
		}
		return original.call(y, vanillaMin);
	}

	/** Walking into a climbable climbs it; only brushing it with no move key held doesn't (the bump into a ladder shaft). */
	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;",
		at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;horizontalCollision:Z", opcode = Opcodes.GETFIELD))
	private boolean jaymoskitchen$meantToClimb(LivingEntity entity, Operation<Boolean> original) {
		if (entity instanceof LocalPlayer player) {
			return original.call(entity) && LadderMoves.moving(player);
		}
		return original.call(entity);
	}

	/**
	 * Vanilla sets the climb speed (0.2) over whatever the body was doing when Jump is held or you press into the wall:
	 * our pace instead ({@link LadderMoves#climbSpeed}), and a jump from the foot of a ladder keeps its rise if it's faster.
	 */
	@ModifyArg(method = "handleRelativeFrictionAndCalculateMovement(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;<init>(DDD)V"), index = 1)
	private double jaymoskitchen$climb(double climb) {
		return (Object)this instanceof LocalPlayer player ? Math.max(player.getDeltaMovement().y, LadderMoves.climbSpeed(player, climb)) : climb;
	}

	/** Off every climbable, the next climb starts again at vanilla's pace. */
	@Inject(method = "handleRelativeFrictionAndCalculateMovement(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;",
		at = @At("RETURN"))
	private void jaymoskitchen$offClimb(Vec3 input, float friction, CallbackInfoReturnable<Vec3> cir) {
		if ((Object)this instanceof LocalPlayer player && !player.onClimbable()) {
			LadderMoves.offClimbable();
		}
	}
}
