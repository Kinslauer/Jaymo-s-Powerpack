package com.jaymoskingdoms.mixin.moons;

import com.jaymoskingdoms.Moons;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** (0.6.6) The Overworld's sky, fog, night light and beds as tonight's moon has them ({@link Moons#addLayers}), and the
 * Moon where its orbit has it ({@link com.jaymoskingdoms.astronomy.SunMoon#addLayers}), on both sides. */
@Mixin(EnvironmentAttributeSystem.Builder.class)
abstract class EnvironmentAttributeSystemBuilderMixin {
	@Inject(method = "addDefaultLayers", at = @At("RETURN"))
	private void jaymoskingdoms$moonLayers(Level level, CallbackInfoReturnable<EnvironmentAttributeSystem.Builder> cir) {
		Moons.addLayers((EnvironmentAttributeSystem.Builder)(Object)this, level);
		com.jaymoskingdoms.astronomy.SunMoon.addLayers((EnvironmentAttributeSystem.Builder)(Object)this, level);
		// a horde day's grey sky (and no burning under it)
		com.jaymoskingdoms.night.undead.HordeDays.addLayers((EnvironmentAttributeSystem.Builder)(Object)this, level);
		// the great disasters': the world's ending's red, a great star's dust, the signs' dark
		com.jaymoskingdoms.disasters.RedSky.addLayers((EnvironmentAttributeSystem.Builder)(Object)this, level);
	}
}
