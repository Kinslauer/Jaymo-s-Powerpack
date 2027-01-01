package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.client.armory.TaczOneHand;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** TaCZ draws nothing for a gun in a left hand seen from outside: a brace's second pistol is drawn as a right hand's is. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.renderer.item.GunItemRendererWrapper", remap = false)
abstract class TaczTwinLeftGunMixin {
	@ModifyVariable(method = "renderByItem", at = @At("HEAD"), argsOnly = true, require = 0, remap = false)
	private ItemDisplayContext jaymospowers$leftToo(ItemDisplayContext context) {
		return TaczOneHand.drawingLeft && context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : context;
	}
}
