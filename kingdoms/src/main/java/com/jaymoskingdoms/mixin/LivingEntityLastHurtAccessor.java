package com.jaymoskingdoms.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The size of the last blow a body took, which its hurt time measures the next against: a Monk's magic riding on a blow already
 * landed ({@code WayOfForce#sideHarm}) puts it back as it was, so it doesn't open the hurt time to a second blow.
 */
@Mixin(LivingEntity.class)
public interface LivingEntityLastHurtAccessor {
	@Accessor("lastHurt")
	float jaymoskingdoms$lastHurt();

	@Accessor("lastHurt")
	void jaymoskingdoms$setLastHurt(float lastHurt);
}
