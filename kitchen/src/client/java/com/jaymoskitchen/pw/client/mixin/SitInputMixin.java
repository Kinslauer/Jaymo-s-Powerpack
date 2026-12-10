package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.core.Meditate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sat down ({@link com.jaymoskitchen.pw.core.Sitting}), the walking keys do nothing till Sneak or Jump gets you up, as in
 * Jaymo's Powers (Andy: "sitting should stop you from moving so you can ride other physics objects").
 */
@Mixin(KeyboardInput.class)
abstract class SitInputMixin extends ClientInput {
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$sat(CallbackInfo ci) {
		var player = Minecraft.getInstance().player;
		Meditate.State state = player == null ? null : Meditate.of(player);
		if (state != null && state.kind() == Meditate.MEDITATING) {
			Input k = this.keyPresses;
			this.keyPresses = new Input(false, false, false, false, k.jump(), k.shift(), false);
			this.moveVector = Vec2.ZERO;
		}
	}
}
