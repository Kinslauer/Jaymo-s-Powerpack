package com.jaymoskingdoms.mixin.fieldguide;

import com.evandev.fieldguide.api.AutoPopulateRegistry;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Field Guide works out a page's id for whatever is under the crosshair every tick a player can scan, and for a Ranger
 * (whose naked eye scans, {@code FieldGuideRangerEyeMixin}) that's every tick: it builds the id from strings each time
 * (a replace, then a new Identifier), 2.8 s of a 200 s spark profile (Andy's, 2026-12-19, Z6TOyWNoRh). A block, item or
 * mob kind always gets the same id, so it's worked out once per kind and remembered here; anything else (an id, a page)
 * is left to Field Guide every time. Nothing changes in play.
 */
@Mixin(value = AutoPopulateRegistry.class, remap = false)
abstract class FieldGuideEntryIdCacheMixin {
	/** Ids already worked out, by kind; one map per value of Field Guide's flag. Kinds live as long as the game. */
	@Unique
	private static final Map<Object, Optional<Identifier>> jaymoskingdoms$ids = new ConcurrentHashMap<>(),
		jaymoskingdoms$plainIds = new ConcurrentHashMap<>();

	@Inject(method = "getEntryId(Ljava/lang/Object;Z)Lnet/minecraft/resources/Identifier;", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$remembered(Object target, boolean flag, CallbackInfoReturnable<Identifier> cir) {
		if (jaymoskingdoms$kind(target)) {
			Optional<Identifier> known = (flag ? jaymoskingdoms$ids : jaymoskingdoms$plainIds).get(target);
			if (known != null) {
				cir.setReturnValue(known.orElse(null));
			}
		}
	}

	@Inject(method = "getEntryId(Ljava/lang/Object;Z)Lnet/minecraft/resources/Identifier;", at = @At("RETURN"))
	private static void jaymoskingdoms$remember(Object target, boolean flag, CallbackInfoReturnable<Identifier> cir) {
		if (jaymoskingdoms$kind(target)) {
			(flag ? jaymoskingdoms$ids : jaymoskingdoms$plainIds).putIfAbsent(target, Optional.ofNullable(cir.getReturnValue()));
		}
	}

	/** A registered kind of block, item or mob: one object per kind for the whole game, so its id never changes. */
	@Unique
	private static boolean jaymoskingdoms$kind(Object target) {
		return target instanceof Block || target instanceof Item || target instanceof EntityType<?>;
	}
}
