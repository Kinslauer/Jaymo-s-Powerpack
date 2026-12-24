/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * client/renderer/model/armor/ChameleonHelmetModel.java, ChameleonChestplateModel.java, ChameleonLeggingsModel.java,
 * ChameleonBootsModel.java and client/renderer/layer/ChameleonArmorLayer.java), GNU General Public License v3: see
 * kingdoms/src/main/resources/licenses/cold-sweat/LICENSE. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: the four shapes live in one file and are drawn by Fabric's armour renderer; the red or blue skin is picked by
 * how warm the wearer's land is (a biome's temperature, as the chameleon's own colour) instead of being washed over the
 * green by Cold Sweat's adaptive insulation.
 */
package com.jaymoskingdoms.client.chameleon;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.chameleon.Chameleons;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** The chameleon molt pieces as worn ({@link Chameleons}): Cold Sweat's frilled hood, scaled coat, leggings and boots. */
final class ChameleonArmour {
	static final ModelLayerLocation HELMET = layer("chameleon_helmet");
	static final ModelLayerLocation CHESTPLATE = layer("chameleon_chestplate");
	static final ModelLayerLocation LEGGINGS = layer("chameleon_leggings");
	static final ModelLayerLocation BOOTS = layer("chameleon_boots");
	/** A land this warm (biome temperature) or more shows the red skin, this cold or less the blue. */
	static final float HOT = 1.5F, COLD = 0.2F;

	private ChameleonArmour() {
	}

	private static ModelLayerLocation layer(String name) {
		return new ModelLayerLocation(JaymosKingdoms.id(name), "main");
	}

	static void register() {
		ModelLayerRegistry.registerModelLayer(HELMET, ChameleonArmour::helmet);
		ModelLayerRegistry.registerModelLayer(CHESTPLATE, ChameleonArmour::chestplate);
		ModelLayerRegistry.registerModelLayer(LEGGINGS, ChameleonArmour::leggings);
		ModelLayerRegistry.registerModelLayer(BOOTS, ChameleonArmour::boots);
		piece(HELMET, false, Chameleons.HELMET);
		piece(CHESTPLATE, false, Chameleons.CHESTPLATE);
		piece(LEGGINGS, true, Chameleons.LEGGINGS);
		piece(BOOTS, false, Chameleons.BOOTS);
	}

	private static void piece(ModelLayerLocation layer, boolean leggings, Item item) {
		ArmorRenderer.register(context -> new Worn(new HumanoidModel<>(context.bakeLayer(layer)), leggings), item);
	}

	static Identifier skin(boolean leggings, String colour) {
		return JaymosKingdoms.id("textures/models/armor/chameleon_layer_" + (leggings ? "2" : "1") + colour + ".png");
	}

