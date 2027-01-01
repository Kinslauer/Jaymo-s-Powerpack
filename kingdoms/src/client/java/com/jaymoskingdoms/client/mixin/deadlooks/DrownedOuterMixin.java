package com.jaymoskingdoms.client.mixin.deadlooks;

import com.jaymoskingdoms.client.DrownedCrewSkins;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.layers.DrownedOuterLayer;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A drowned in a crew's clothes has those hanging off it, not the game's rags ({@link DrownedCrewSkins#over}). */
@Mixin(DrownedOuterLayer.class)
abstract class DrownedOuterMixin {
	@ModifyExpressionValue(
		method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/ZombieRenderState;FF)V",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/entity/layers/DrownedOuterLayer;DROWNED_OUTER_LAYER_LOCATION:Lnet/minecraft/resources/Identifier;"))
	private Identifier jaymoskingdoms$crewRags(Identifier original, @Local(argsOnly = true) ZombieRenderState state) {
		Identifier over = DrownedCrewSkins.over(state);
		return over == null ? original : over;
	}
}
