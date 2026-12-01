package com.jaymoskitchen.client.compat.alexsmobs;

import com.jaymoskitchen.client.corpse.AlexBodies;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A dead Alex's Mobs animal's limbs, posed right after its model animates (see AlexBodies). Skipped without Alex's Mobs. */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.compat.EntityModel", remap = false)
abstract class AlexModelMixin {
	@Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/client/render/compat/AMRenderState;)V", at = @At("RETURN"), require = 0)
	private void jaymoskitchen$limp(@Coerce EntityRenderState state, CallbackInfo ci) {
		AlexBodies.pose(this, state);
	}
}
