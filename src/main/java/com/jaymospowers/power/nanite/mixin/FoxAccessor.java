package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.entity.animal.fox.Fox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A nanite fox's decoy looks like it (red or snowy). See mob.NaniteAbilities. */
@Mixin(Fox.class)
public interface FoxAccessor {
	@Invoker("setVariant")
	void nanotech$setVariant(Fox.Variant variant);
}
