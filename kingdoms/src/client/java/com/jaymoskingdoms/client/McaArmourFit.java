package com.jaymoskingdoms.client;

import net.conczin.mca.client.model.PlayerArmorExtendedModel;
import net.conczin.mca.client.render.VillagerStateHolder;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.jspecify.annotations.Nullable;

/**
 * The MCA side of {@link ArmourFit}: a body MCA draws (MCA's villagers and every player with its villager look) as MCA
 * draws armour on it ({@code MixinHumanoidArmorLayer}): MCA's armour model, set up from the state, which takes MCA's
 * captured pose, the wearer's head size and breasts. Only touched with MCA.
 */
final class McaArmourFit {
	private static @Nullable Fit fit;

	private McaArmourFit() {
	}

	/** MCA's armour model set up for {@code state} when MCA draws that body; null for any other body. */
	static @Nullable PlayerArmorExtendedModel<?> model(HumanoidRenderState state) {
		if (!(state instanceof VillagerStateHolder holder) || !holder.mca$isGeneticsRendererActive()) {
			return null;
		}
		if (fit == null) {
			fit = new Fit(LayerDefinition.create(mesh(), 64, 32).bakeRoot());
		}
		fit.setupAnim(state);
		return fit;
	}

	/** {@code model}'s head size (MCA scales the head about the neck by it). */
	static float head(HumanoidModel<?> model) {
		return model instanceof PlayerArmorExtendedModel<?> m ? m.getDimensions().getHead() : 1.0F;
	}

	/** {@code model}'s breast size as MCA draws it (0 without breasts, or with MCA's breasts turned off). */
	static float breasts(HumanoidModel<?> model) {
		if (!net.conczin.mca.Config.getInstance().enableBoobs || !(model instanceof PlayerArmorExtendedModel<?> m) || !m.breasts.visible
			|| !m.body.visible) {
			return 0.0F;
		}
		return m.getBreastSize() * m.getDimensions().getBreasts();
	}

	/** Where {@code model}'s breasts part sits, from MCA's setup for the wearer. */
	static @Nullable PartPose breastPose(HumanoidModel<?> model) {
		return model instanceof PlayerArmorExtendedModel<?> m ? m.breasts.storePose() : null;
	}

	/** A plain humanoid with MCA's breasts part (its armour model needs the part); only its pose is ever used. */
	private static MeshDefinition mesh() {
		MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
		mesh.getRoot().addOrReplaceChild("breasts", CubeListBuilder.create().texOffs(18, 21)
			.addBox(-3.25F, -1.25F, -1.5F, 6.0F, 3.0F, 3.0F, CubeDeformation.NONE), PartPose.ZERO);
		return mesh;
	}

	private static final class Fit extends PlayerArmorExtendedModel<net.minecraft.world.entity.LivingEntity> {
		Fit(ModelPart root) {
			super(root);
		}
	}
}
