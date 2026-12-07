package com.jaymoskingdoms.client.mixin.mca;

import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The figures in MCA's editor are lit in full, as a screen's figure should be. MCA makes their render state as the world
 * would, and a world draw takes the light where the entity stands: its own preview villagers stand at (0, 0, 0), most
 * often inside rock, so they came out dark (Andy saw the head as a dark box).
 */
@Mixin(VillagerEditorScreen.class)
abstract class McaEditorStyleMixin {
	@Inject(method = "createInventoryRenderState", at = @At("RETURN"))
	private void jaymoskingdoms$fullBright(LivingEntity entity, float partialTick, CallbackInfoReturnable<EntityRenderState> cir) {
		EntityRenderState state = cir.getReturnValue();
		if (state != null) {
			state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
		}
	}
}
