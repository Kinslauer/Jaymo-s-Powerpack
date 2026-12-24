package com.jaymoskingdoms.mixin.paintings;

import com.jaymoskingdoms.ImmersiveArt;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.conczin.immersive_paintings.entity.ImmersivePaintingEntity;
import net.conczin.immersive_paintings.item.ImmersivePaintingItem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hanging one of Immersive Paintings' pictures (GPL-3.0-only, by Conczin): the picture, frame and depth its item
 * remembers go back on it before it is checked for room, and once hung it carries the canvas and work it came with
 * ({@link ImmersiveArt}).
 */
@Mixin(ImmersivePaintingItem.class)
public abstract class ImmersivePaintingItemMixin {
	@WrapOperation(method = "useOn", at = @At(value = "INVOKE",
		target = "Lnet/conczin/immersive_paintings/entity/ImmersivePaintingEntity;survives()Z"))
	private boolean jaymoskingdoms$restore(ImmersivePaintingEntity entity, Operation<Boolean> original, UseOnContext context) {
		ImmersiveArt.restore(entity, context.getItemInHand());
		return original.call(entity);
	}

	@WrapOperation(method = "useOn", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean jaymoskingdoms$hung(Level level, Entity entity, Operation<Boolean> original, UseOnContext context) {
		ImmersiveArt.hung(entity, context.getItemInHand(), context.getPlayer());
		return original.call(level, entity);
	}
}
