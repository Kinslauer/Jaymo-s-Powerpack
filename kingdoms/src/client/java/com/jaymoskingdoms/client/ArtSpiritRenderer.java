package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ArtSpirit;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.bb.BbModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Draws a Sorcerer's summoned spirit ({@link ArtSpirit}; RPG classes patch 8), each element's in a body of its own, lit from
 * within: the fire spirit, the frost wraith, the storm hawk, the dawn wisp, the grave shade, the blood fiend and the wild sprite.
 * Each hovers in its own way ("idle") and moves as it does its element's work ("act"). The models, their skins and their
 * movements are {@code tools/rpg_art/spirits.py}'s.
 */
public final class ArtSpiritRenderer extends MobRenderer<ArtSpirit, ArtSpiritRenderer.State, ArtSpiritRenderer.Model> {
	/** Each element's body, by the name of its model. */
	private static final Map<String, String> BODIES = Map.of("fire", "fire_spirit", "ice", "frost_wraith", "lightning", "storm_hawk",
		"restoration", "dawn_wisp", "death", "grave_shade", "blood", "blood_fiend", "wild", "wild_sprite");
	/** The body of an element with none of its own. */
	private static final String OTHER = "fire";
	/** How big they are drawn, their shadow, and how much of their look up or down the head takes. */
	static final float SCALE = 0.8F, SHADOW = 0.3F, NOD = 0.6F;

	private final Map<String, Model> models = new HashMap<>();

	/** Which body, how far through its blow (0 to 1), and its own place in its hovering. */
	public static final class State extends LivingEntityRenderState {
		String element = OTHER;
		float act;
		int id;
	}

	public ArtSpiritRenderer(EntityRendererProvider.Context context) {
		super(context, load(OTHER), SHADOW);
		this.models.put(OTHER, this.model);
	}

	private static Model load(String element) {
		return new Model(BbModel.load(JaymosKingdoms.MOD_ID, BODIES.get(element)));
	}

	private Model of(String element) {
		return this.models.computeIfAbsent(BODIES.containsKey(element) ? element : OTHER, ArtSpiritRenderer::load);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ArtSpirit spirit, State state, float partialTick) {
		super.extractRenderState(spirit, state, partialTick);
		state.element = spirit.element();
		state.act = spirit.getSwingAnimation(partialTick);
		state.id = spirit.getId();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		this.model = of(state.element);
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		poseStack.scale(SCALE, SCALE, SCALE);
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return of(state.element).bb.texture;
	}

	@Override
	protected int getBlockLightLevel(ArtSpirit spirit, BlockPos pos) {
		return 15;
	}

	static final class Model extends EntityModel<State> {
		private final BbModel bb;

		Model(BbModel bb) {
			super(bb.root);
			this.bb = bb;
		}

		@Override
		public void setupAnim(State state) {
			super.setupAnim(state);
			// (two called together don't hover in step)
			this.bb.play("idle", state.ageInTicks / 20.0F + (state.id & 7) * 0.31F, 1.0F);
			if (state.act > 0.0F) {
				this.bb.play("act", state.act * this.bb.length("act"), 1.0F);
			}
			this.bb.part("head").xRot += state.xRot * NOD * Mth.DEG_TO_RAD;
		}
	}
}
