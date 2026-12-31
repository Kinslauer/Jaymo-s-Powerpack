package com.jaymospowers.client.mixin.irispuddle;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A shader pack draws our water puddles as it draws water: wherever its block list names {@code minecraft:water}, the puddle is
 * put beside it (Puddles &amp; Floods' {@code IdMapMixin}, MIT, pigcart, done on the finished list). By name only, so Powers needs no Iris.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.IdMap", remap = false)
abstract class PuddleWaterMixin {
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "parseBlockMap", at = @At("RETURN"), remap = false)
	private static void jaymospowers$puddleIsWater(CallbackInfoReturnable<Object> cir) {
		if (!(cir.getReturnValue() instanceof Map<?, ?> blocks)) {
			return;
		}
		try {
			for (Object value : blocks.values()) {
				List entries = (List) value;
				for (Object entry : entries) {
					Method idOf = entry.getClass().getMethod("id");
					Object id = idOf.invoke(entry);
					if ("minecraft".equals(id.getClass().getMethod("getNamespace").invoke(id)) && "water".equals(id.getClass().getMethod("getName").invoke(id))) {
						Constructor<?> name = id.getClass().getConstructor(String.class, String.class);
						entries.add(entry.getClass().getConstructor(id.getClass(), Map.class).newInstance(name.newInstance(JaymosPowers.MOD_ID, "puddle"), Map.of()));
						break;
					}
				}
			}
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't tell Iris that a puddle is water", e);
		}
	}
}
