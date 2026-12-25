package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A nanite bee's stinger grows back (see mob.NaniteAbilities). */
@Mixin(Bee.class)
public interface BeeAccessor {
	@Invoker("setHasStung")
	void nanotech$setHasStung(boolean hasStung);
}
