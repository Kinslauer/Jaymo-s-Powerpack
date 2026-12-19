package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KarmaMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Your deeds show on you (Andy's pick A1; the server's {@link KarmaMarks#MARKS}): Karma's three weights and an impure
 * life's coarseness, each drawn over the skin of the face and hands in its own colours and marks (textures from
 * {@code tools/gen_karma_marks.py}), fainter at the first stage and full at the third. A mixed life wears every one of
 * them at once. Everyone sees them, and so do you in third person; in first person, on your own hands
 * ({@link #firstPersonHand}). A full mask (or the symbiote's suit) hides them, as it hides the blight's greying.
 */
public final class KarmaLook extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** On a marked player's render state: their marks ({@link KarmaMarks#MARKS}). */
	static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:karma_look");

	/** Each mark's texture, by the bit it's kept at ({@link KarmaMarks#LIGHT}, {@code BLOOD}, {@code MALICE}, {@code COARSE}). */
	static final int[] WHICH = {KarmaMarks.LIGHT, KarmaMarks.BLOOD, KarmaMarks.MALICE, KarmaMarks.COARSE};
	static final Identifier[] TEXTURES = {texture("light"), texture("blood"), texture("malice"), texture("coarse")};
	/** How strongly each stage shows (a share of the texture's own see-through-ness). */
	static final float[] STRENGTH = {0.0F, 0.4F, 0.7F, 1.0F};
	/** The hands' shell over the skin, so the marks don't flicker with it. */
	static final float SHELL = 0.01F;
	private static final PlayerModel[] HANDS = new PlayerModel[2];

	private KarmaLook(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	private static Identifier texture(String name) {
		return JaymosKingdoms.id("textures/entity/karma/" + name + ".png");
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new KarmaLook(avatar));
			}
		});
	}

	/** From the living renderer's extractRenderState: a marked player's marks. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Integer marks = entity instanceof Player ? entity.getAttached(KarmaMarks.MARKS) : null;
		state.setData(KEY, marks == null || marks == 0 ? null : marks);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Integer marks = state.getData(KEY);
		if (marks == null || state.isInvisible || PowersCover.face(state)) {
			return;
		}
		// (on MCA's own skin body and pose, like the vampire's pallor: VampireLooks#skinBody)
		PlayerModel model = VampireLooks.skinBody(this.getParentModel());
		for (int i = 0; i < WHICH.length; i++) {
			int stage = marks >> WHICH[i] & 3;
			if (stage > 0) {
				collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(TEXTURES[i]), lightCoords, OverlayTexture.NO_OVERLAY,
					ARGB.white(STRENGTH[stage]), null, state.outlineColor);
			}
		}
	}

	/** (KarmaHandMixin) Your marks over your own first-person arm. */
	public static void firstPersonHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		LocalPlayer player = Minecraft.getInstance().player;
		Integer marks = player == null ? null : player.getAttached(KarmaMarks.MARKS);
		if (marks == null || marks == 0 || player.isInvisible()) {
			return;
		}
		// (your arm as it's drawn: MCA's villager arm, when it draws your hand, is wide whatever your skin)
		boolean slim = BodyFit.slimHand(player, arm, arm == source.rightArm);
		int s = slim ? 1 : 0;
		if (HANDS[s] == null) {
			HANDS[s] = new PlayerModel(LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(SHELL), slim), 64, 64).bakeRoot(), slim);
		}
		ModelPart part = arm == source.rightArm ? HANDS[s].rightArm : HANDS[s].leftArm;
		part.loadPose(arm.storePose());
		part.xScale = arm.xScale;
		part.yScale = arm.yScale;
		part.zScale = arm.zScale;
		part.visible = true;
		for (int i = 0; i < WHICH.length; i++) {
			int stage = marks >> WHICH[i] & 3;
			if (stage > 0) {
				collector.order(1).submitModelPart(part, poseStack, RenderTypes.entityTranslucent(TEXTURES[i]), light, OverlayTexture.NO_OVERLAY, null,
					ARGB.white(STRENGTH[stage]));
			}
		}
	}
}
