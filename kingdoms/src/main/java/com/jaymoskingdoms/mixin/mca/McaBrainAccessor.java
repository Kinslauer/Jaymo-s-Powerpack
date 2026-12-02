package com.jaymoskingdoms.mixin.mca;

import net.conczin.mca.entity.ai.brain.VillagerBrain;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whose brain it is (whose hearts changed, {@code McaHeartPopMixin}). */
@Mixin(VillagerBrain.class)
public interface McaBrainAccessor {
	@Accessor("entity")
	Mob jaymoskingdoms$entity();
}
