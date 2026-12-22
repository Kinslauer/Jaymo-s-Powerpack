package com.jaymospowers.power.nanite.mixin;

import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How long a firework rocket flies (the elytra boost's push lasts as long as a one-gunpowder rocket's). */
@Mixin(FireworkRocketEntity.class)
public interface FireworkLifetimeAccessor {
	@Accessor("lifetime")
	void nanotech$setLifetime(int ticks);
}
