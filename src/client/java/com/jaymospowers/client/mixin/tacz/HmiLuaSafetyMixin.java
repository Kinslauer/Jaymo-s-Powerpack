package com.jaymospowers.client.mixin.tacz;

import com.bawnorton.mixinsquared.TargetHandler;
import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guns work beside Hold My Items. Both it and TaCZ run Lua scripts on the one Lua engine the game loads, and Hold My Items'
 * safety check (its {@code safety.JavaMethodMixin}) makes every Java method a script calls answer nil unless Hold My Items
 * marked it safe. It sees TaCZ's scripts too: their first question about a gun in hand, how much ammo it has, came back nil
 * and crashed the game. TaCZ's own methods, which only its gun scripts are ever handed, now skip that check; everything
 * else, so Hold My Items' own scripts, is checked as before. Skipped when either mod isn't there.
 */
@Pseudo
@Mixin(targets = "org.luaj.vm2.lib.jse.JavaMethod", remap = false, priority = 1500)
abstract class HmiLuaSafetyMixin {
	@Shadow(remap = false)
	@Final
	Method method;

	@TargetHandler(mixin = "com.holdmylua.source.mixin.safety.JavaMethodMixin", name = "isSafe")
	@Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$gunScriptsToo(CallbackInfo ci) {
		if (this.method.getDeclaringClass().getName().startsWith("com.tacz.")) {
			ci.cancel();
		}
	}
}
