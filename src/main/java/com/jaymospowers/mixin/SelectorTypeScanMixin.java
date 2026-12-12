package com.jaymospowers.mixin;

import com.jaymospowers.core.SelectorTypeScan;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An {@code @e[type=X]} selector with no distance or box asks every level for all its entities of type X. That scan is
 * marked ({@link SelectorTypeScan}) so the level's entity lookup answers it from its per-type index
 * ({@link EntityTypeIndexMixin}): the same entities, in the same order, without walking every other entity. Selectors
 * with a type tag, a negated type or no type are left as they are.
 */
@Mixin(EntitySelector.class)
abstract class SelectorTypeScanMixin {
	@WrapOperation(method = "addEntities(Ljava/util/List;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;Ljava/util/List;I)V"))
	private void jaymospowers$scanOneType(ServerLevel level, EntityTypeTest<Entity, ?> type, Predicate<?> predicate, List<?> out,
		int limit, Operation<Void> original) {
		if (!SelectorTypeScan.arm(type)) {
			original.call(level, type, predicate, out, limit);
			return;
		}
		try {
			original.call(level, type, predicate, out, limit);
		} finally {
			SelectorTypeScan.disarm();
		}
	}
}
