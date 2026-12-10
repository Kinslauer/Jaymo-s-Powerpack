package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.CombatModeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The held launcher's Jump (Andy, 2026-11-29: "holding jump and the click hold"): while Jump and the attack key are both
 * held on the ground in combat mode ({@link CombatModeClient#launcherHold}), the jump is left out of the movement keys,
 * so you stay on your feet in the string and the held blow goes up as the launcher.
 */
@Mixin(KeyboardInput.class)
abstract class CombatLauncherInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$launcherHold(CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!this.keyPresses.jump() || minecraft.player == null || !CombatModeClient.launcherHold(minecraft.player)) {
			return;
		}
		Input k = this.keyPresses;
		this.keyPresses = new Input(k.forward(), k.backward(), k.left(), k.right(), false, k.shift(), k.sprint());
	}
}
