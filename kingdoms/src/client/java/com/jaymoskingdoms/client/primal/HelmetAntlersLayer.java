package com.jaymoskingdoms.client.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.client.RankCrests;
import com.jaymoskingdoms.primal.HelmetAntlers;
import com.jaymoskingdoms.primal.PrimalDeer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/** The antlers fixed to a helmet ({@link HelmetAntlers}), on Primal's own shape, on anything humanoid that wears it. */
public final class HelmetAntlersLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	private static final RenderStateDataKey<HelmetAntlers> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:helmet_antlers");
	private static final ModelPart SHAPE = shape().bakeRoot();

	private HelmetAntlersLayer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static HelmetAntlersLayer<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new HelmetAntlersLayer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: what's fixed to {@code entity}'s helmet, or nothing. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, entity.getItemBySlot(EquipmentSlot.HEAD).get(PrimalDeer.HELMET_ANTLERS));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		@Nullable HelmetAntlers antlers = state.getData(KEY);
		HumanoidModel<S> model = this.getParentModel();
		if (antlers == null || state.isInvisible || !model.head.visible) {
			return;
		}
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		if (McaCompat.LOADED) {
			RankCrests.mcaHead(model, state, poseStack);
		} else {
			model.head.translateAndRotate(poseStack);
		}
		one(poseStack, collector, lightCoords, state, "right", antlers.right());
		one(poseStack, collector, lightCoords, state, "left", antlers.left());
		poseStack.popPose();
	}

	private static void one(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidRenderState state, String side, String coat) {
		if (!coat.isEmpty()) {
			collector.submitModelPart(SHAPE.getChild(side), poseStack, RenderTypes.entityCutout(JaymosKingdoms.id("textures/entity/primal/helmet/" + coat + "_antler.png")),
				light, OverlayTexture.NO_OVERLAY, null);
		}
	}

	private static LayerDefinition shape() {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("right", CubeListBuilder.create().texOffs(42, 13).addBox(-0.5F, -1.0F, -0.5F, 1.0F, 1.0F, 2.0F)
			.texOffs(0, 21).addBox(-10.0F, -8.0F, -0.5F, 11.0F, 7.0F, 7.0F), PartPose.offsetAndRotation(-3.4F, -7.9F, -1.0F, -0.0117F, 0.2615F, 0.0421F));
		mesh.getRoot().addOrReplaceChild("left", CubeListBuilder.create().texOffs(42, 13).mirror().addBox(-0.5F, -1.0F, -0.5F, 1.0F, 1.0F, 2.0F)
			.texOffs(0, 21).addBox(-1.0F, -8.0F, -0.5F, 11.0F, 7.0F, 7.0F), PartPose.offsetAndRotation(3.4F, -7.9F, -1.0F, -0.0117F, -0.2615F, -0.0421F));
		return LayerDefinition.create(mesh, 64, 64);
	}
}
