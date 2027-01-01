package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.Ledges;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A villager stops at a drop too deep to step down before it walks off it ({@link Ledges}): no step this tick. */
@Mixin(LivingEntity.class)
abstract class VillagerLedgeMixin {
	@ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true)
	private Vec3 jaymoskingdoms$mindLedge(Vec3 input) {
		return (Object)this instanceof Villager villager && Ledges.mind(villager) ? Vec3.ZERO : input;
	}
}
