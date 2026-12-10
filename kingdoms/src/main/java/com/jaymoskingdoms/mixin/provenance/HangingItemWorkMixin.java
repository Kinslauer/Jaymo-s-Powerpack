package com.jaymoskingdoms.mixin.provenance;

import com.jaymoskingdoms.Artworks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A painting a player hangs is theirs (never the realm's to cry over when it comes down), and a work of art keeps the
 * work it carried ({@link Artworks#placed}), so it survives being taken down and hung again.
 */
@Mixin(HangingEntityItem.class)
public abstract class HangingItemWorkMixin {
	@WrapOperation(method = "useOn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean jaymoskingdoms$keepWork(Level level, Entity entity, Operation<Boolean> original, UseOnContext context) {
		Artworks.placed(entity, context.getItemInHand(), context.getPlayer());
		return original.call(level, entity);
	}
}
