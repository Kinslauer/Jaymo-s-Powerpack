package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.TopSpeeds;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A person's own move held to its fight step's top speed ({@link TopSpeeds}). */
@Mixin(Entity.class)
abstract class EntityTopSpeedMixin {
	@ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private Vec3 jaymoskingdoms$topSpeed(Vec3 movement, MoverType type) {
		return TopSpeeds.capped((Entity) (Object) this, type, movement);
	}
}
