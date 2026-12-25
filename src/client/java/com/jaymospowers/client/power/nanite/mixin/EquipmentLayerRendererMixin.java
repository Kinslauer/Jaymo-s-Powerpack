package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.cloud.Layer;
import com.jaymospowers.client.power.nanite.cloud.PlayerFrame;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.client.power.nanite.voxel.VoxelSubmit;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Armor on a player becomes cubes too, colored by the armor's own texture
 * (gold helmet = gold cubes, like the TikTok). Armor trims sit on top as slightly
 * bigger cubes; the extra shine pass for trimmed armor is skipped.
 * While the player is in a form, armor pieces are handed to the cube cloud instead.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class EquipmentLayerRendererMixin {
	private static final float TRIM_SIZE = 1.06F;
	private static final float LIGHTS_SIZE = 1.03F;
	private static final String RENDER_LAYERS =
		"renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V";
	private static final String SUBMIT_MODEL =
		"Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V";

	/** The armor itself (first call in the method): we also know which picture it's painted with. */
	@WrapOperation(method = RENDER_LAYERS, at = @At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 0))
	private void nanotech$cubeArmor(
		final OrderedSubmitNodeCollector collector,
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
		@Local(ordinal = 1) final Identifier layerTexture
	) {
		handle(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor, original, layerTexture);
	}

	/** The trim on top, and the trim's shine pass. */
	@WrapOperation(method = RENDER_LAYERS, at = {
		@At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 1),
		@At(value = "INVOKE", target = SUBMIT_MODEL, ordinal = 2)
	})
	private void nanotech$cubeTrim(
		final OrderedSubmitNodeCollector collector,
		final Model model,
		final Object state,
		final PoseStack poseStack,
		final RenderType renderType,
		final int light,
		final int overlay,
		final int color,
		final @Nullable UvMapping uvMapping,
		final int outlineColor,
		final Operation<Void> original
	) {
		handle(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor, original, null);
	}

	private static void handle(
		final OrderedSubmitNodeCollector collector,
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
		final @Nullable Identifier texture
	) {
		final PlayerFrame frame = state instanceof AvatarRenderState avatar ? CloudRegistry.open(avatar.id) : null;
		if (frame == null || !frame.cubes) {
			original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			return;
		}
		final AvatarRenderState avatar = (AvatarRenderState) state;
		final boolean inForm = frame.cloudMode;
		// (standing as yourself, the change long over, armor is real armor: see PlayerFrame.realSkin)
		if (!inForm && (!NanoSettings.cubeArmor || frame.realSkin)) {
			original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			return;
		}
		if (renderType == RenderTypes.trimmedArmorGlint()) {
			return;
		}
		// a nanite suit's lights sit a hair proud of its plates, so their cubes cover the plates' ones at the same spot
		final float size = uvMapping != null ? TRIM_SIZE : com.jaymospowers.client.power.nanite.look.NaniteArmor.isLights(texture) ? LIGHTS_SIZE : 1.0F;
		// the suit's own flat pieces (any style but the layered plates, which are the Rig's): shaded in their style and lying close
		// over you, shaped by it (see SuitFit)
		final boolean lights = com.jaymospowers.client.power.nanite.look.NaniteArmor.isLights(texture);
		final Integer looks = com.jaymospowers.client.power.nanite.look.NaniteArmor.isNanite(texture)
			? ((net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState) avatar).getData(CloudRegistry.LOOKS) : null;
		final int style = com.jaymospowers.power.nanite.form.Looks.style(looks != null ? looks : 0);
		final float press = style == com.jaymospowers.power.nanite.form.Looks.LAYERED ? 1.0F : com.jaymospowers.client.power.nanite.voxel.SuitFit.press(style);
		// Plain armor gets the machined look too (trims and enchantment shine stay as they are).
		final TileTextures.Tiles tiles = texture != null && !avatar.isInvisible && renderType == RenderTypes.armorCutoutNoCull(texture)
			? TileTextures.of(texture, lights ? 0 : style) : null;
		final RenderType drawType = tiles != null ? RenderTypes.armorCutoutNoCull(tiles.id()) : renderType;
		if (inForm) {
			frame.addLayer(new Layer(
				model, state, drawType, light, overlay, color, uvMapping, size, poseStack.last().copy(), collector, outlineColor, texture, tiles
			));
			if (frame.vanillaToo) {
				original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			}
			return;
		}
		VoxelSubmit.submitModel(
			collector, model, state, poseStack, renderType, drawType, light, overlay, color, uvMapping, outlineColor, avatar.ageInTicks,
			size * com.jaymospowers.client.power.nanite.NanoLook.spread(avatar.scale),
			tiles, frame.glow, false, frame.detail(uvMapping == null ? texture : null, avatar.distanceToCameraSq), null, press
		);
	}
}
