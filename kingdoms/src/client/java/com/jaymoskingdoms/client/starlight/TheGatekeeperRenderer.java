package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.starlight.geo.TheGatekeeperGeometry;
import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.resources.Identifier;

/** Draws the Gatekeeper: Eternal Starlight's own skin and clothes in white, his cloak ({@link GatekeeperCloak}), and his weapon in hand. */
final class TheGatekeeperRenderer extends MobRenderer<TheGatekeeper, GatekeeperState, TheGatekeeperModel> {
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/starlight/the_gatekeeper.png");
	private static final Identifier CLOTHES = JaymosKingdoms.id("textures/entity/starlight/the_gatekeeper_overlay.png");

	TheGatekeeperRenderer(EntityRendererProvider.Context context) {
		super(context, new TheGatekeeperModel(TheGatekeeperGeometry.createBodyLayer(false).bakeRoot()), 0.5F);
		this.addLayer(new Clothes(this));
		this.addLayer(new Cloak(this));
		this.addLayer(new ItemInHandLayer<>(this));
	}

	@Override
	public GatekeeperState createRenderState() {
		return new GatekeeperState();
	}

	@Override
	public void extractRenderState(TheGatekeeper entity, GatekeeperState state, float partialTick) {
		super.extractRenderState(entity, state, partialTick);
		ArmedEntityRenderState.extractArmedEntityRenderState(entity, state, this.itemModelResolver, partialTick);
		state.entity = entity;
	}

	@Override
	public Identifier getTextureLocation(GatekeeperState state) {
		return SKIN;
	}

	/** His cloak, whole or in its tendrils. */
	private static final class Cloak extends RenderLayer<GatekeeperState, TheGatekeeperModel> {
		private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/starlight/the_gatekeeper_cloak.png");
		private final GatekeeperCloak model = new GatekeeperCloak();

		Cloak(RenderLayerParent<GatekeeperState, TheGatekeeperModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, GatekeeperState state, float yRot, float xRot) {
			if (!state.isInvisible) {
				coloredCutoutModelCopyLayerRender(this.model, TEXTURE, poseStack, collector, lightCoords, state, -1, 1);
			}
		}
	}

	/** His clothes, on the same model a little larger. */
	private static final class Clothes extends RenderLayer<GatekeeperState, TheGatekeeperModel> {
		private final TheGatekeeperModel model = new TheGatekeeperModel(TheGatekeeperGeometry.createBodyLayer(false, 0.5F).bakeRoot());

		Clothes(RenderLayerParent<GatekeeperState, TheGatekeeperModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, GatekeeperState state, float yRot, float xRot) {
			if (!state.isInvisible) {
				coloredCutoutModelCopyLayerRender(this.model, CLOTHES, poseStack, collector, lightCoords, state, -1, 1);
			}
		}
	}
}
