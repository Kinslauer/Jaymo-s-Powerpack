package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.incursion.FallingSky;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The sky of the world an incursion is falling on goes red as it closes in ({@link FallingSky}). */
@Mixin(EnvironmentAttributeSystem.Builder.class)
abstract class ZFighterFallingSkyMixin {
	@Inject(method = "addDefaultLayers", at = @At("RETURN"))
	private void jaymospowers$fallingSky(Level level, CallbackInfoReturnable<EnvironmentAttributeSystem.Builder> cir) {
		FallingSky.addLayers((EnvironmentAttributeSystem.Builder) (Object) this, level);
	}
}
