package com.jaymospowers.client.costume;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.power.web.WebSuitGrowth;
import com.jaymospowers.client.power.web.WebSymbioteClient;
import com.jaymospowers.client.power.xenoform.XenoformClient;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeDesign;
import com.jaymospowers.costume.CostumeKit;
import com.jaymospowers.costume.CostumeNet;
import com.jaymospowers.costume.CostumePlates;
import com.jaymospowers.costume.CostumeTailoring;
import com.jaymospowers.costume.SecretIdentity;
import com.jaymospowers.power.web.WebSymbiote;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Costumes on the client: the designer opens when the server says ({@link CostumeScreen}); every player's worn costume
 * goes on their render state ({@link #extract}, which also takes their armour off it: it still protects, it just isn't
 * drawn), and {@link Layer} draws it over the body. In first person your own sleeves are drawn over your hands.
 * <p>
 * The costume gives way to a Xeno-Band form. On a symbiote's host it is the symbiote's suit ({@code Costume.symbioteShape},
 * {@link #SHAPE}): drawn while the suit is called, gone while it is withdrawn, under the big body when that swells.
 * <p>
 * (0.12.3) The mask key ({@link #maskKey}, apostrophe by default: every letter is taken by Powers, Kingdoms or
 * vanilla) takes the costume's head piece off and puts it back ({@code Costume.toggleMask}); with it off
 * ({@code Costume.UNMASKED}) the head piece isn't drawn and the face shows.
 * <p>
 * (0.14.3) A hood up ({@code Costume.hooded}) leaves the face and the real name showing, but someone else's name tag
 * only within {@link #HOOD_NAME_RANGE}.
 */
public final class CostumeClient {
	/** (0.14.3) A hooded player's name tag is shown only to viewers within this many blocks. */
	public static final double HOOD_NAME_RANGE = 8.0;
	/** The costume to draw on this player, or null. */
	public static final RenderStateDataKey<CostumeDesign> KEY = RenderStateDataKey.create(() -> "jaymospowers:costume");

	/**
	 * On a player's render state while the costume drawn on them is their symbiote's suit ({@code Costume.symbioteShape}):
	 * it stands in for the plain suit, and is laid over the goo part by part as the suit is called or withdrawn.
	 */
	public static final RenderStateDataKey<Boolean> SHAPE = RenderStateDataKey.create(() -> "jaymospowers:costume_symbiote_shape");

	/**
	 * On a player's render state while their symbiote has made their costume its own suit: the colour (ARGB) its big body
	 * is dyed in, the costume's primary ({@link #bigTint}).
	 */
	public static final RenderStateDataKey<Integer> BIG = RenderStateDataKey.create(() -> "jaymospowers:costume_big_body");
	/**
	 * While a symbiote is becoming its host's costume (Costume.ADOPTING): how far, 0-1. The costume forms over its own
	 * suit part by part (the body, then the arms, the legs and the head last: {@link #ADOPT_ORDER}), the goo under it.
	 */
	static final RenderStateDataKey<Float> ADOPT = RenderStateDataKey.create(() -> "jaymospowers:costume_adopt");
	/** When each of a worn model's parts starts forming (body, right arm, left arm, head, right leg, left leg) and how long it takes, as shares of the whole. */
	private static final float[] ADOPT_ORDER = {0.0F, 0.22F, 0.3F, 0.72F, 0.46F, 0.54F};
	private static final float ADOPT_SPAN = 0.26F;

	/** While the designer draws its preview: the design shown on the local player in place of what they wear. */
	private static @Nullable CostumeDesign preview;
	private static CostumeModels.@Nullable Set handModels;
	/** (0.12.3) The mask key. */
	private static KeyMapping maskKey;

	private CostumeClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(CostumeNet.Open.TYPE, (payload, context) ->
			context.client().gui.setScreen(new CostumeScreen(payload.pos())));
		// (0.11.78) a tailor's order: the designer, paid in silver coins
		ClientPlayNetworking.registerGlobalReceiver(CostumeTailoring.Open.TYPE, (payload, context) ->
			context.client().gui.setScreen(CostumeScreen.tailored(payload.price(), payload.cost(), payload.coin(), payload.affordable())));
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new Layer(avatar));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(CostumeEmblems::tick);
		ClientTickEvents.END_CLIENT_TICK.register(CostumeTears::tick);
		maskKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.costume_mask", InputConstants.KEY_APOSTROPHE,
			JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(CostumeClient::maskTick);
		// (0.21.41) the archer hood's cloak
		HoodedCloakLayer.init();
	}

	/** (0.12.3) The mask key, for the key guide. */
	public static KeyMapping maskKey() {
		return maskKey;
	}

	/** (0.12.3) Asks the server to take the mask off or put it back on (the key and the designer's button). */
	public static void toggleMask() {
		ClientPlayNetworking.send(new CostumeNet.ToggleMask());
	}

	/** Each press of the mask key (outside screens) flips the mask; the server checks there's one to flip. */
	private static void maskTick(Minecraft minecraft) {
		boolean pressed = false;
		while (maskKey.consumeClick()) {
			pressed = true;
		}
		if (pressed && minecraft.player != null && minecraft.getConnection() != null && minecraft.gui.screen() == null) {
			toggleMask();
		}
	}

	/** The designer's preview: while {@code run} extracts the local player's render state, they wear {@code design}. */
	static void withPreview(CostumeDesign design, Runnable run) {
		preview = design;
		try {
			run.run();
		} finally {
			preview = null;
		}
	}

	/** From the avatar renderer's extractRenderState, last: the costume on the state, the armour off it. */
	public static void extract(Avatar entity, AvatarRenderState state) {
		CostumeDesign design = null;
		if (entity instanceof Player player) {
			design = preview != null && player == Minecraft.getInstance().player ? preview : Costume.worn(player);
			if (design != null && design != preview && design.mask() != CostumeDesign.Mask.NONE && Costume.unmasked(player)) {
				// (0.12.3) the mask is off: everything but the head piece is drawn
				design = design.withMask(CostumeDesign.Mask.NONE);
			}
		}
		boolean shape = false;
		// (Andy, 2026-11-29) a costume a black or white symbiote has made its own suit: its big body wears the costume's
		// colour too (BIG); the red one's big body stays its own
		CostumeDesign own = entity instanceof Player p ? Costume.worn(p) : null;
		state.setData(BIG, own != null && own.organic() && Costume.symbioteShape((Player)entity)
			? 0xFF000000 | own.primary().getTextureDiffuseColor() : null);
		state.setData(ADOPT, null);
		float adopting = entity instanceof Player bonded ? Costume.adoption(bonded) : -1.0F;
		if (design != null && design != preview && adopting >= 0.0F && entity instanceof Player bonded && Costume.symbioteShape(bonded)) {
			// becoming the costume (Costume.ADOPTING): itself until it begins, then the costume forming over it bit by bit
			WebSuitGrowth.Growth growth = state.getData(WebSuitGrowth.KEY);
			if (growth == null && state.getData(WebSymbioteClient.SUIT) == null || adopting <= 0.0F || WebSuitGrowth.bigBody(state)) {
				design = null;
			} else {
				shape = true;
				state.setData(ADOPT, adopting);
			}
		} else if (design != null && entity instanceof Player bonded && Costume.symbioteShape(bonded)) {
			// a symbiote's host: the costume is its suit's shape, there only while the suit is
			WebSuitGrowth.Growth growth = state.getData(WebSuitGrowth.KEY);
			if (growth == null && state.getData(WebSymbioteClient.SUIT) == null) {
				// withdrawn (or swollen into the big body): they look like themselves (the designer still shows its preview)
				if (design != preview) {
					design = null;
				}
			} else {
				shape = true;
				if (growth == null && !WebSuitGrowth.bigBody(state) && state.getData(WebSuitGrowth.PULL) == null) {
					// worn and whole: the costume is all there is of the suit, on a body drawn like any costumed one
					state.setData(WebSymbioteClient.SUIT, null);
				}
			}
		}
		state.setData(SHAPE, shape ? Boolean.TRUE : null);
		state.setData(KEY, design);
		// (0.11.78) filled in again as it is drawn (CostumeBody), never left over from another frame
		state.setData(CostumeBody.BODY, null);
		state.setData(CostumeBody.PARENT, null);
		state.setData(CostumeCover.KEY, null);
		if (entity instanceof Player player && state.nameTag != null) {
			// (0.11.70) a hidden face: the costume's name over their head, not theirs (nor their score)
			Component masked = SecretIdentity.maskedName(player);
			if (masked != null) {
				state.nameTag = masked;
				state.scoreText = null;
			} else if (player != Minecraft.getInstance().player
				&& (Costume.hooded(player) || com.jaymospowers.costume.HoodedCloak.up(player))) {
				// (0.21.41) a cloak's hood up too
				// (0.14.3) a hood up: their real name, but only when you are close (never your own)
				LocalPlayer me = Minecraft.getInstance().player;
				if (me == null || me.distanceToSqr(player) > HOOD_NAME_RANGE * HOOD_NAME_RANGE) {
					state.nameTag = null;
					state.scoreText = null;
				}
			}
		}
		if (design == null) {
			return;
		}
		state.headEquipment = ItemStack.EMPTY;
		state.headItem.clear();
		state.wornHeadType = null;
		state.wornHeadProfile = null;
		if (!state.chestEquipment.has(DataComponents.GLIDER)) {
			state.chestEquipment = ItemStack.EMPTY;
		}
		state.legsEquipment = ItemStack.EMPTY;
		state.feetEquipment = ItemStack.EMPTY;
		if (design.cape() != CostumeDesign.Cape.NONE) {
			state.showCape = false;
		}
	}

	/**
	 * The big body's tint and texture on this render state: -1 and the strain's own, or, while a symbiote's suit is the
	 * host's costume ({@link #BIG}), the costume's primary over the pale (white) strain's texture so the dye shows.
	 */
	public static int bigTint(AvatarRenderState state) {
		Integer tint = state.getData(BIG);
		return tint == null ? -1 : tint;
	}

	public static Identifier bigTexture(Identifier black, AvatarRenderState state) {
		return state.getData(BIG) == null ? com.jaymospowers.client.power.web.WebStrainLook.texture(black, state)
			: com.jaymospowers.client.power.web.WebStrainLook.texture(black, com.jaymospowers.power.web.WebSymbioteStrain.WHITE);
	}

	/** Whether something else covers the whole body just now (a Xeno-Band form, the symbiote's suit). */
	public static boolean covered(AvatarRenderState state) {
		if (state.getData(XenoformClient.FORM) != null) {
			return true;
		}
		if (forming(state) || state.getData(ADOPT) != null) {
			// the symbiote's suit in the costume's shape, being called or withdrawn (or becoming the costume at all): laid
			// over the goo as it goes
			return false;
		}
		if (state.getData(WebSymbioteClient.SUIT) != null || state.getData(WebSuitGrowth.KEY) != null) {
			return true;
		}
		return WebSuitGrowth.bigBody(state);
	}

	/**
	 * The costume on this player is their symbiote's suit ({@link #SHAPE}) and it is being called or withdrawn just now
	 * (not torn off, nor swelling into the big body): the costume takes the plain suit's place over the goo.
	 */
	public static boolean forming(AvatarRenderState state) {
		WebSuitGrowth.Growth growth = state.getData(WebSuitGrowth.KEY);
		return growth != null && state.getData(SHAPE) != null && !growth.tear() && Math.max(growth.from(), growth.to()) == 1;
	}

	/**
	 * While {@link #forming}: how far each of a worn model's parts is laid, 0-1 (body, right arm, left arm, head, right
	 * leg, left leg, as the plain suit's are), else null.
	 */
	static float @Nullable [] laid(AvatarRenderState state) {
		Float adopting = state.getData(ADOPT);
		if (adopting != null && adopting < 1.0F) {
			float[] laid = new float[ADOPT_ORDER.length];
			for (int i = 0; i < laid.length; i++) {
				laid[i] = net.minecraft.util.Mth.clamp((adopting - ADOPT_ORDER[i]) / ADOPT_SPAN, 0.0F, 1.0F);
			}
			return laid;
		}
		return forming(state) ? WebSuitGrowth.suitLaid(state.getData(WebSuitGrowth.KEY)) : null;
	}

	/** Draws the worn costume over a player, piece by piece, each piece once per colour. */
	static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final CostumeModels.Set models;
		private final RenderLayerParent<AvatarRenderState, PlayerModel> renderer;

		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
			this.renderer = renderer;
			this.models = new CostumeModels.Set(this::getParentModel);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			CostumeDesign design = state.getData(KEY);
			if (design == null || state.isInvisible || covered(state)) {
				return;
			}
			draw(this.models, getParentModel(), this.renderer, poseStack, collector, lightCoords, state, design);
		}

		/**
		 * (0.19.49) Draws {@code design} over {@code parent} (the model this body is drawn with just now). {@code renderer}
		 * is the player renderer drawing it, or null for a body drawn on its own (a dead player's, CorpseCostumeClient):
		 * then {@code parent} is the only skin the suit covers.
		 */
		static void draw(CostumeModels.Set models, PlayerModel parent, @Nullable RenderLayerParent<AvatarRenderState, PlayerModel> renderer,
				PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, CostumeDesign design) {
			int primary = 0xFF000000 | design.primary().getTextureDiffuseColor();
			int secondary = 0xFF000000 | design.secondary().getTextureDiffuseColor();
			// (0.11.78) the costume follows the model this player is drawn with now (CostumeBody): MCA swaps it per player
			state.setData(CostumeBody.PARENT, parent);
			boolean slim = CostumeBody.slim(parent, state.skin.model() == PlayerModelType.SLIM);
			String cut = design.cut().getSerializedName();
			CostumeModels.Worn suit = models.suit(design.cut(), slim);
			Identifier suitPrimary = CostumeModels.texture("suit", cut, slim, false), suitSecondary = CostumeModels.texture("suit", cut, slim, true);
			// each pass the cut has: the two dyes, and a uniform's trim and undyed passes
			int[] colours = {primary, secondary, 0xFF000000 | design.trim().getTextureDiffuseColor(), -1};
			// (torn as far as it's worn: CostumeTears)
			int torn = design.tear();
			passes(suit, "suit", cut, slim, CostumeModels.passes(design.cut()), colours, torn, poseStack, collector, lightCoords, state);
			if (design.cut() == CostumeDesign.Cut.GI) {
				// (0.15.147) an Earthling's wraps over the gi's wristbands, lit while a Z Fighter's ki flares (KingdomsWraps):
				// Kingdoms' texture is in the skin's layout, so it goes on a skin-shaped overlay grown past the gi's own pieces
				int wraps = KingdomsWraps.of(state);
				CostumeModels.Worn overlay = models.wraps(slim);
				if (wraps != KingdomsWraps.NONE) {
					renderColoredCutoutModel(overlay, KingdomsWraps.SKIN, poseStack, collector, lightCoords, state, -1, 2);
				}
				if (wraps == KingdomsWraps.LIT) {
					collector.order(3).submitModel(overlay, state, poseStack, RenderTypes.eyes(KingdomsWraps.GLOW), lightCoords, OverlayTexture.NO_OVERLAY, -1,
						null, state.outlineColor);
				}
			}
			// (0.15.34) the skin under what the suit covers isn't drawn (CostumeCover)
			int covered = CostumeCover.coverage(design.cut(), slim, torn, suitPrimary, suitSecondary);
			if (renderer != null) {
				CostumeCover.mark(state, renderer, covered);
			} else {
				CostumeCover.markSkin(state, parent, covered);
			}
			CostumeModels.Worn mask = models.mask(design.mask());
			if (mask != null) {
				String name = design.mask().getSerializedName();
				passes(mask, "mask", name, false, CostumeModels.passes(design.mask()), colours, torn, poseStack, collector, lightCoords, state);
			}
			CostumeModels.Worn cape = models.cape(design.cape());
			if (cape != null && !state.chestEquipment.has(DataComponents.GLIDER)) {
				String name = design.cape().getSerializedName();
				passes(cape, "cape", name, false, CostumeModels.passes(design.cape()), colours, torn, poseStack, collector, lightCoords, state);
			}
			if (design.hasEmblem()) {
				renderColoredCutoutModel(models.emblem, CostumeEmblems.texture(design), poseStack, collector, lightCoords, state, -1, 1);
			}
			// (0.17.60) the suit editor's pieces
			kit(models, design, slim, poseStack, collector, lightCoords, state);
			// the metal plates, over everything on that part
			for (CostumePlates.Slot slot : CostumePlates.Slot.values()) {
				CostumePlates.Metal metal = design.kit().plates().at(slot);
				if (metal != CostumePlates.Metal.NONE) {
					renderColoredCutoutModel(models.plate(slot), CostumeModels.PLATE_TEXTURE, poseStack, collector, lightCoords, state, metal.colour, 4);
				}
			}
		}

		/**
		 * A piece drawn once per pass it has ({@code passes}' bits), each tinted its colour ({@code colours}, -1 undyed),
		 * torn to {@code torn} (CostumeWear's stage).
		 */
		private static void passes(CostumeModels.Worn model, String kind, String name, boolean slim, int passes, int[] colours, int torn,
				PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state) {
			for (int i = 0; i < CostumeModels.PASS_NAMES.length; i++) {
				if ((passes >> i & 1) != 0) {
					renderColoredCutoutModel(model, CostumeTears.texture(CostumeModels.texture(kind, name, slim, i), torn), poseStack, collector,
						lightCoords, state, colours[i], 1);
				}
			}
		}

		/** (0.17.60) Gloves, boots, belt, helmet and fins, each once per colour it uses (primary, secondary, trim). */
		private static void kit(CostumeModels.Set models, CostumeDesign design, boolean slim, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state) {
			CostumeKit kit = design.kit();
			int[] colours = {0xFF000000 | design.primary().getTextureDiffuseColor(), 0xFF000000 | design.secondary().getTextureDiffuseColor(),
				0xFF000000 | design.trim().getTextureDiffuseColor(), -1};
			if (kit.gloves() != CostumeKit.Gloves.NONE) {
				piece(models, CostumeModels.kitKey(kit.gloves(), false), slim, colours, design.tear(), poseStack, collector, lightCoords, state);
			}
			if (kit.boots() != CostumeKit.Boots.NONE) {
				piece(models, CostumeModels.kitKey(kit.boots()), false, colours, design.tear(), poseStack, collector, lightCoords, state);
			}
			if (kit.belt() != CostumeKit.Belt.NONE) {
				piece(models, CostumeModels.kitKey(kit.belt()), false, colours, design.tear(), poseStack, collector, lightCoords, state);
			}
			if (kit.helm() != CostumeKit.Helm.NONE) {
				piece(models, CostumeModels.kitKey(kit.helm()), false, colours, design.tear(), poseStack, collector, lightCoords, state);
			}
			if (kit.fins() != CostumeKit.Fins.NONE) {
				piece(models, CostumeModels.kitKey(kit.fins()), false, colours, design.tear(), poseStack, collector, lightCoords, state);
			}
		}

		/** A kit piece in every pass it has, torn to {@code torn} (CostumeWear's stage) where it's cloth or leather. */
		private static void piece(CostumeModels.Set models, String key, boolean slim, int[] colours, int torn, PoseStack poseStack, SubmitNodeCollector collector,
				int lightCoords, AvatarRenderState state) {
			CostumeModels.Worn model = models.kit(slim ? key + "_slim" : key);
			if (model == null) {
				return;
			}
			int channels = CostumeModels.channels(key);
			String texture = slim ? key + "_slim" : key;
			for (int i = 0; i < CostumeModels.PASS_NAMES.length; i++) {
				if ((channels >> i & 1) != 0) {
					renderColoredCutoutModel(model, CostumeTears.texture(CostumeModels.kitTexture(texture, CostumeModels.PASS_NAMES[i]), torn), poseStack,
						collector, lightCoords, state, colours[i], 1);
				}
			}
		}
	}

	/** First person, after the game draws your arm: the costume's sleeve over it (from the avatar renderer's renderHand). */
	public static void renderHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		LocalPlayer player = Minecraft.getInstance().player;
		// (a symbiote's host: the sleeve is there while its suit is, Costume.shown)
		CostumeDesign design = player != null ? Costume.shown(player) : null;
		if (design == null) {
			return;
		}
		if (handModels == null) {
			// these never re-run a wearer's animation (only the arm's own pose is copied below)
			handModels = new CostumeModels.Set(() -> source);
		}
		boolean slim = CostumeBody.slimArm(arm, player.getSkin().model() == PlayerModelType.SLIM);
		CostumeModels.Worn suit = handModels.suit(design.cut(), slim);
		ModelPart sleeve = arm == source.rightArm ? suit.rightArm : suit.leftArm;
		sleeve.loadPose(arm.storePose());
		sleeve.visible = true;
		String cut = design.cut().getSerializedName();
		int[] sleeveColours = {0xFF000000 | design.primary().getTextureDiffuseColor(), 0xFF000000 | design.secondary().getTextureDiffuseColor(),
			0xFF000000 | design.trim().getTextureDiffuseColor(), -1};
		int passes = CostumeModels.passes(design.cut());
		for (int i = 0; i < CostumeModels.PASS_NAMES.length; i++) {
			if ((passes >> i & 1) != 0) {
				collector.submitModelPart(sleeve, poseStack, RenderTypes.entityCutout(CostumeTears.texture(CostumeModels.texture("suit", cut, slim, i), design.tear())), light,
					OverlayTexture.NO_OVERLAY, null, sleeveColours[i]);
			}
		}
		if (design.kit().gloves() != CostumeKit.Gloves.NONE) {
			// (0.17.60) the gloves over the hand
			String key = CostumeModels.kitKey(design.kit().gloves(), false);
			String texture = slim ? key + "_slim" : key;
			CostumeModels.Worn gloves = handModels.kit(texture);
			if (gloves != null) {
				ModelPart hand = arm == source.rightArm ? gloves.rightArm : gloves.leftArm;
				hand.loadPose(arm.storePose());
				hand.visible = true;
				for (int i = 0; i < CostumeModels.PASS_NAMES.length; i++) {
					if ((CostumeModels.channels(key) >> i & 1) != 0) {
						collector.submitModelPart(hand, poseStack,
							RenderTypes.entityCutout(CostumeTears.texture(CostumeModels.kitTexture(texture, CostumeModels.PASS_NAMES[i]), design.tear())), light,
							OverlayTexture.NO_OVERLAY, null, sleeveColours[i]);
					}
				}
			}
		}
	}
}
