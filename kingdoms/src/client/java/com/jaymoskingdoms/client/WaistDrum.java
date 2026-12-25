package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Drummers;
import com.jaymoskingdoms.SquadCalls;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/**
 * A drummer's drum ({@link Drummers}; Andy, 2026-12-23: "drum slung at the waist, played with two bones"): a squat wooden
 * drum hung in front of the belt, tipped up toward the hands, with a hide head and a strap over the shoulder. It is built
 * here from boxes and wears the game's own textures (a barrel's staves, a mushroom stem's pale skin for the hide, dark
 * leather-brown wool for the strap), so there is no painted art of ours in it.
 * <p>An illager hit squad's drummer ({@link SquadCalls}) wears the same drum over his robe ({@link IllagerLayer}).
 */
public final class WaistDrum {
	/** The shell, its head and its strap: vanilla block textures. */
	static final Identifier SHELL = Identifier.withDefaultNamespace("textures/block/barrel_side.png"),
		HIDE = Identifier.withDefaultNamespace("textures/block/mushroom_stem.png"), STRAP = Identifier.withDefaultNamespace("textures/block/brown_wool.png");
	/** The drum: across, tall, deep (model pixels); where its middle hangs on the body (down from the neck, out in front), and its tilt (radians). */
	static final float WIDE = 7.0F, TALL = 5.0F, DEEP = 6.0F, DOWN = 10.5F, OUT = -5.2F, TILT = -0.35F;

	/** On a render state: it carries a drum. */
	static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "jaymoskingdoms:waist_drum");

	private static ModelPart shell, hide, strap;

	private WaistDrum() {
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?> && !(renderer instanceof net.minecraft.client.renderer.entity.player.AvatarRenderer<?>)) {
				helper.register(layer(renderer));
			} else if (renderer.getModel() instanceof IllagerModel<?>) {
				helper.register(illagerLayer(renderer));
			}
		});
	}

	/** From the living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(WORN, Drummers.is(entity) || SquadCalls.drummer(entity) ? Boolean.TRUE : null);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static IllagerLayer<?> illagerLayer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new IllagerLayer((RenderLayerParent) renderer);
	}

	/** One box, its texture spread once over its unfolded faces. */
	private static ModelPart box(float x, float y, float z, float w, float h, float d, PartPose pose) {
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("box", CubeListBuilder.create().texOffs(0, 0).addBox(x, y, z, w, h, d), pose);
		return LayerDefinition.create(mesh, Math.round(2.0F * (w + d)), Math.round(d + h)).bakeRoot();
	}

	private static void build() {
		PartPose hang = PartPose.offsetAndRotation(0.0F, DOWN, OUT, TILT, 0.0F, 0.0F);
		shell = box(-WIDE / 2.0F, -TALL / 2.0F, -DEEP / 2.0F, WIDE, TALL, DEEP, hang);
		// (the head sits a hair proud of the shell's top, a little inside its rim)
		hide = box(-WIDE / 2.0F + 0.5F, -TALL / 2.0F - 0.4F, -DEEP / 2.0F + 0.5F, WIDE - 1.0F, 0.5F, DEEP - 1.0F, hang);
		// (the strap: from the drum's near edge up over the right shoulder)
		strap = box(-0.5F, -0.2F, -0.5F, 1.0F, 11.0F, 0.4F, PartPose.offsetAndRotation(-2.2F, 0.2F, -2.5F, 0.0F, 0.0F, -0.42F));
	}

	/**
	 * The drum, drawn where {@code poseStack} is a player model's body (its neck the origin, down the way y grows): for a
	 * body that isn't a player model's (a film's actor).
	 */
	public static void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords) {
		if (shell == null) {
			build();
		}
		collector.order(1).submitModelPart(shell, poseStack, RenderTypes.entityCutout(SHELL), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
		collector.order(1).submitModelPart(hide, poseStack, RenderTypes.entityCutout(HIDE), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
		collector.order(1).submitModelPart(strap, poseStack, RenderTypes.entityCutout(STRAP), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(WORN) == null || state.isInvisible || QuiverLayer.severedPart(state)) {
				return;
			}
			HumanoidModel<S> model = this.getParentModel();
			if (!model.body.visible) {
				return;
			}
			if (shell == null) {
				build();
			}
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.body.translateAndRotate(poseStack);
			collector.order(1).submitModelPart(shell, poseStack, RenderTypes.entityCutout(SHELL), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			collector.order(1).submitModelPart(hide, poseStack, RenderTypes.entityCutout(HIDE), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			collector.order(1).submitModelPart(strap, poseStack, RenderTypes.entityCutout(STRAP), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			poseStack.popPose();
		}
	}

	/**
	 * The drum on an illager: his body hangs from the neck like a player's, but is a pixel deeper and wears a robe half a
	 * pixel over it, so the drum hangs that much farther out.
	 */
	static final class IllagerLayer<S extends IllagerRenderState> extends RenderLayer<S, IllagerModel<S>> {
		/** How much farther out than on a player's body (model pixels). */
		static final float ROBE = 1.5F;

		IllagerLayer(RenderLayerParent<S, IllagerModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.getData(WORN) == null || state.isInvisible) {
				return;
			}
			ModelPart root = this.getParentModel().root();
			if (!root.hasChild("body") || !root.getChild("body").visible) {
				return;
			}
			poseStack.pushPose();
			root.translateAndRotate(poseStack);
			root.getChild("body").translateAndRotate(poseStack);
			poseStack.translate(0.0F, 0.0F, -ROBE / 16.0F);
			WaistDrum.submit(poseStack, collector, lightCoords);
			poseStack.popPose();
		}
	}
}
