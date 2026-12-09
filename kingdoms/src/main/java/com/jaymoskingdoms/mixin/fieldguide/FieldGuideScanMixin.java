package com.jaymoskingdoms.mixin.fieldguide;

import com.evandev.fieldguide.server.progress.FieldGuideProgressManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A creature's scan, checked and accepted by the server (Field Guide records it just before unlocking the page): Kingdoms'
 * tie-ins hear of it here ({@link com.jaymoskingdoms.fieldguide.FieldGuideTies#scan}).
 */
@Mixin(value = FieldGuideProgressManager.class, remap = false)
abstract class FieldGuideScanMixin {
	@Inject(method = "recordScan", at = @At("HEAD"))
	private void jaymoskingdoms$scan(ServerPlayer player, int entityId, CallbackInfo ci) {
		com.jaymoskingdoms.fieldguide.FieldGuideTies.scan(player, player.level().getEntity(entityId));
	}
}
