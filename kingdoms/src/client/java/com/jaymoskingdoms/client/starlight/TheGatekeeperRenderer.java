package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.starlight.geo.TheGatekeeperGeometry;
import com.jaymoskingdoms.starlight.boss.FalseGatekeeper;
import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Draws the Gatekeeper: Eternal Starlight's own skin and hood in white, his armour ({@link GatekeeperOutfits}), his cloak ({@link GatekeeperCloak}),
 * and his weapon in hand. His false selves are drawn the same, with a lit seam down the hood that splits open when one breaks ({@link SplitHood}).
 */
final class TheGatekeeperRenderer extends MobRenderer<TheGatekeeper, GatekeeperState, TheGatekeeperModel> {
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/starlight/the_gatekeeper.png");
	private static final Identifier CLOTHES = JaymosKingdoms.id("textures/entity/starlight/the_gatekeeper_overlay.png");

	TheGatekeeperRenderer(EntityRendererProvider.Context context) {
		super(context, new TheGatekeeperModel(TheGatekeeperGeometry.createBodyLayer(false).bakeRoot()), 0.5F);
		this.addLayer(new Clothes(this));
		this.addLayer(new Seam(this));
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

	/** What tells a false one: the light that shows through its seam, and, broken, its hood in two halves and the works in it. */
	private static final class Seam extends RenderLayer<GatekeeperState, TheGatekeeperModel> {
		private static final RenderType LIT = RenderTypes.eyes(JaymosKingdoms.id("textures/entity/starlight/false_gatekeeper_seam.png"));
		private static final Identifier HOOD = JaymosKingdoms.id("textures/entity/starlight/false_gatekeeper_hood.png");
		private static final RenderType HOOD_LIT = RenderTypes.eyes(JaymosKingdoms.id("textures/entity/starlight/false_gatekeeper_hood_glow.png"));
		private final TheGatekeeperModel clothes = new TheGatekeeperModel(TheGatekeeperGeometry.createBodyLayer(false, 0.5F).bakeRoot());
		private final SplitHood hood = new SplitHood();

		Seam(RenderLayerParent<GatekeeperState, TheGatekeeperModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, GatekeeperState state, float yRot, float xRot) {
			if (state.isInvisible || !(state.entity instanceof FalseGatekeeper machine)) {
				return;
			}
			collector.order(2).submitModel(this.clothes, state, poseStack, LIT, lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			if (machine.broken()) {
				coloredCutoutModelCopyLayerRender(this.hood, HOOD, poseStack, collector, lightCoords, state, -1, 1);
				collector.order(2).submitModel(this.hood, state, poseStack, HOOD_LIT, lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			}
		}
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

	/** What he has on: a set of {@link GatekeeperOutfits} with his own hood over it, or without Fantasy Armor his clothes, on the same model a little larger. */
	private static final class Clothes extends RenderLayer<GatekeeperState, TheGatekeeperModel> {
		private final TheGatekeeperModel model = new TheGatekeeperModel(TheGatekeeperGeometry.createBodyLayer(false, 0.5F).bakeRoot());

		private final TheGatekeeperModel hood = hood();

		Clothes(RenderLayerParent<GatekeeperState, TheGatekeeperModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, GatekeeperState state, float yRot, float xRot) {
			if (state.isInvisible) {
				return;
			}
			boolean dressed = GatekeeperOutfits.render(poseStack, collector, this.getParentModel(), GatekeeperOutfits.Look.WHITE, lightCoords,
				LivingEntityRenderer.getOverlayCoords(state, 0.0F));
			coloredCutoutModelCopyLayerRender(dressed ? this.hood : this.model, CLOTHES, poseStack, collector, lightCoords, state, -1, 1);
		}

		/** His clothes' model with only the head's part of it drawn. */
		private static TheGatekeeperModel hood() {
			ModelPart mesh = TheGatekeeperGeometry.createBodyLayer(false, 0.5F).bakeRoot(), root = mesh.getChild("root"), body = root.getChild("body");
			body.skipDraw = true;
			for (String part : new String[] {"jacket", "left_arm", "right_arm"}) {
				body.getChild(part).visible = false;
			}
			root.getChild("left_leg").visible = false;
			root.getChild("right_leg").visible = false;
			return new TheGatekeeperModel(mesh);
		}
	}
}