	private record Worn(HumanoidModel<HumanoidRenderState> model, boolean leggings) implements ArmorRenderer {
		@Override
		public void render(PoseStack poseStack, SubmitNodeCollector collector, ItemStack stack, HumanoidRenderState state,
			EquipmentSlot slot, int light, HumanoidModel<HumanoidRenderState> contextModel) {
			String colour = "";
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null) {
				float warmth = mc.level.getBiome(BlockPos.containing(state.x, state.y, state.z)).value().getBaseTemperature();
				colour = warmth >= HOT ? "_red" : warmth <= COLD ? "_blue" : "";
			}
			Identifier skin = skin(this.leggings, colour);
			OrderedSubmitNodeCollector ordered = collector.order(0);
			ArmorRenderer.submitTransformCopyingModel(contextModel, state, this.model, state, false, ordered, poseStack,
				RenderTypes.armorCutoutNoCull(skin), light, OverlayTexture.NO_OVERLAY, 0);
			if (stack.hasFoil()) {
				ArmorRenderer.submitTransformCopyingModel(contextModel, state, this.model, state, false, ordered, poseStack,
					RenderTypes.armorCutoutNoCullGlint(skin), light, OverlayTexture.NO_OVERLAY, 0);
			}
		}
	}

	static LayerDefinition helmet() {
		MeshDefinition meshdefinition = HumanoidModel.createMesh(new CubeDeformation(0f), 0.0F);
		PartDefinition partdefinition = meshdefinition.getRoot();
		float scale = 0.8f;

		PartDefinition head = partdefinition.getChild("head");

		PartDefinition head_armor = head.addOrReplaceChild("head_armor", CubeListBuilder.create().texOffs(16, 80).addBox(-4.0F, -6.5F, -7.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(scale))
		        .texOffs(16, 97).addBox(4.8F, -1F, -1.52F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.075f, 0.33f, 0.33f))
		        .texOffs(16, 97).mirror().addBox(-5.8F, -1F, -1.52F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.075f, 0.33f, 0.33f)).mirror(false), PartPose.offset(0.0F, -1.5F, 3.0F));

		PartDefinition right_frill = head_armor.addOrReplaceChild("right_frill",
		                                                          CubeListBuilder.create().texOffs(24, 58)
		                                                                  .addBox(0.0F, -5.0F, 1.1F, 0.0F, 12.0F, 8.0F, new CubeDeformation(0, scale*0.75f, scale*1.5f)),
		                                                          PartPose.offsetAndRotation(0.0F, -6.5F, -3.0F, 0.0F, -0.3927F, 0.0F));

		PartDefinition left_frill = head_armor.addOrReplaceChild("left_frill",
		                                                         CubeListBuilder.create().texOffs(24, 58)
		                                                                 .addBox(0.0F, -5.0F, 1.1F, 0.0F, 12.0F, 8.0F, new CubeDeformation(0, scale*0.75f, scale*1.5f)),
		                                                         PartPose.offsetAndRotation(0.0F, -6.5F, -3.0F, 0.0F, 0.3927F, 0.0F));

		// Only render the parts for this armor slot
		meshdefinition.getRoot().retainPartsAndChildren(Set.of("head"));

		return LayerDefinition.create(meshdefinition, 64, 128);
	}

	static LayerDefinition chestplate() {
		MeshDefinition meshdefinition = HumanoidModel.createMesh(new CubeDeformation(0f), 0.0F);
		PartDefinition partdefinition = meshdefinition.getRoot();
		float scale = 0.8f;

		PartDefinition body = partdefinition.getChild("body");
		PartDefinition right_arm = partdefinition.getChild("right_arm");
		PartDefinition left_arm = partdefinition.getChild("left_arm");

		PartDefinition chest_armor = body.addOrReplaceChild("chest_armor", CubeListBuilder.create().texOffs(0, 64).addBox(-4.0F, -24.5F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, 24.0F, 0.0F));

		PartDefinition right_arm_armor = right_arm.addOrReplaceChild("right_arm_armor", CubeListBuilder.create().texOffs(0, 80).addBox(-3.25F, -0.2F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale, scale*2, scale)), PartPose.offset(0.0F, -1.5F, 0.0F));

		PartDefinition left_arm_armor = left_arm.addOrReplaceChild("left_arm_armor", CubeListBuilder.create().texOffs(0, 80).mirror().addBox(-0.75F, -0.2F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale, scale*2, scale)).mirror(false), PartPose.offset(0.0F, -1.5F, 0.0F));

		// Only render the parts for this armor slot
		meshdefinition.getRoot().retainPartsAndChildren(Set.of("body", "left_arm", "right_arm"));

		return LayerDefinition.create(meshdefinition, 64, 128);
	}

	static LayerDefinition leggings() {
		MeshDefinition meshdefinition = HumanoidModel.createMesh(new CubeDeformation(0f), 0.0F);
		PartDefinition partdefinition = meshdefinition.getRoot();
		float scale = 0.6f;

		PartDefinition body = partdefinition.getChild("body");
		PartDefinition right_leg = partdefinition.getChild("right_leg");
		PartDefinition left_leg = partdefinition.getChild("left_leg");

		PartDefinition waist_armor = body.addOrReplaceChild("waist_armor", CubeListBuilder.create().texOffs(16, 112).addBox(-4.0F, -23.25F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(scale * 1.2f)), PartPose.offset(0.0F, 23.0F, 0.0F));

		PartDefinition right_legging = right_leg.addOrReplaceChild("right_legging", CubeListBuilder.create().texOffs(0, 112).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, 0.0F, 0.0F));

		PartDefinition left_legging = left_leg.addOrReplaceChild("left_legging", CubeListBuilder.create().texOffs(0, 112).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)).mirror(false), PartPose.offset(0.0F, 0.0F, 0.0F));

		// Only render the parts for this armor slot
		meshdefinition.getRoot().retainPartsAndChildren(Set.of("body", "left_leg", "right_leg"));

		return LayerDefinition.create(meshdefinition, 64, 128);
	}

	static LayerDefinition boots() {
		MeshDefinition meshdefinition = HumanoidModel.createMesh(new CubeDeformation(0f), 0.0F);
		PartDefinition partdefinition = meshdefinition.getRoot();
		float scale = 0.8f;

		PartDefinition right_leg = partdefinition.getChild("right_leg");
		PartDefinition left_leg = partdefinition.getChild("left_leg");

		PartDefinition right_boot = right_leg.addOrReplaceChild("right_boot", CubeListBuilder.create().texOffs(48, 80).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)), PartPose.offset(0.0F, -0.5F, 0.0F));

		PartDefinition left_boot = left_leg.addOrReplaceChild("left_boot", CubeListBuilder.create().texOffs(48, 80).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, new CubeDeformation(scale)).mirror(false), PartPose.offset(0.0F, -0.5F, 0.0F));

		// Only render the parts for this armor slot
		meshdefinition.getRoot().retainPartsAndChildren(Set.of("left_leg", "right_leg"));

		return LayerDefinition.create(meshdefinition, 64, 128);
	}
}
