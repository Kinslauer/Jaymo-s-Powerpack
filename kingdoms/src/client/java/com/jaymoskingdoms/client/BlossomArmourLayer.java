package com.jaymoskingdoms.client;

import com.jaymoskingdoms.BlossomArmour;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.bb.BbModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemStack;

/** A single layer for the whole catalogue. Colour variants share their baked geometry. */
final class BlossomArmourLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	private static final Map<String, String> LIMBS = Map.of("head", "head", "body", "body", "rightArm", "right_arm",
		"leftArm", "left_arm", "rightLeg", "right_leg", "leftLeg", "left_leg");
	private static final Map<String, BbModel> MESHES = new HashMap<>();
	private final Map<String, Fitted> models = new HashMap<>();

	BlossomArmourLayer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, S state, float yaw, float pitch) {
		draw(state.headEquipment, pose, collector, light, state);
		draw(state.chestEquipment, pose, collector, light, state);
		draw(state.feetEquipment, pose, collector, light, state);
		draw(state.legsEquipment, pose, collector, light, state);
	}

	private void draw(ItemStack stack, PoseStack pose, SubmitNodeCollector collector, int light, S state) {
		if (stack.isEmpty()) return;
		var look = BlossomArmour.LOOKS.get(stack.getItem());
		if (look == null) return;
		Fitted model = models.get(look.model());
		if (model == null) {
			BbModel mesh = MESHES.computeIfAbsent(look.model(), name -> BbModel.load(JaymosKingdoms.MOD_ID, "blossom/" + name));
			model = new Fitted(ReverentLayer.skeleton(mesh, LIMBS), this::getParentModel, look);
			models.put(look.model(), model);
		}
		collector.submitModel(model, state, pose, RenderTypes.armorCutoutNoCull(look.texture()), light,
			OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		var dye = look.dyed() == null ? null : stack.get(DataComponents.DYED_COLOR);
		if (dye != null) {
			// the cloth of it again in its dye, over the plain
			collector.order(1).submitModel(model, state, pose, RenderTypes.armorCutoutNoCull(look.dyed()), light,
				OverlayTexture.NO_OVERLAY, ARGB.opaque(dye.rgb()), null, state.outlineColor);
		}
	}

	private static final class Fitted extends WornModel {
		private final Supplier<HumanoidModel<?>> parent;
		private final BlossomArmour.Look look;

		Fitted(ModelPart root, Supplier<HumanoidModel<?>> parent, BlossomArmour.Look look) {
			super(root, parent);
			this.parent = parent;
			this.look = look;
		}

		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public void setupAnim(HumanoidRenderState state) {
			HumanoidModel wearer = parent.get();
			HumanoidModel<?> posed = ArmourFit.posed(state, wearer);
			if (posed == wearer) {
				super.setupAnim(state);
			} else {
				resetPose();
				copyPose(posed, this);
			}
			float scale = ArmourFit.headScale(posed);
			head.xScale *= scale;
			head.yScale *= scale;
			head.zScale *= scale;
			if (look.overChest()) {
				float extra = ArmourFit.breasts(posed);
				body.zScale *= 1 + extra * 0.35F;
				body.z -= extra;
			}
			if (state instanceof AvatarRenderState avatar && BodyFit.slim(wearer, avatar)) {
				rightArm.xScale *= 0.8F;
				leftArm.xScale *= 0.8F;
			}
		}
	}
}
