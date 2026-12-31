package com.jaymoskingdoms.mixin.hordes;

import com.jaymoskingdoms.night.undead.RisenBodies;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The Starveling's long bare arms strike from further off ({@link RisenBodies#reach}). */
@Mixin(Mob.class)
abstract class StarvelingReachMixin {
	@ModifyReturnValue(method = "getAttackBoundingBox(D)Lnet/minecraft/world/phys/AABB;", at = @At("RETURN"))
	private AABB jaymoskingdoms$longArms(AABB box) {
		double reach = RisenBodies.reach((Mob) (Object) this);
		return reach == 0.0 ? box : box.inflate(reach, 0.0, reach);
	}
}
