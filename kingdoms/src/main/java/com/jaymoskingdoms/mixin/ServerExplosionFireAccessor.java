package com.jaymoskingdoms.mixin;

import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether a blast is a fiery one (a bed's, an anchor's, a fire charge's), for what it throws ({@link com.jaymoskingdoms.fight.blasts.BlastThrow}). */
@Mixin(ServerExplosion.class)
public interface ServerExplosionFireAccessor {
	@Accessor("fire")
	boolean jaymoskingdoms$fire();
}
