package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.BallRules;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
	@Shadow
	protected abstract double getEffectiveGravity();

	@Shadow
	protected abstract float getAirDrag();

	/**
	 * The ball bounces its own way: off the ground (a share of the fall comes back up, and more if you hold
	 * jump as it lands), off walls and ceilings when it hits them hard, and not at all while you hold crouch.
	 * Gentle bumps just stop it, so it doesn't shake against a wall you're rolling into.
	 */
	@Inject(method = "restituteMovementAfterCollisions", at = @At("HEAD"), cancellable = true)
	private void nanotech$ballBounce(
		final BlockState effectState, final boolean xCollision, final boolean zCollision, final Vec3 movement, final CallbackInfo ci
	) {
		if (!((Object) this instanceof Player player)) {
			return;
		}
		if (!BallRules.rolling(player)) {
			// Rubber-folk holding jump as they land bounce back up, higher each time (RubberRules)
			if (player.verticalCollisionBelow && com.jaymospowers.power.nanite.form.RubberRules.bouncing(player)) {
				final Vec3 before = player.getDeltaMovement();
				if (-before.y > com.jaymospowers.power.nanite.form.RubberRules.BOUNCE_MIN && !effectState.is(BlockTags.SUPPRESSES_BOUNCE)) {
					ci.cancel();
					final double portion = Math.abs(before.y) > 1.0E-7 ? movement.y / before.y : 0.0;
					final double gravityBack = portion * this.getEffectiveGravity();
					final double drag = Mth.lerp(portion, 1.0, this.getAirDrag());
					// (all of the fall's speed comes back, and the pump on top: each bounce higher, up to the top)
					final double up = Math.min(com.jaymospowers.power.nanite.form.RubberRules.PUMP_TOP,
						(gravityBack - before.y) * drag + com.jaymospowers.power.nanite.form.RubberRules.PUMP);
					player.setDeltaMovement(before.x, up, before.z);
					player.syncPosition = true;
					player.resetFallDistance();
					player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.SLIME_BLOCK_FALL,
						net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.2F, false);
				}
			}
			return;
		}
		ci.cancel();
		final Vec3 before = player.getDeltaMovement();
		final boolean brake = player.isSuppressingBounce();
		double vx = before.x;
		double vy = before.y;
		double vz = before.z;
		double wall = 0.0;
		if (xCollision) {
			if (!brake && Math.abs(before.x) > BallRules.WALL_MIN) {
				vx = -before.x * BallRules.WALL_BOUNCE;
				wall = Math.max(wall, Math.abs(before.x));
			} else {
				vx = 0.0;
			}
		}
		if (zCollision) {
			if (!brake && Math.abs(before.z) > BallRules.WALL_MIN) {
				vz = -before.z * BallRules.WALL_BOUNCE;
				wall = Math.max(wall, Math.abs(before.z));
			} else {
				vz = 0.0;
			}
		}
		double ground = 0.0;
		if (player.verticalCollision) {
			double restitution = 0.0;
			if (player.verticalCollisionBelow) {
				if (!brake && -before.y > BallRules.BOUNCE_MIN && !effectState.is(BlockTags.SUPPRESSES_BOUNCE)) {
					restitution = Math.max(BallRules.BOUNCE, effectState.getBlock().getBounceRestitution());
				}
			} else if (!brake && before.y > BallRules.BOUNCE_MIN) {
				restitution = BallRules.CEILING_BOUNCE;
			}
			if (restitution > 0.0) {
				// the same sums the game uses for slime blocks: count the part of the tick spent before the hit
				final double portion = Math.abs(before.y) > 1.0E-7 ? movement.y / before.y : 0.0;
				final double gravityBack = portion * this.getEffectiveGravity();
				final double drag = Mth.lerp(portion, 1.0, this.getAirDrag());
				vy = (gravityBack - before.y) * drag * restitution;
				if (player.verticalCollisionBelow) {
					ground = -before.y;
					if (BallRules.pumping(player)) {
						// pushing off as it lands: all of the speed comes back, and more (up to the top bounce)
						vy = Math.min(BallRules.PUMP_TOP, Math.max(vy, (gravityBack - before.y) * drag) + BallRules.PUMP);
					}
				}
			} else {
				vy = 0.0;
			}
		}
		player.setDeltaMovement(vx, vy, vz);
		if (ground > 0.0 || wall > 0.0) {
			player.syncPosition = true;
			BallRules.bounced(player, ground, wall);
		}
	}

	/** A rolling ball doesn't make footsteps (it has its own rolling sound). */
	@Inject(method = {"playCombinationStepSounds", "playMuffledStepSound"}, at = @At("HEAD"), cancellable = true)
	private void nanotech$ballNoSteps(final CallbackInfo ci) {
		if ((Object) this instanceof Player player && BallRules.rolling(player)) {
			ci.cancel();
		}
	}

	/**
	 * The crosshair skips a block your head is inside while you slip through it (leaves, bars, a fence): otherwise, in
	 * a tree, the leaves around your head would be all you could aim at, and you couldn't use anything on anything else.
	 */
	@com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "pick(DFZ)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"))
	private net.minecraft.world.phys.HitResult nanotech$aimPastSlip(final net.minecraft.world.phys.HitResult original, final double distance,
		final float partialTick, final boolean fluids) {
		if (!((Object) this instanceof Player player) || !(original instanceof net.minecraft.world.phys.BlockHitResult block)
			|| block.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return original;
		}
		final Vec3 eye = player.getEyePosition(partialTick);
		final net.minecraft.core.BlockPos head = net.minecraft.core.BlockPos.containing(eye);
		if (!block.getBlockPos().equals(head) || !player.level().getBlockState(head).is(com.jaymospowers.power.nanite.form.SlipRules.THROUGH)) {
			return original;
		}
		return com.jaymospowers.power.nanite.seed.SeedRules.aim(player.level(), player, eye, eye.add(player.getViewVector(partialTick).scale(distance)),
			fluids ? net.minecraft.world.level.ClipContext.Fluid.ANY : net.minecraft.world.level.ClipContext.Fluid.NONE);
	}
}
