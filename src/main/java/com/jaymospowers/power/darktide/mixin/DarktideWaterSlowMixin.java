package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideMaelstrom;
import com.jaymospowers.power.darktide.DarktideWater;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Maelstrom's water drags at whoever it was called on: they swim at a crawl. Known by the slowness it lays on them, which their own
 * game sees too, so a player's swim and the server's agree.
 */
@Mixin(LivingEntity.class)
abstract class DarktideWaterSlowMixin {
	@Inject(method = "travelInWater", at = @At("TAIL"))
	private void jaymospowers$domeDrag(Vec3 input, double gravity, boolean falling, double y, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self.hasEffect(MobEffects.SLOWNESS) && DarktideWater.under(self)) {
			self.setDeltaMovement(self.getDeltaMovement().multiply(DarktideMaelstrom.DRAG, 1.0, DarktideMaelstrom.DRAG));
		}
	}
}
