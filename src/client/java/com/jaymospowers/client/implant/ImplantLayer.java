package com.jaymospowers.client.implant;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.costume.CostumeModels;
import com.jaymospowers.client.power.web.FirstPersonCompat;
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
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Brass implants drawn on the player, and on townsfolk, guards and raiders that wear them ({@link Implants#SHOWN}): an eyepiece over the right eye, a bracer on the forearm for
 * an arm part (blades, mortar or key, each its own look), and a geared column down the back for the escapement. Each is
 * drawn in its finish's colour ({@link com.jaymospowers.implant.Finish}) over a pale texture ({@code tools/gen_implants.py}),
 * worn the way {@code ProstheticLayer}'s limbs are, so it takes the body's pose.
 */
public final class ImplantLayer {
	/** On a living body's render state: what's fitted, as {@link Implants#shown} packs it. */
	public static final RenderStateDataKey<Long> KEY = RenderStateDataKey.create(() -> "jaymospowers:implants");
	/** On a living body's render state: which arms have spring blades out (1 the right, 2 the left), or null. */
	public static final RenderStateDataKey<Integer> BLADES_OUT = RenderStateDataKey.create(() -> "jaymospowers:implant_blades_out");
	/** The steel of the spring blades themselves (their bracer takes the finish). */
	private static final int STEEL = 0xFFD3D9DE;
	/** Worn models past {@link #DRAWN}: the right arm's blades out, then the left's. */
	private static final int RIGHT_BLADES = 4, LEFT_BLADES = 5, MODELS = 6;
	/** First person: the worn models for your own hands, built on the avatar renderer's model. */
	private static @Nullable Worn hands;
	private static final String PIECE = "implant";
	/** The slots drawn, in the order of {@link Worn}'s models. */
	private static final ImplantSlot[] DRAWN = {ImplantSlot.EYES, ImplantSlot.RIGHT_ARM, ImplantSlot.LEFT_ARM, ImplantSlot.SPINE};

	private ImplantLayer() {
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			// players, and anyone drawn on a body with a head and a trunk: townsfolk, guards, pirates, illagers
			ModelPart root = renderer.getModel().root();
			if (renderer.getModel() instanceof PlayerModel || root.hasChild("head") && root.hasChild("body")) {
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
		int out = shown == 0L ? 0 : bladesOut(entity);
		state.setData(BLADES_OUT, out == 0 ? null : out);
	}

	/**
	 * Which of {@code entity}'s arms have their spring blades out (1 the right, 2 the left): blades fitted there, that
	 * arm's hand empty, and its owner in combat mode (or a mob fighting).
	 */
	static int bladesOut(LivingEntity entity) {
		if (!Boolean.TRUE.equals(entity.getAttached(com.jaymospowers.combat.CombatStance.MODE))) {
			return 0;
		}
		boolean rightMain = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		int out = 0;
		if (Implants.shownKind(entity, ImplantSlot.RIGHT_ARM) == ImplantKind.BLADES
			&& (rightMain ? entity.getMainHandItem() : entity.getOffhandItem()).isEmpty()) {
			out |= 1;
		}
		if (Implants.shownKind(entity, ImplantSlot.LEFT_ARM) == ImplantKind.BLADES
			&& (rightMain ? entity.getOffhandItem() : entity.getMainHandItem()).isEmpty()) {
			out |= 2;
		}
		return out;
	}

	private static Identifier texture(ImplantKind kind) {
		return JaymosPowers.id("textures/entity/implant/" + kind.id + ".png");
	}

	/** The model for one drawn slot ({@link #DRAWN}), or an arm's blades out ({@link #RIGHT_BLADES}): only that piece. */
	private static LayerDefinition piece(int drawn, boolean slimArms) {
		MeshDefinition mesh = CostumeModels.bareBones(slimArms);
		PartDefinition root = mesh.getRoot();
		float arm = slimArms ? 3.0F : 4.0F;
		if (drawn >= DRAWN.length) {
			// three thin blades out past the fist, on the back of the forearm (the arm's middle: the right's at 1 - arm/2, the left's at arm/2 - 1)
			boolean right = drawn == RIGHT_BLADES;
			float mid = right ? 1.0F - arm / 2.0F : arm / 2.0F - 1.0F;
			CubeListBuilder blades = CubeListBuilder.create();
			for (int b = -1; b <= 1; b++) {
				blades.texOffs(0, 0).addBox(mid - 0.15F, 7.0F, b * 1.3F - 0.45F, 0.3F, b == 0 ? 10.0F : 9.0F, 0.9F);
			}
			root.getChild(right ? "right_arm" : "left_arm").addOrReplaceChild(PIECE, blades, PartPose.ZERO);
			return LayerDefinition.create(mesh, 32, 32);
		}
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
		private final PlayerModel[] wide = new PlayerModel[MODELS], slim = new PlayerModel[MODELS];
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

	/**
	 * First person, after the game draws your arm (the avatar renderer's renderHand): that arm's bracer, and its blades
	 * if they're out.
	 */
	public static void firstPersonHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		if (player == null || player.isInvisible()) {
			return;
		}
		boolean right = arm == source.rightArm;
		ImplantSlot slot = right ? ImplantSlot.RIGHT_ARM : ImplantSlot.LEFT_ARM;
		ImplantKind kind = Implants.shownKind(player, slot);
		if (kind == null) {
			return;
		}
		if (hands == null) {
			hands = new Worn(() -> source);
		}
		// (your arm as it's drawn: MCA's villager arm, when it draws your hand, is wide whatever your skin)
		boolean slimArms = com.jaymospowers.client.BodyFit.slimHand(player, arm, right);
		int colour = 0xFF000000 | Implants.shownFinish(player, slot).colour;
		handPiece(hands.get(right ? 1 : 2, slimArms), right, arm, poseStack, collector, light, texture(kind), colour);
		if ((bladesOut(player) & (right ? 1 : 2)) != 0) {
			handPiece(hands.get(right ? RIGHT_BLADES : LEFT_BLADES, slimArms), right, arm, poseStack, collector, light, texture(ImplantKind.BLADES), STEEL);
		}
	}

	/** Draws {@code model}'s arm piece posed as {@code arm} is. */
	private static void handPiece(PlayerModel model, boolean right, ModelPart arm, PoseStack poseStack, SubmitNodeCollector collector, int light,
		Identifier texture, int colour) {
		ModelPart bone = right ? model.rightArm : model.leftArm;
		if (!bone.hasChild(PIECE)) {
			return;
		}
		bone.loadPose(arm.storePose());
		bone.visible = true;
		bone.getChild(PIECE).visible = true;
		collector.submitModelPart(bone, poseStack, net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(texture), light,
			net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, null, colour);
	}

	private static long shown(LivingEntityRenderState living) {
		Long data = living.getData(KEY);
		return data == null || living.isInvisible ? 0L : data;
	}

	/** Each drawn slot's piece alone, at its bone's pivot, for bodies that aren't a player's ({@link #onBones}). */
	private static final ModelPart[] BARE = new ModelPart[DRAWN.length];
	/** The bone each drawn slot's piece hangs from. */
	private static final String[] BONES = {"head", "right_arm", "left_arm", "body"};

	private static ModelPart bare(int drawn) {
		if (BARE[drawn] == null) {
			ModelPart worn = piece(drawn, false).bakeRoot().getChild(BONES[drawn]).getChild(PIECE);
			BARE[drawn] = worn;
		}
		return BARE[drawn];
	}

	/**
	 * (Dege's "folk: many") The parts on a body that isn't a player's (townsfolk, guards, pirates, illagers): each piece drawn
	 * on its bone of the body's own model as it stands now, a bone that isn't drawn (an illager's folded arms) left bare.
	 */
	static void onBones(PoseStack poseStack, SubmitNodeCollector collector, int light, long shown, ModelPart root) {
		for (int d = 0; d < DRAWN.length; d++) {
			int bits = (int)(shown >> 8 * DRAWN[d].ordinal() & 0xFF);
			ImplantKind kind = ImplantKind.byIndex((bits & 0xF) - 1);
			if (kind == null || !root.hasChild(BONES[d])) {
				continue;
			}
			ModelPart bone = root.getChild(BONES[d]);
			if (!bone.visible) {
				continue;
			}
			int colour = 0xFF000000 | com.jaymospowers.implant.Finish.byIndex(bits >> 4 & 0xF).colour;
			poseStack.pushPose();
			root.translateAndRotate(poseStack);
			bone.translateAndRotate(poseStack);
			collector.submitModelPart(bare(d), poseStack, RenderTypes.entityCutout(texture(kind)), light, OverlayTexture.NO_OVERLAY, null, colour);
			poseStack.popPose();
		}
	}

	static final class Layer<S extends LivingEntityRenderState> extends RenderLayer<S, EntityModel<S>> {
		private @Nullable Worn worn;

		Layer(RenderLayerParent<S, EntityModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S living, float yRot, float xRot) {
			long shown = shown(living);
			if (shown == 0L) {
				return;
			}
			if (!(living instanceof AvatarRenderState state) || !(this.getParentModel() instanceof PlayerModel parent)) {
				onBones(poseStack, collector, lightCoords, shown, this.getParentModel().root());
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
				if (kind == null || DRAWN[d] == ImplantSlot.EYES && (!parent.head.visible || FirstPersonCompat.isCameraBody(state))) {
					continue;
				}
				int colour = 0xFF000000 | com.jaymospowers.implant.Finish.byIndex(bits >> 4 & 0xF).colour;
				renderColoredCutoutModel(this.worn.get(d, slimArms), texture(kind), poseStack, collector, lightCoords, state, colour, 1);
			}
			Integer out = state.getData(BLADES_OUT);
			if (out != null) {
				Identifier blades = texture(ImplantKind.BLADES);
				if ((out & 1) != 0) {
					renderColoredCutoutModel(this.worn.get(RIGHT_BLADES, slimArms), blades, poseStack, collector, lightCoords, state, STEEL, 1);
				}
				if ((out & 2) != 0) {
					renderColoredCutoutModel(this.worn.get(LEFT_BLADES, slimArms), blades, poseStack, collector, lightCoords, state, STEEL, 1);
				}
			}
		}
	}
}
