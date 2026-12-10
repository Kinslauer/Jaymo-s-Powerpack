package com.jaymoskingdoms.mixin.fieldguide;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Field Guide's rewards for a page newly unlocked (its {@code UnlockRewards.grant}, called once per new page however it
 * came: a scan, a kill, an item picked up, or our own grants): Kingdoms' tie-ins hear of it here
 * ({@link com.jaymoskingdoms.fieldguide.FieldGuideTies#page}).
 */
@Mixin(targets = "com.evandev.fieldguide.server.progress.UnlockRewards", remap = false)
abstract class FieldGuideUnlockMixin {
	@Inject(method = "grant", at = @At("HEAD"))
	private static void jaymoskingdoms$page(ServerPlayer player, Identifier entryId, boolean grantXp, CallbackInfo ci) {
		com.jaymoskingdoms.fieldguide.FieldGuideTies.page(player, entryId);
	}
}
