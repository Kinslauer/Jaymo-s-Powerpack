package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.power.nanite.server.DropGrab;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A block's drop, just before it falls out into the world: if a nano tool dug the block, it goes into the digger's
 * inventory instead (see DropGrab). By then the game has already decided it drops at all (its drop rule and so on).
 */
@Mixin(Block.class)
public abstract class BlockDropMixin {
	@WrapOperation(
		method = "popResource(Lnet/minecraft/world/level/Level;Ljava/util/function/Supplier;Lnet/minecraft/world/item/ItemStack;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z")
	)
	private static boolean nanotech$grab(final Level level, final Entity entity, final Operation<Boolean> original) {
		if (entity instanceof ItemEntity item && DropGrab.take(level, item)) {
			return false;
		}
		return original.call(level, entity);
	}
}
