package com.jaymoskingdoms.mixin;

import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A world's noises, for reading its continents alone ({@code Continents}): the whole climate costs several times as much. */
@Mixin(RandomState.class)
public interface RandomStateAccessor {
	@Accessor("router")
	NoiseRouter jaymoskingdoms$router();
}
