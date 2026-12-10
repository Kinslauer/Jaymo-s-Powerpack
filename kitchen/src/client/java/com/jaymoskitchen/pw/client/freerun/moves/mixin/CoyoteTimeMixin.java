package com.jaymoskitchen.pw.client.freerun.moves.mixin;

import com.jaymoskitchen.pw.client.freerun.moves.CoyoteTimeClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Coyote time ({@link com.jaymoskitchen.pw.freerun.moves.CoyoteTime}): your own body, just off an edge, takes a fresh Jump as if
 * still on it. Asked just before the game's own jump check, which only jumps on the ground. And jump buffering
 * ({@link com.jaymoskitchen.pw.client.freerun.moves.JumpBufferClient}): a tap just before landing jumps as you land.
 */
@Mixin(LivingEntity.class)
abstract class CoyoteTimeMixin {
	@Shadow
	protected boolean jumping;
	@Shadow
	private int noJumpDelay;

	@Inject(method = "jumpFromGround", at = @At("HEAD"))
	private void jaymoskitchen$jumped(CallbackInfo ci) {
		if ((Object)this instanceof LocalPlayer) {
			CoyoteTimeClient.jumped();
		}
	}

	@Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;isAffectedByFluids()Z"))
	private void jaymoskitchen$lateJump(CallbackInfo ci) {
		if ((Object)this instanceof LocalPlayer player && CoyoteTimeClient.lateJump(player, this.jumping) && this.noJumpDelay == 0) {
			player.jumpFromGround();
			this.noJumpDelay = 10;
			CoyoteTimeClient.took(player);
		}
	}

	/**
	 * Jump buffering: a tap of Jump let go just before landing still jumps as the feet touch down (JumpBufferClient).
	 * Asked at the top of the body's tick, since the game's own jump check below is only reached with Jump held.
	 */
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void jaymoskitchen$bufferedJump(CallbackInfo ci) {
		if ((Object)this instanceof LocalPlayer player && com.jaymoskitchen.pw.client.freerun.moves.JumpBufferClient.landJump(player, this.jumping)
			&& this.noJumpDelay == 0) {
			player.jumpFromGround();
			this.noJumpDelay = 10;
		}
	}
}
