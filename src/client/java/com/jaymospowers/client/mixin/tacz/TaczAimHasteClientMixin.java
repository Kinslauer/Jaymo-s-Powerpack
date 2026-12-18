package com.jaymospowers.client.mixin.tacz;

import com.jaymospowers.armory.TaczReloadPace;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A Gunslinger's gun just drawn comes up to the eye quicker ({@link TaczReloadPace#aimTime}) on your own screen too. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.gameplay.LocalPlayerAim", remap = false)
abstract class TaczAimHasteClientMixin {
	@Shadow(remap = false)
	@Final
	private LocalPlayer player;

	@ModifyExpressionValue(method = "getAlphaProgress", require = 0,
		at = @At(value = "INVOKE", target = "Lcom/tacz/guns/resource/pojo/data/gun/GunData;getAimTime()F"))
	private float jaymospowers$haste(float time) {
		return TaczReloadPace.aimTime(this.player.getMainHandItem(), time);
	}
}
