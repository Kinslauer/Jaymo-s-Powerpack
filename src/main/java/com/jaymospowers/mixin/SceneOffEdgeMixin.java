package com.jaymospowers.mixin;

import com.jaymospowers.core.finisher.scene.Stage;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A two-body move begun with Shift still down may carry you off a ledge: sneaking doesn't hold you back from it meanwhile. */
@Mixin(Player.class)
abstract class SceneOffEdgeMixin {
	@ModifyReturnValue(method = "isStayingOnGroundSurface", at = @At("RETURN"))
	private boolean jaymospowers$sceneCarriesYou(boolean original) {
		return original && Stage.of((Player) (Object) this) == null;
	}
}
