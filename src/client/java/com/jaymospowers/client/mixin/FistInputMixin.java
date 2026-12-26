package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.SwingClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A bare hand's click in combat mode is a punch of the new fight's ({@link SwingClient#punch}), but only once nothing else
 * has taken it: a power's own bare-handed click (Kindle's hold, the Great Ape's, a thrown seed's, a swarm's) comes first, so
 * this waits behind the default priority where a weapon's swing ({@link SwingInputMixin}) goes ahead of it.
 */
@Mixin(value = Minecraft.class, priority = 1100)
abstract class FistInputMixin {
	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$punch(CallbackInfoReturnable<Boolean> cir) {
		if (SwingClient.punch((Minecraft) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
