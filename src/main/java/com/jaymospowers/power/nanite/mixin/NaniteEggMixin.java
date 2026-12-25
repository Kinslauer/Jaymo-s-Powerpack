package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.jaymospowers.power.nanite.mob.NaniteEggs;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A mob from a nanite spawn egg (used on a block, in water, or from a dispenser) is a nanite mob. */
@Mixin(EntityType.class)
public abstract class NaniteEggMixin {
	@ModifyReturnValue(method = "spawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/EntitySpawnReason;ZZ)Lnet/minecraft/world/entity/Entity;",
		at = @At("RETURN"))
	private Entity nanotech$naniteEgg(final Entity spawned, @Local(argsOnly = true) final ItemStack stack) {
		if (spawned instanceof Mob mob && stack != null && NaniteEggs.isNanite(stack) && NaniteMobs.canBe(mob)) {
			NaniteMobs.set(mob, true);
		}
		return spawned;
	}
}
