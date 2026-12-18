package com.jaymoskingdoms.client.mixin.holddroptothrow;

import com.jaymoskingdoms.client.LeanClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hold Drop to Throw KKP (optional, shipped unchanged) reads the drop key itself every tick: held, it winds up a throw of what
 * you hold. While Q is the lean's ({@link LeanClient#ownsKeys}: Shift held sneaking, or a bow, crossbow, gun or javelin readied)
 * it hears neither the key held nor its presses, so leaning never winds up a throw of the weapon in your hands (Andy, 2026-12-18:
 * "pressing q or e should only lean, not drop weapon"). The use and attack keys it reads are left alone.
 */
@Pseudo
@Mixin(targets = "dev.kkp.holddrop.mc.ClientThrow", remap = false)
abstract class HoldDropLeanMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"), require = 0)
	private static boolean jaymoskingdoms$leanHoldsQ(KeyMapping key, Operation<Boolean> original) {
		return !lean(key) && original.call(key);
	}

	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"), require = 0)
	private static boolean jaymoskingdoms$leanTakesQ(KeyMapping key, Operation<Boolean> original) {
		// (the press is used up either way, so it isn't heard once the lean lets go)
		boolean clicked = original.call(key);
		return clicked && !lean(key);
	}

	private static boolean lean(KeyMapping key) {
		Minecraft minecraft = Minecraft.getInstance();
		return key != minecraft.options.keyUse && key != minecraft.options.keyAttack && LeanClient.ownsKeys();
	}
}
