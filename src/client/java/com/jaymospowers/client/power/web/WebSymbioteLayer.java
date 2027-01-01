package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.web.model.SymbioteSuitRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;

/**
 * The symbiote's black suit, drawn over a bonded web slinger's whole body (and their skin's outer layer) with the
 * player model's own pose. Everyone sees it; it hides when the wearer is invisible or has the suit turned off.
 * The texture ({@code textures/entity/web_symbiote_suit.png}) is drawn by {@code tools/gen_web.py}: the clean black
 * suit. Its veins show only while it's feral (a bond under {@code VEIN_BOND}). The big body is its own hulking model
 * ({@link WebHulk}, veins in its texture) with a flicking tongue. While either is being put on (see WebSuitGrowth) a
 * layer of raw goo goes on under the suit first. The white and red strains wear their own twins of every texture
 * ({@link WebStrainLook}).
 */
final class WebSymbioteLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/web_symbiote_suit.png");
	/** The raw goo laid on first, under the suit, as it's put on. */
	private static final Identifier GOO = JaymosPowers.id("textures/entity/web_symbiote_goo.png");
	/** Veins coursing over the feral suit ({@code tools/gen_web_veins.py}): frames cycled every {@code VEIN_TICKS}. */
	private static final Identifier[] VEINS = {
		JaymosPowers.id("textures/entity/web_symbiote_veins_0.png"), JaymosPowers.id("textures/entity/web_symbiote_veins_1.png"),
		JaymosPowers.id("textures/entity/web_symbiote_veins_2.png"), JaymosPowers.id("textures/entity/web_symbiote_veins_3.png")};
	private static final int VEIN_TICKS = 4;
	/** Under this bond the plain suit still shows its veins (it's feral). */
	private static final int VEIN_BOND = 40;
	/** The veins sit just over the suit. */
	private static final float VEIN_GAP = 0.04F;
	/** The veins over the plain suit (feral). */
	private final PlayerModel suitVeinsWide;
	private final PlayerModel suitVeinsSlim;

	/** The big body. */
	private final WebHulk.Model hulk;
	/** Its head (WebBigHead), over the big body's own. */
	private final WebBigHead.HeadModel bigHead;
	/** The red strain's body, worn in the big body's place (WebSlender). */
	private final WebSlender.Model slender;
	/** The plain suit sits just over the skin (not on it, where it would flicker against it); the goo just under it. */
	private static final float SKIN_GAP = 0.12F, GOO_GAP = 0.06F;
	private final PlayerModel suitWide;
	private final PlayerModel suitSlim;
	private final PlayerModel gooWide;
	private final PlayerModel gooSlim;

	WebSymbioteLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
		this.hulk = new WebHulk.Model();
		this.bigHead = new WebBigHead.HeadModel();
		this.slender = new WebSlender.Model();
		this.suitWide = suitModel(SKIN_GAP, false);
		this.suitSlim = suitModel(SKIN_GAP, true);
		this.gooWide = suitModel(GOO_GAP, false);
		this.gooSlim = suitModel(GOO_GAP, true);
		this.suitVeinsWide = suitModel(SKIN_GAP + VEIN_GAP, false);
		this.suitVeinsSlim = suitModel(SKIN_GAP + VEIN_GAP, true);
		WebSuitGrowth.register(this.hulk, WebSuitGrowth.Role.HULK);
		WebSuitGrowth.register(this.slender, WebSuitGrowth.Role.SLENDER);
		for (PlayerModel model : new PlayerModel[] {this.suitWide, this.suitSlim, this.suitVeinsWide, this.suitVeinsSlim}) {
			WebSuitGrowth.register(model, WebSuitGrowth.Role.SUIT);
		}
		WebSuitGrowth.register(this.gooWide, WebSuitGrowth.Role.GOO);
		WebSuitGrowth.register(this.gooSlim, WebSuitGrowth.Role.GOO);
	}

	private static PlayerModel suitModel(float gap, boolean slim) {
		return new PlayerModel(net.minecraft.client.model.geom.builders.LayerDefinition.create(
			PlayerModel.createMesh(new net.minecraft.client.model.geom.builders.CubeDeformation(gap), slim), 64, 64).bakeRoot(), slim);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		// (the arms as they're drawn: MCA's look is wide whatever the skin)
		boolean slim = com.jaymospowers.client.BodyFit.slim(this.getParentModel(), state);
		// (watching for the end of a meal in any form, so it licks its chops after)
		WebHulk.noteMeal(state);
		WebSuitGrowth.Growth growth = state.getData(WebSuitGrowth.KEY);
		if (growth != null) {
			// it's being built over them (or taken apart): see WebSuitGrowth
			int high = Math.max(growth.from(), growth.to()), low = Math.min(growth.from(), growth.to());
			if (low == 0) {
				// bare skin: the goo goes on first, the suit over it
				coloredCutoutModelCopyLayerRender(slim ? this.gooSlim : this.gooWide, WebStrainLook.texture(GOO, state), poseStack, collector, lightCoords, state, -1, 1);
			}
			if (!com.jaymospowers.client.costume.CostumeClient.forming(state)) {
				// (a host's costume is the suit's shape: it is laid over the goo instead, CostumeClient)
				coloredCutoutModelCopyLayerRender(slim ? this.suitSlim : this.suitWide, WebStrainLook.texture(TEXTURE, state), poseStack, collector, lightCoords, state, -1, 1);
			}
			// (no tongue on the plain suit: only the big body has one, Andy)
			if (high == 2) {
				this.big(poseStack, collector, lightCoords, state);
			}
			return;
		}
		// (its tendrils out, or drawn in: worn alone, upright)
		if (WebSuitGrowth.bigBody(state)) {
			if (state.getData(WebSuitGrowth.PULL) != null) {
				// fighting its hold: as the big body comes apart you show through it, tearing out of the suit beneath
				coloredCutoutModelCopyLayerRender(slim ? this.suitSlim : this.suitWide, WebStrainLook.texture(TEXTURE, state), poseStack, collector, lightCoords, state, -1, 1);
			}
			// the big body, whether or not the suit was showing
			this.big(poseStack, collector, lightCoords, state);
			return;
		}
		// Intermediary Living Armor stage (Guardian / Predator / Ravok / chosen form) before stepping up to the Big Suit
		if (SymbioteSuitRenderer.submitIntermediary(poseStack, collector, lightCoords, state, this.getParentModel())) {
			return;
		}
		if (state.getData(WebSymbioteClient.SUIT) == null) {
			if (state.getData(WebSuitGrowth.CUSHION) != null && !state.isInvisible) {
				// (0.13.4) bare of the suit, bracing for a deadly landing: the goo pools up the legs (WebSuitGrowth.lay)
				coloredCutoutModelCopyLayerRender(slim ? this.gooSlim : this.gooWide, WebStrainLook.texture(GOO, state), poseStack, collector, lightCoords, state, -1, 1);
			}
			return;
		}
		PlayerModel suit = slim ? this.suitSlim : this.suitWide;
		coloredCutoutModelCopyLayerRender(suit, WebStrainLook.texture(TEXTURE, state), poseStack, collector, lightCoords, state, -1, 1);
		Identifier emblem = com.jaymospowers.client.costume.SymbioteEmblem.suit(state);
		if (emblem != null) {
			coloredCutoutModelCopyLayerRender(suit, emblem, poseStack, collector, lightCoords, state, -1, 2);
		}
		// (the plain suit has no tongue: Andy, "I'd also like the tounge to be kept to the large suit"; Consume's maw
		// still has its own while it eats, WebMouthLayer, and it licks its chops a few times just after)
		if (!state.isInvisible && !WebSymbioteClient.ownFirstPerson(state) && state.getData(WebSymbioteClient.EATING) == null
			&& state.getData(WebSymbioteClient.COUNTER_MAW) == null) {
			WebHulk.submitSuitTongue(poseStack, collector, state, this.getParentModel());
		}
		Float feral = state.getData(WebSymbioteClient.FERAL);
		if (feral != null && feral > 1.0F - VEIN_BOND / (float)com.jaymospowers.power.web.WebSymbiote.BOND_MAX) {
			// still feral: its veins show through the suit
			coloredCutoutModelCopyLayerRender(slim ? this.suitVeinsSlim : this.suitVeinsWide, veins(state), poseStack, collector, lightCoords, state, -1, 1);
		}
	}

	/** The big body: ported Blockbench symbiote model when active, otherwise our procedural hulk / slender body. */
	private void big(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state) {
		if (SymbioteSuitRenderer.submitBigBody(poseStack, collector, lightCoords, state, this.getParentModel())) {
			return;
		}
		if (WebSuitGrowth.slender(state)) {
			coloredCutoutModelCopyLayerRender(this.slender, WebSlender.TEXTURE, poseStack, collector, lightCoords, state, -1, 1);
			if (!state.isInvisible) {
				collector.order(2).submitModel(this.slender, state, poseStack, net.minecraft.client.renderer.rendertype.RenderTypes.eyes(WebSlender.GLOW),
					net.minecraft.util.LightCoordsUtil.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, state.outlineColor);
			}
			return;
		}
		coloredCutoutModelCopyLayerRender(this.hulk, WebStrainLook.texture(WebHulk.TEXTURE, state), poseStack, collector, lightCoords, state, -1, 1);
		// (a host's costume made its suit: the costume's emblem large across its chest and back, SymbioteEmblem)
		Identifier emblem = com.jaymospowers.client.costume.SymbioteEmblem.hulk(state);
		if (emblem != null) {
			coloredCutoutModelCopyLayerRender(this.hulk, emblem, poseStack, collector, lightCoords, state, -1, 2);
		}
		submitVeins(poseStack, collector, state, this.hulk);
		WebBigHead.submit(poseStack, collector, lightCoords, state, this.getParentModel(), this.bigHead);
	}

	/** The big body's lit veins, over it (not on low-end machines, nor on a body nobody can see): the same model once more. */
	static void submitVeins(PoseStack poseStack, SubmitNodeCollector collector, AvatarRenderState state, WebHulk.Model hulk) {
		int lit = state.isInvisible || com.jaymospowers.client.LowEndMode.on() ? 0 : WebHulk.veins(state);
		if (lit != 0) {
			collector.order(2).submitModel(hulk, state, poseStack,
				net.minecraft.client.renderer.rendertype.RenderTypes.eyes(WebStrainLook.texture(WebHulk.GLOW, state)),
				net.minecraft.util.LightCoordsUtil.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, lit, null, state.outlineColor);
		}
	}

	/** The veins' frame now: cycling, so they pulse and writhe. */
	private static Identifier veins(AvatarRenderState state) {
		return WebStrainLook.texture(VEINS[(int)(state.ageInTicks / VEIN_TICKS) % VEINS.length], state);
	}
}
