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
 * Draws the Gatekeeper: Eternal Starlight's own skin and hood, his armour ({@link GatekeeperOutfits}), his cloak ({@link GatekeeperCloak}),
 * and his weapon in hand, in the colours of the stage his fight has got to ({@link Dress}): black, white, white under the black wreath's suit
 * ({@link GatekeeperWreath}), and the Kingslayer's red, white and gold with a king's cape and no hood. His false selves are drawn the same, with a lit seam down the hood that splits open when one breaks ({@link SplitHood}).
 */
final class TheGatekeeperRenderer extends MobRenderer<TheGatekeeper, GatekeeperState, TheGatekeeperModel> {
	/** What he has on, all in one set of colours. The dark and red ones are made by {@code tools/gatekeeper_looks.py}. */
	private enum Dress {
		BLACK(GatekeeperOutfits.Look.DARK, "gatekeeper_dark", "gatekeeper_dark_overlay", "gatekeeper_dark_cloak", "false_gatekeeper_dark_hood"),
		WHITE(GatekeeperOutfits.Look.WHITE, "the_gatekeeper", "the_gatekeeper_overlay", "the_gatekeeper_cloak", "false_gatekeeper_hood"),
		KING(GatekeeperOutfits.Look.THRONE, "gatekeeper_king", "gatekeeper_king_overlay", "gatekeeper_king_cloak", "false_gatekeeper_hood");

		final GatekeeperOutfits.Look look;
		final Identifier skin, clothes, cloak, split;

		Dress(GatekeeperOutfits.Look look, String skin, String clothes, String cloak, String split) {
			this.look = look;
			this.skin = texture(skin);
			this.clothes = texture(clothes);
			this.cloak = texture(cloak);
			this.split = texture(split);
		}

		private static Identifier texture(String name) {
			return JaymosKingdoms.id("textures/entity/starlight/" + name + ".png");
		}

		static Dress of(GatekeeperState state) {
			return switch (state.entity == null ? TheGatekeeper.FIRST : state.entity.stage()) {
				case TheGatekeeper.FIRST -> BLACK;
				case TheGatekeeper.KING -> KING;
				default -> WHITE;
			};
		}
	}

	/** The clock (seconds) the wreath's suit has closed by. */
	private static final float CLOSED = 2.4F;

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
		return Dress.of(state).skin;
	}

	/** What tells a false one: the light that shows through its seam, and, broken, its hood in two halves and the works in it. */
	private static final class Seam extends RenderLayer<GatekeeperState, TheGatekeeperModel> {
		private static final RenderType LIT = RenderTypes.eyes(JaymosKingdoms.id("textures/entity/starlight/false_gatekeeper_seam.png"));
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
				coloredCutoutModelCopyLayerRender(this.hood, Dress.of(state).split, poseStack, collector, lightCoords, state, -1, 1);
				collector.order(2).submitModel(this.hood, state, poseStack, HOOD_LIT, lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			}
		}
	}

	/** His cloak, whole or in its tendrils. */
	private static final class Cloak extends RenderLayer<GatekeeperState, TheGatekeeperModel> {
		private final GatekeeperCloak model = new GatekeeperCloak();

		Cloak(RenderLayerParent<GatekeeperState, TheGatekeeperModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, GatekeeperState state, float yRot, float xRot) {
			if (!state.isInvisible) {
				coloredCutoutModelCopyLayerRender(this.model, Dress.of(state).cloak, poseStack, collector, lightCoords, state, -1, 1);
			}
		}
	}

	/**
	 * What he has on: a set of {@link GatekeeperOutfits} with his own hood over it, or without Fantasy Armor his clothes, on the same model a little larger;
	 * the black wreath over his chest, and its suit.
	 */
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
			Dress dress = Dress.of(state);
			TheGatekeeper g = state.entity;
			float time = state.ageInTicks / 20.0F, clock = g == null || !g.suited() || !GatekeeperWreath.there() ? -1.0F : time - (g.stageAt + TheGatekeeper.WREATHE_FROM) / 20.0F;
			// (closed, the wreath's suit is all he has on but his hood and cloak)
			boolean dressed = clock > CLOSED || GatekeeperOutfits.render(poseStack, collector, this.getParentModel(), dress.look, lightCoords,
				LivingEntityRenderer.getOverlayCoords(state, 0.0F));
			if (!dressed || dress != Dress.KING) {
				coloredCutoutModelCopyLayerRender(dressed ? this.hood : this.model, dress.clothes, poseStack, collector, lightCoords, state, -1, 1);
			}
			if (clock > 0.0F) {
				GatekeeperWreath.suit(poseStack, collector, this.getParentModel(), clock, time, lightCoords);
			}
			if (g != null && g.wreathed()) {
				GatekeeperWreath.hang(poseStack, collector, this.getParentModel(), Math.max(-1.0F, clock), time);
			}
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
