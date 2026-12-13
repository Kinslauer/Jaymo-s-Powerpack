package com.jaymospowers.client.implant;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.costume.CostumeModels;
import com.jaymospowers.implant.ImplantKind;
import com.jaymospowers.implant.ImplantSlot;
import com.jaymospowers.implant.Implants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Brass implants drawn on the player ({@link Implants#SHOWN}): an eyepiece over the right eye, a bracer on the forearm for
 * an arm part (blades, mortar or key, each its own look), and a geared column down the back for the escapement. Each is
 * drawn in its finish's colour ({@link com.jaymospowers.implant.Finish}) over a pale texture ({@code tools/gen_implants.py}),
 * worn the way {@code ProstheticLayer}'s limbs are, so it takes the body's pose.
 */
public final class ImplantLayer {
	/** On a living body's render state: what's fitted, as {@link Implants#shown} packs it. */
	public static final RenderStateDataKey<Long> KEY = RenderStateDataKey.create(() -> "jaymospowers:implants");
	private static final String PIECE = "implant";
	/** The slots drawn, in the order of {@link Worn}'s models. */
	private static final ImplantSlot[] DRAWN = {ImplantSlot.EYES, ImplantSlot.RIGHT_ARM, ImplantSlot.LEFT_ARM, ImplantSlot.SPINE};

	private ImplantLayer() {
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof PlayerModel) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	/** From every living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, EntityRenderState state) {
		long shown = Implants.shown(entity);
		state.setData(KEY, shown == 0L ? null : shown);
	}

	private static Identifier texture(ImplantKind kind) {
		return JaymosPowers.id("textures/entity/implant/" + kind.id + ".png");
	}

	/** The model for one drawn slot ({@link #DRAWN}): only that piece. */
	private static LayerDefinition piece(int drawn, boolean slimArms) {
		MeshDefinition mesh = CostumeModels.bareBones(slimArms);
		PartDefinition root = mesh.getRoot();
		float arm = slimArms ? 3.0F : 4.0F;
		switch (DRAWN[drawn]) {
			// a round lens over the right eye, and its strap round the head
			case EYES -> root.getChild("head").addOrReplaceChild(PIECE, CubeListBuilder.create()
				.texOffs(0, 0).addBox(-3.6F, -5.6F, -4.8F, 3.2F, 3.2F, 1.0F)
				.texOffs(0, 16).addBox(-4.3F, -6.0F, -4.3F, 8.6F, 1.0F, 8.6F), PartPose.ZERO);
			// a bracer round the forearm (an arm hangs from its shoulder, -2 to 10; the right one's inner side at x 1, the left's at -1)
			case RIGHT_ARM -> root.getChild("right_arm").addOrReplaceChild(PIECE, CubeListBuilder.create().texOffs(0, 0)
				.addBox(0.6F - arm, 3.5F, -2.4F, arm + 0.8F, 6.0F, 4.8F), PartPose.ZERO);
			case LEFT_ARM -> root.getChild("left_arm").addOrReplaceChild(PIECE, CubeListBuilder.create().texOffs(0, 0)
				.addBox(-1.4F, 3.5F, -2.4F, arm + 0.8F, 6.0F, 4.8F), PartPose.ZERO);
			// a geared column down the spine, on the back
			default -> root.getChild("body").addOrReplaceChild(PIECE, CubeListBuilder.create().texOffs(0, 0)
				.addBox(-1.5F, 0.5F, 2.0F, 3.0F, 11.0F, 1.5F), PartPose.ZERO);
		}
		return LayerDefinition.create(mesh, 32, 32);
	}

	/** One renderer's worn models, one a drawn slot, for wide arms and slim. */
	private static final class Worn {
		private final PlayerModel[] wide = new PlayerModel[DRAWN.length], slim = new PlayerModel[DRAWN.length];
		private final java.util.function.Supplier<PlayerModel> wearer;

		Worn(java.util.function.Supplier<PlayerModel> wearer) {
			this.wearer = wearer;
		}

		PlayerModel get(int drawn, boolean slimArms) {
			PlayerModel[] models = slimArms ? this.slim : this.wide;
			if (models[drawn] == null) {
				models[drawn] = CostumeModels.worn(piece(drawn, slimArms), slimArms, this.wearer, (model, state) -> show(model));
			}
			return models[drawn];
		}
	}

	/** Each worn model has the one piece: shown, on its bone. */
	private static void show(PlayerModel model) {
		for (ModelPart bone : new ModelPart[] {model.head, model.body, model.rightArm, model.leftArm}) {
			if (bone.hasChild(PIECE)) {
				bone.getChild(PIECE).visible = true;
				bone.visible = true;
			}
		}
	}

	private static long shown(LivingEntityRenderState living) {
		Long data = living.getData(KEY);
		return data == null || living.isInvisible ? 0L : data;
	}

	static final class Layer<S extends LivingEntityRenderState> extends RenderLayer<S, EntityModel<S>> {
		private @Nullable Worn worn;

		Layer(RenderLayerParent<S, EntityModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S living, float yRot, float xRot) {
			long shown = shown(living);
			if (shown == 0L || !(living instanceof AvatarRenderState state) || !(this.getParentModel() instanceof PlayerModel parent)) {
				return;
			}
			if (this.worn == null) {
				this.worn = new Worn(() -> (PlayerModel)this.getParentModel());
			}
			CostumeModels.wear(state, parent);
			boolean slimArms = CostumeModels.slim(parent, state);
			for (int d = 0; d < DRAWN.length; d++) {
				int bits = (int)(shown >> 8 * DRAWN[d].ordinal() & 0xFF);
				ImplantKind kind = ImplantKind.byIndex((bits & 0xF) - 1);
				if (kind == null) {
					continue;
				}
				int colour = 0xFF000000 | com.jaymospowers.implant.Finish.byIndex(bits >> 4 & 0xF).colour;
				renderColoredCutoutModel(this.worn.get(d, slimArms), texture(kind), poseStack, collector, lightCoords, state, colour, 1);
			}
		}
	}
}
