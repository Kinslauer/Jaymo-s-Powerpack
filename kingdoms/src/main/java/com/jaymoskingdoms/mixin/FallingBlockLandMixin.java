package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.blasts.FallSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A falling block that lands strikes with its material's sound, by how fast it came down and how far it fell
 * ({@link FallSounds#landed}). Vanilla's lands silent. Its speed is taken as each tick starts (landing zeroes it), and
 * the highest it has been is kept for how far it fell. It has landed when the tick that ends with it gone ends with it
 * on the ground.
 */
@Mixin(FallingBlockEntity.class)
abstract class FallingBlockLandMixin {
	@Unique
	private double jaymoskingdoms$speed;
	@Unique
	private double jaymoskingdoms$top = Double.NEGATIVE_INFINITY;
	@Unique
	private boolean jaymoskingdoms$alive;

	@Inject(method = "tick", at = @At("HEAD"))
	private void jaymoskingdoms$before(CallbackInfo ci) {
		FallingBlockEntity self = (FallingBlockEntity)(Object)this;
		this.jaymoskingdoms$alive = !self.isRemoved();
		this.jaymoskingdoms$speed = self.getDeltaMovement().length();
		this.jaymoskingdoms$top = Math.max(this.jaymoskingdoms$top, self.getY());
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void jaymoskingdoms$landed(CallbackInfo ci) {
		FallingBlockEntity self = (FallingBlockEntity)(Object)this;
		if (this.jaymoskingdoms$alive && self.isRemoved() && self.onGround() && self.level() instanceof ServerLevel level) {
			FallSounds.landed(level, self.position(), self.getBlockState(), this.jaymoskingdoms$speed,
				this.jaymoskingdoms$top - self.getY(), self.isOnFire());
		}
	}
}
