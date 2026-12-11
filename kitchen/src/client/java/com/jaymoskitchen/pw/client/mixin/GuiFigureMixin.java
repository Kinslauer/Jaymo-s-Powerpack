package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.ArmedPose;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every figure drawn on a screen (the inventory's, the character menu's, the life story's) has its render state made
 * here. While it is, {@link ArmedPose} knows the body is a picture, not someone in the world: a sword lent to the life
 * story's figure for one frame is not a weapon drawn, so no ring of steel plays for it.
 * <p>
 * On 26.4 the game builds that state in {@code EntityPortraitWidget.extractRenderState(Entity)}, not in
 * {@code InventoryScreen} as on 26.3.
 */
@Mixin(EntityPortraitWidget.class)
abstract class GuiFigureMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
		at = @At("HEAD"))
	private static void jaymoskitchen$figureStart(Entity entity, CallbackInfoReturnable<EntityRenderState> cir) {
		ArmedPose.figureDepth++;
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
		at = @At("RETURN"))
	private static void jaymoskitchen$figureEnd(Entity entity, CallbackInfoReturnable<EntityRenderState> cir) {
		ArmedPose.figureDepth = Math.max(0, ArmedPose.figureDepth - 1);
	}
}
