package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.EchoesClient;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An echo's figure ({@link EchoesClient}) is drawn grey and see-through, with no name over it and no shadow under it:
 * the body as it is put to the screen, whatever its own renderer's tint and kind of drawing.
 */
@Mixin(LivingEntityRenderer.class)
abstract class EchoLookMixin {
	private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
		+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";
	private static final String SUBMIT_MODEL = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;"
		+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V";

	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
		at = @At("TAIL"))
	private void jaymoskingdoms$echoExtract(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		Float shown = EchoesClient.shown(entity);
		state.setData(EchoesClient.SHOWN, shown == null ? -1.0F : shown);
		if (shown != null) {
			state.nameTag = null;
			state.shadowRadius = 0.0F;
			state.shadowPieces.clear();
		}
	}

	@ModifyArg(method = SUBMIT, at = @At(value = "INVOKE", target = SUBMIT_MODEL), index = 3)
	@SuppressWarnings({"unchecked", "rawtypes"})
	private RenderType jaymoskingdoms$echoType(RenderType type, @Local(argsOnly = true) LivingEntityRenderState state) {
		return EchoesClient.shownOn(state) < 0.0F ? type : RenderTypes.entityTranslucent(((LivingEntityRenderer) (Object) this).getTextureLocation(state));
	}

	@ModifyArg(method = SUBMIT, at = @At(value = "INVOKE", target = SUBMIT_MODEL), index = 6)
	private int jaymoskingdoms$echoTint(int color, @Local(argsOnly = true) LivingEntityRenderState state) {
		float shown = EchoesClient.shownOn(state);
		return shown < 0.0F ? color : EchoesClient.tinted(color, shown);
	}
}
