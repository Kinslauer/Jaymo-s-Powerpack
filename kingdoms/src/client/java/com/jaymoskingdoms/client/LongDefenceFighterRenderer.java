package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.longdefence.LongDefenceFighter;
import com.jaymoskingdoms.longdefence.LongDefenceFighter.Kind;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** Somebody at the long defence ({@link LongDefenceFighter}), in the skin the film of it gives them; an orc as our orcs are ({@link OrcSkins}). */
final class LongDefenceFighterRenderer extends HumanoidMobRenderer<LongDefenceFighter, LongDefenceFighterRenderer.State, HumanoidModel<LongDefenceFighterRenderer.State>> {
	static final class State extends HumanoidRenderState {
		Identifier skin = skin(Kind.SOLDIER, 0);
		boolean orc, slim;
	}

	private final HumanoidModel<State> wide = this.model, slim = body(true);

	private LongDefenceFighterRenderer(EntityRendererProvider.Context context) {
		super(context, body(false), 0.5F);
		this.addLayer(new HumanoidArmorLayer<>(this, ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), HumanoidModel::new),
			context.getEquipmentRenderer()));
		this.addLayer(new Features(this));
	}

	private static HumanoidModel<State> body(boolean slim) {
		return new HumanoidModel<>(LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot());
	}

	private static Identifier skin(Kind kind, int face) {
		return JaymosKingdoms.id(switch (kind) {
			case ORC -> "textures/entity/orc/grunt_" + Math.floorMod(face, OrcSkins.GRUNT_FACES) + ".png";
			case SOLDIER, WARRIOR -> "textures/entity/film/soldier_" + Math.floorMod(face, 3) + ".png";
			case QUIET -> "textures/entity/film/stranger.png";
			default -> "textures/entity/film/" + kind.name().toLowerCase(Locale.ROOT) + ".png";
		});
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(LongDefenceFighter one, State state, float partialTicks) {
		super.extractRenderState(one, state, partialTicks);
		state.skin = skin(one.kind(), one.face());
		state.orc = one.kind() == Kind.ORC;
		state.slim = one.kind() == Kind.THESSALY;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = state.slim ? this.slim : this.wide;
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return state.skin;
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		super.scale(state, poseStack);
		if (state.orc) {
			poseStack.scale(OrcSkins.BROAD, 1.0F, OrcSkins.BROAD);
		}
	}

	/** An orc's tusks, brow and ears. */
	private static final class Features extends RenderLayer<State, HumanoidModel<State>> {
		private final HumanoidModel<State> model = OrcSkins.features();

		Features(RenderLayerParent<State, HumanoidModel<State>> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, State state, float yRot, float xRot) {
			if (state.orc && !state.isInvisible) {
				coloredCutoutModelCopyLayerRender(this.model, state.skin, poseStack, collector, lightCoords, state, 0xFFFFFFFF, 1);
			}
		}
	}

	static void register() {
		EntityRenderers.register(LongDefenceFighter.TYPE, LongDefenceFighterRenderer::new);
	}
}
