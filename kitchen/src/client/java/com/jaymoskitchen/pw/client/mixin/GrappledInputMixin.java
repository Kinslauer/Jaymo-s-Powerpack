package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.GrappleClient;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Held in a player's grapple (combat.Seize): no movement key answers until you break out (mashing Sneak) or are let go. */
@Mixin(KeyboardInput.class)
abstract class GrappledInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$grappled(CallbackInfo ci) {
		if (GrappleClient.pinned()) {
			this.keyPresses = Input.EMPTY;
			this.moveVector = Vec2.ZERO;
		}
	}
}
