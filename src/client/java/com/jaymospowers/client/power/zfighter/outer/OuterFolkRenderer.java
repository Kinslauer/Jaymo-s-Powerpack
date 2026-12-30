package com.jaymospowers.client.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.outer.OuterFolk;
import com.jaymospowers.power.zfighter.outer.OuterPeople;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

/** Draws the ten peoples, each in its own shape, and what of them glows. */
@Environment(EnvType.CLIENT)
public final class OuterFolkRenderer extends MobRenderer<OuterFolk, OuterFolkRenderer.State, OuterFolkModel> {
	static final class State extends LivingEntityRenderState {
		OuterPeople people = OuterPeople.VELARI;
		int look;
		float attack;
	}

	private static final Identifier[][] SKINS = new Identifier[OuterPeople.values().length][OuterFolk.LOOKS];
	private static final Identifier[] GLOWS = new Identifier[SKINS.length];

	static {
		for (OuterPeople people : OuterPeople.values()) {
			for (int i = 0; i < OuterFolk.LOOKS; i++) {
				SKINS[people.ordinal()][i] = JaymosPowers.id("textures/entity/outer_folk/" + people.key() + "_" + i + ".png");
			}
			GLOWS[people.ordinal()] = JaymosPowers.id("textures/entity/outer_folk/" + people.key() + "_glow.png");
		}
	}

	private final Map<String, OuterFolkModel> shapes;

	private OuterFolkRenderer(EntityRendererProvider.Context context) {
		this(context, OuterFolkModel.all());
	}

	private OuterFolkRenderer(EntityRendererProvider.Context context, Map<String, OuterFolkModel> shapes) {
		super(context, shapes.get(OuterPeople.VELARI.key()), 0.4F);
		this.shapes = shapes;
		this.addLayer(new RenderLayer<>(this) {
			@Override
			public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, State state, float yRot, float xRot) {
				if (!state.isInvisible) {
					collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.eyes(GLOWS[state.people.ordinal()]), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor);
				}
			}
		});
	}

	public static void init() {
		EntityRendererRegistry.register(OuterFolk.TYPE, OuterFolkRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return SKINS[state.people.ordinal()][state.look];
	}

	@Override
	public void extractRenderState(OuterFolk entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.people = entity.people();
		state.look = entity.look();
		state.attack = entity.getSwingAnimation(partialTicks);
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		// (one renderer for them all: the shape goes by whose they are)
		this.model = this.shapes.get(state.people.key());
		super.submit(state, poseStack, collector, camera);
	}
}
