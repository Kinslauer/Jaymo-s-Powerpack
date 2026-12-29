package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.web.reef.ReefSky;
import com.jaymospowers.power.zfighter.farshore.ShoreSky;
import com.jaymospowers.power.zfighter.incursion.FallingSky;
import com.jaymospowers.power.zfighter.pangaea.PangaeaSky;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The sky of the world an incursion is falling on goes red as it closes in ({@link FallingSky}), and each piece of the joined land has its own ({@link PangaeaSky}), as the Far Shore's worlds have their light ({@link ShoreSky}) and the Black Reef its beat ({@link ReefSky}). */
@Mixin(EnvironmentAttributeSystem.Builder.class)
abstract class ZFighterFallingSkyMixin {
	@Inject(method = "addDefaultLayers", at = @At("RETURN"))
	private void jaymospowers$fallingSky(Level level, CallbackInfoReturnable<EnvironmentAttributeSystem.Builder> cir) {
		ShoreSky.addLayers((EnvironmentAttributeSystem.Builder) (Object) this, level);
		PangaeaSky.addLayers((EnvironmentAttributeSystem.Builder) (Object) this, level);
		ReefSky.addLayers((EnvironmentAttributeSystem.Builder) (Object) this, level);
		com.jaymospowers.power.web.BlackShell.addLayers((EnvironmentAttributeSystem.Builder) (Object) this, level);
		FallingSky.addLayers((EnvironmentAttributeSystem.Builder) (Object) this, level);
	}
}
