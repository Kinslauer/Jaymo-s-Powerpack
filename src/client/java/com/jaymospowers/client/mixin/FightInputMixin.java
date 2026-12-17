package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.FightingClient;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Combat mode's hold on the body ({@code FightingClient}), as it always had: stunned, no movement key answers; with bare
 * fists up you walk at {@link #BLOCKING} and can't jump; held to a blow or a dash you walk at {@link #LOCKED} and don't sprint
 * (an S blow, steered by the back key, you walk on through at full pace). After a sprint attack the sprint key starts no
 * sprint till it's pressed afresh ({@code combat.SprintAttacks}).
 */
@Mixin(KeyboardInput.class)
abstract class FightInputMixin extends ClientInput {
	/** Walking speed with bare fists up, and held to a blow or dash (shares of the full). */
	private static final float BLOCKING = 0.35F, LOCKED = 0.3F;

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymospowers$fightHold(CallbackInfo ci) {
		if (FightingClient.sprintHeldOff()) {
			Input in = this.keyPresses;
			this.keyPresses = new Input(in.forward(), in.backward(), in.left(), in.right(), in.jump(), in.shift(), false);
		}
		if (!FightingClient.active()) {
			return;
		}
		if (FightingClient.stunned()) {
			this.keyPresses = Input.EMPTY;
			this.moveVector = Vec2.ZERO;
			return;
		}
		boolean blocking = FightingClient.blocking();
		if (blocking || FightingClient.locked()) {
			// (an S blow is walked on through at full pace: only the sprint is held)
			if (blocking || !FightingClient.walksOn()) {
				this.moveVector = this.moveVector.scale(blocking ? BLOCKING : LOCKED);
			}
			Input in = this.keyPresses;
			this.keyPresses = new Input(in.forward(), in.backward(), in.left(), in.right(), !blocking && in.jump(), in.shift(), false);
		}
	}
}
