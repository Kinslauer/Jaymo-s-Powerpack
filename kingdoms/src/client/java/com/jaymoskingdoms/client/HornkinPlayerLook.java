package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.client.nether.HornkinModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-11, Hornkin body b2) A Hornkin player's bull head: the muzzle with its ring and the swept horns and ears of
 * the Hornkin mob ({@link HornkinModel#addBullHead}, the same boxes and the warrior's skin), real model parts over their own
 * face, on the vanilla body and on the MCA body alike (one layer on every humanoid renderer, drawn on MCA's skin body when MCA
 * draws it, as {@link FaceParts} and {@link BeastParts} are). The brute's size is the body's scale attribute, not drawn here.
 * Hidden under a helmet or a hood, a mask or costume ({@link PowersCover}), and on the invisible.
 * <p>
 * The figure of you on MCA's creator and the life story ({@link EditorFigure}) wears it when you are Hornkin, or while
 * {@link #preview} is set (the life story sets it while it shows the Hornkin road).
 */
public final class HornkinPlayerLook {
	/** Set while a screen shows the Hornkin look on the editor figure before the blood is yours. */
	public static boolean preview;

	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/nether/warrior.png");
	static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:hornkin_head");
	private static @Nullable ModelPart head;

	private HornkinPlayerLook() {
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> create(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: whether {@code entity} wears the bull's head. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		boolean horned = false;
		if (entity instanceof Player player) {
			horned = Heritage.is(player, Heritage.Kind.HORNKIN);
		} else if (entity == EditorFigure.current()) {
			Player you = Minecraft.getInstance().player;
			horned = preview || VillagerHeritage.of(entity) == Heritage.Kind.HORNKIN || you != null && Heritage.is(you, Heritage.Kind.HORNKIN);
		}
		state.setData(KEY, horned ? Boolean.TRUE : null);
	}

	/** The head parts, baked the first time they're drawn: the mob's muzzle, ring, horns and ears, under a bare head part. */
	private static ModelPart head() {
		if (head == null) {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
			HornkinModel.addBullHead(root);
			head = LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("head");
		}
		return head;
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			// the head and arms as they'll be drawn, so the horns stay on them: gone from a body that lost them, at rest on a
			// severed head (LostParts; an MCA body copies its pose and what shows from this model)
			try (LostParts.Held held = LostParts.settle(this.getParentModel(), state)) {
				this.draw(poseStack, collector, lightCoords, state, yRot, xRot);
			}
		}

		private void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(KEY) == null || state.isInvisible || !state.headEquipment.isEmpty() || PowersCover.head(state)
				|| state instanceof AvatarRenderState && PowersCover.face(state)) {
				return;
			}
			HumanoidModel<S> model = this.getParentModel();
			HumanoidModel<?> posed = model;
			if (McaCompat.LOADED) {
				// on MCA's skin body, in the pose MCA gives it
				HumanoidModel<?> mca = model instanceof PlayerModel player ? McaLookModels.playerMarks(player) : McaLookModels.marks(model);
				if (mca != null) {
					posed = mca;
				}
			}
			if (!posed.head.visible) {
				return;
			}
			poseStack.pushPose();
			posed.head.translateAndRotate(poseStack);
			collector.order(1).submitModelPart(head(), poseStack, RenderTypes.entityCutout(SKIN), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			poseStack.popPose();
		}
	}
}
