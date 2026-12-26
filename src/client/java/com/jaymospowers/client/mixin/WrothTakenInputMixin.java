package com.jaymospowers.client.mixin;

import com.jaymospowers.client.power.zfighter.wroth.WrothTakenClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Vile soul's urge has their legs: it walks them, whatever they press ({@link WrothTakenClient}). */
@Mixin(KeyboardInput.class)
abstract class WrothTakenInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymospowers$taken(CallbackInfo ci) {
		if (WrothTakenClient.has() && Minecraft.getInstance().player != null) {
			this.keyPresses = WrothTakenClient.keys(Minecraft.getInstance().player);
			this.moveVector = this.keyPresses.forward() ? new Vec2(0.0F, 1.0F) : Vec2.ZERO;
		}
	}
}
