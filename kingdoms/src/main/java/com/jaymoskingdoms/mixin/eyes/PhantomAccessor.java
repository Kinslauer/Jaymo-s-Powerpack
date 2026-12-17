package com.jaymoskingdoms.mixin.eyes;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Phantom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** (Andy's monster pick a7) The point a phantom circles, so a light at night can draw it ({@code MonsterWays}). */
@Mixin(Phantom.class)
public interface PhantomAccessor {
	@Accessor("anchorPoint")
	void jaymoskingdoms$anchor(BlockPos pos);
}
