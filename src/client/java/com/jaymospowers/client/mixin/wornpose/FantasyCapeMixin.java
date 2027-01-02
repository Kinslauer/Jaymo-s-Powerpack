package com.jaymospowers.client.mixin.wornpose;

import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Fantasy Armor cape hangs on the chest plate and goes where that goes; the mod moves it by the body's own shift once more. That shift is
 * next to nothing in a plain walk, but with the poses of the body in it ({@code GeoArmorPoseMixin}) the cape stood pixels off the back, or in
 * the plates and the helmet. It stays on the plate; how it swings is the mod's own.
 */
@Pseudo
@Mixin(targets = "net.kenddie.fantasyarmor.client.render.FAArmorRenderer", remap = false)
abstract class FantasyCapeMixin {
	@Inject(method = "adjustModelBonesForRender(Lcom/geckolib/renderer/base/RenderPassInfo;Lcom/geckolib/renderer/base/BoneSnapshots;)V", at = @At("TAIL"), require = 0)
	private void jaymospowers$onThePlate(RenderPassInfo<?> pass, BoneSnapshots bones, CallbackInfo ci) {
		bones.ifPresent("armorCape", cape -> cape.setTranslation(0.0F, 0.0F, 0.0F));
	}
}
