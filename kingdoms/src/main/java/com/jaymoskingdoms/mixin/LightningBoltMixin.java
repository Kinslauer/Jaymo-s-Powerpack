package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.disasters.Storms;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.7.120) A storm cell's bolts ({@link Storms#BOLT_TAG}) light a fire only now and then ({@link
 * Storms#STRIKE_FIRE_CHANCE}), and then only where they struck: vanilla lights it and up to four around it, and again on
 * each after-flash. Other lightning (vanilla's, tridents, powers) is left alone.
 */
@Mixin(LightningBolt.class)
abstract class LightningBoltMixin {
	@Shadow
	private boolean visualOnly;

	@Shadow
	private BlockPos getStrikePosition() {
		throw new AssertionError();
	}

	/** The strike itself (once, as it powers a rod; never the after-flashes): a natural tree struck comes down burning ({@code TreeStrikes}). */
	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LightningBolt;powerLightningRod()V"))
	private void jaymoskingdoms$fellTree(CallbackInfo ci) {
		LightningBolt bolt = (LightningBolt)(Object)this;
		if (!this.visualOnly && bolt.level() instanceof ServerLevel level) {
			com.jaymoskingdoms.world.woodland.TreeStrikes.struck(level, this.getStrikePosition());
		}
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LightningBolt;spawnFire(I)V"))
	private void jaymoskingdoms$stormFire(LightningBolt bolt, int additionalSources, Operation<Void> original) {
		if (!bolt.entityTags().contains(Storms.BOLT_TAG)) {
			original.call(bolt, additionalSources);
		} else if (additionalSources > 0 && bolt.getRandom().nextFloat() < Storms.STRIKE_FIRE_CHANCE) {
			// the first strike (Normal and Hard only, as vanilla), never the after-flashes
			original.call(bolt, 0);
		}
	}
}
