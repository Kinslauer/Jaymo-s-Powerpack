package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczOneHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * TaCZ draws a gun in the off hand stowed on the body; the second pistol of a brace is held out in its hand instead
 * ({@link TaczTwinPistolHandMixin}), so it isn't drawn twice. While the other's being reloaded it is stowed, its hand at the ramrod.
 */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.renderer.other.HumanoidOffhandRender", remap = false)
abstract class TaczOffhandPistolMixin {
	@Inject(method = "renderOffhandGun", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private static void jaymospowers$braceInHand(LivingEntity entity, com.mojang.blaze3d.vertex.PoseStack pose,
		@org.spongepowered.asm.mixin.injection.Coerce Object buffers, int light, CallbackInfo ci) {
		if (TaczOneHand.brace(entity.getMainHandItem(), entity.getOffhandItem()) && !TaczOneHand.reloading(entity)) {
			ci.cancel();
		}
	}
}
