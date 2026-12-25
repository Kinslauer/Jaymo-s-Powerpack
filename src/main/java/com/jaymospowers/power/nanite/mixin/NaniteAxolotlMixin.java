package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A nanite axolotl's thanks for the help is stronger healing (Regeneration II instead of I). */
@Mixin(Axolotl.class)
public abstract class NaniteAxolotlMixin {
	@Inject(method = "applySupportingEffects", at = @At("TAIL"))
	private void nanotech$strongerHealing(final Player player, final CallbackInfo ci) {
		final Axolotl self = (Axolotl) (Object) this;
		if (NaniteMobs.is(self)) {
			final MobEffectInstance regen = player.getEffect(MobEffects.REGENERATION);
			final int duration = regen != null ? regen.getDuration() : 100;
			player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration, 1), self);
		}
	}
}
