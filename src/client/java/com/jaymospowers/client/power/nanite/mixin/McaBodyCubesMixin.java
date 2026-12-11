package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.cloud.CloudCapture;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.cloud.Layer;
import com.jaymospowers.client.power.nanite.cloud.PlayerFrame;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (Andy 2026-12-10, "swarm mode doesn't turn me into nanites") A player MCA draws as one of its villagers has no vanilla body:
 * MCA hands the renderer no render type for it, so the body is never queued (where LivingEntityRendererMixin turns it into
 * cubes), and the whole look comes from MCA's own layers (skin, clothes, hair, face). In a form those layers were hidden with
 * the other extras, so a swarm, a ball or any other form left nothing on screen at all. Here MCA's body layers become the
 * cloud's layers instead, the way the vanilla body and armor do: their pieces fly apart into the form's cubes and come back.
 * The face's passes are left out of the cloud (a stack of eye pictures over the head would only double its cubes).
 * Without MCA this mixin is skipped.
 */
@Pseudo
@Mixin(targets = "net.conczin.mca.client.render.layer.VillagerLayer", remap = false)
public abstract class McaBodyCubesMixin {
	private static final String RENDER_MODEL =
		"renderModel(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/model/HumanoidModel;ILnet/minecraft/resources/Identifier;IZZLnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V";

	@SuppressWarnings("rawtypes")
	@WrapOperation(
		method = RENDER_MODEL,
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V",
			remap = false
		),
		require = 0,
		remap = false
	)
	private void nanotech$mcaBodyAsCubes(
		final SubmitNodeCollector collector,
		final Model model,
		final Object state,
		final PoseStack poseStack,
		final RenderType renderType,
		final int light,
		final int overlay,
		final int color,
		final @Nullable UvMapping uvMapping,
		final int outlineColor,
		final Operation<Void> original,
		@Local(argsOnly = true) final Identifier texture
	) {
		if (state instanceof AvatarRenderState noted && model instanceof net.minecraft.client.model.HumanoidModel<?> humanoid
			&& !((Object) this).getClass().getName().endsWith(".FaceLayer") && com.jaymospowers.client.power.nanite.look.NaniteTail.active(noted.id)) {
			// the legs form's tail and the six legs take your MCA skin's and clothes' colours (see LegPalette)
			com.jaymospowers.client.power.nanite.look.LegPalette.note(noted.id, humanoid, texture, color);
		}
		final PlayerFrame frame = state instanceof AvatarRenderState avatar ? CloudRegistry.open(avatar.id) : null;
		if (frame == null || !frame.cubes || !frame.cloudMode) {
			// standing as yourself (or not a nanite host): MCA draws the body as it always does
			original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			return;
		}
		if (renderType.isOutline() || ((Object) this).getClass().getName().endsWith(".FaceLayer")) {
			// (the glowing outline is drawn round the cubes by the cloud itself; the face, see above)
			if (frame.vanillaToo) {
				original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			}
			return;
		}
		final AvatarRenderState avatar = (AvatarRenderState) state;
		// (MCA's pictures are made in game and can be remade under the same name: plain textures, no machined tiles)
		final RenderType drawType = avatar.isInvisible ? renderType : RenderTypes.entityCutout(texture);
		// (the layer may have been handed the cloud's stand-in queue, CloudCapture: the cubes are drawn into the real one)
		frame.addLayer(new Layer(model, state, drawType, light, overlay, color, uvMapping, 1.0F, poseStack.last().copy(), CloudCapture.unwrap(collector),
			outlineColor, texture, null));
		if (frame.vanillaToo) {
			original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
		}
	}
}
