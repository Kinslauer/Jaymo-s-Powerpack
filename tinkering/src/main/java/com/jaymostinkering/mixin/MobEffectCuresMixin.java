package com.jaymostinkering.mixin;

import com.jaymostinkering.neo.common.extensions.IMobEffectExtension;
import net.minecraft.world.effect.MobEffect;
import org.spongepowered.asm.mixin.Mixin;

/** Gives every effect NeoForge's {@code fillEffectCures}, which Tinkers' effects override */
@Mixin(MobEffect.class)
public abstract class MobEffectCuresMixin implements IMobEffectExtension {}
