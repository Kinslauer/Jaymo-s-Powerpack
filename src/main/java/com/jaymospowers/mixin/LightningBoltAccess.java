package com.jaymospowers.mixin;

import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Tells a bolt that strikes from one that is only for show (the game has a way to set it and none to ask). */
@Mixin(LightningBolt.class)
public interface LightningBoltAccess {
	@Accessor("visualOnly")
	boolean jaymospowers$isVisualOnly();
}
