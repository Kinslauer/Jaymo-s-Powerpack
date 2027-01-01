package com.jaymospowers.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A building's shape is read from disk outside the lock of the store it goes into. ModernFix and Integrated API keep the
 * shapes in a store of four parts, each locked while anything in it is read, so the server thread, asking for one shape,
 * stood still for as long as world generation took over quite another (one stop of 12 s as a village chose its houses).
 * Two threads after the same shape may both read it; the first to finish is the one everybody gets.
 */
@Mixin(StructureTemplateManager.class)
abstract class TemplatesApartMixin {
	@WrapOperation(method = "get", at = @At(value = "INVOKE", target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"))
	private Object jaymospowers$readOutsideTheLock(Map<Object, Object> shapes, Object id, Function<Object, Object> read, Operation<Object> original) {
		Object had = shapes.get(id);
		if (had != null) {
			return had;
		}
		Object made = read.apply(id);
		Object first = shapes.putIfAbsent(id, made);
		return first != null ? first : made;
	}
}
