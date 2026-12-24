package com.jaymoskitchen.client.climate.coldsweat;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.climate.ColdSweatGear;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The goat fur and hoglin hide pieces as worn ({@link ColdSweatGear}), in Cold Sweat's own shapes and art
 * ({@link ColdSweatArmourModels}, GPL-3.0, Mikul): drawn by Fabric's armour renderer over the wearer's pose, so they look
 * the same in Reason and in Vanilla+. The cap, parka and boots take the {@code humanoid} skin, the pants and trousers the
 * {@code humanoid_leggings} one, as the game's own armour does.
 */
public final class ColdSweatArmourClient {
	private ColdSweatArmourClient() {
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.GOAT_HELMET, ColdSweatArmourModels::goatHelmet);
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.GOAT_CHESTPLATE, ColdSweatArmourModels::goatChestplate);
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.GOAT_LEGGINGS, ColdSweatArmourModels::leggings);
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.GOAT_BOOTS, () -> ColdSweatArmourModels.boots(48, 80));
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.HOGLIN_HELMET, ColdSweatArmourModels::hoglinHelmet);
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.HOGLIN_CHESTPLATE, ColdSweatArmourModels::hoglinChestplate);
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.HOGLIN_LEGGINGS, ColdSweatArmourModels::leggings);
		ModelLayerRegistry.registerModelLayer(ColdSweatArmourModels.HOGLIN_BOOTS, () -> ColdSweatArmourModels.boots(40, 96));

		piece("goat_fur", false, ColdSweatArmourModels.GOAT_HELMET, ColdSweatGear.GOAT_FUR_HELMET);
		piece("goat_fur", false, ColdSweatArmourModels.GOAT_CHESTPLATE, ColdSweatGear.GOAT_FUR_CHESTPLATE);
		piece("goat_fur", true, ColdSweatArmourModels.GOAT_LEGGINGS, ColdSweatGear.GOAT_FUR_LEGGINGS);
		piece("goat_fur", false, ColdSweatArmourModels.GOAT_BOOTS, ColdSweatGear.GOAT_FUR_BOOTS);
		piece("hoglin", false, ColdSweatArmourModels.HOGLIN_HELMET, ColdSweatGear.HOGLIN_HELMET);
		piece("hoglin", false, ColdSweatArmourModels.HOGLIN_CHESTPLATE, ColdSweatGear.HOGLIN_CHESTPLATE);
		piece("hoglin", true, ColdSweatArmourModels.HOGLIN_LEGGINGS, ColdSweatGear.HOGLIN_LEGGINGS);
		piece("hoglin", false, ColdSweatArmourModels.HOGLIN_BOOTS, ColdSweatGear.HOGLIN_BOOTS);
	}

	private static void piece(String asset, boolean leggings, ModelLayerLocation layer, Item item) {
		Identifier skin = JaymosKitchen.id("textures/entity/equipment/" + (leggings ? "humanoid_leggings/" : "humanoid/") + asset + ".png");
		ArmorRenderer.register(context -> new Worn(new HumanoidModel<>(context.bakeLayer(layer)), skin), item);
	}

	private record Worn(HumanoidModel<HumanoidRenderState> model, Identifier skin) implements ArmorRenderer {
		@Override
		public void render(PoseStack poseStack, SubmitNodeCollector collector, ItemStack stack, HumanoidRenderState state,
			EquipmentSlot slot, int light, HumanoidModel<HumanoidRenderState> contextModel) {
			OrderedSubmitNodeCollector ordered = collector.order(0);
			ArmorRenderer.submitTransformCopyingModel(contextModel, state, model, state, false, ordered, poseStack,
				RenderTypes.armorCutoutNoCull(skin), light, OverlayTexture.NO_OVERLAY, 0);
			if (stack.hasFoil()) {
				ArmorRenderer.submitTransformCopyingModel(contextModel, state, model, state, false, ordered, poseStack,
					RenderTypes.armorCutoutNoCullGlint(skin), light, OverlayTexture.NO_OVERLAY, 0);
			}
		}
	}
}
