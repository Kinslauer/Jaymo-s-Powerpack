package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.pod.ShipView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Flying a ship: seen from behind, the view hangs well back of it ({@link ShipView}). */
@Mixin(Camera.class)
abstract class ZFighterShipCameraMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void jaymospowers$shipView(float partialTicks, CallbackInfo ci) {
		Vec3 view = ShipView.position(this.minecraft, partialTicks);
		if (view != null) {
			this.setPosition(view);
		}
	}
}
