package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HeraldryArmour;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.478) Under-armour, our own take on what Armor Reimagined (KhalMika, All Rights Reserved: the idea only, none of its
 * art) does with the leggings' layer (Andy's Gemini handoff, pass 3). Leggings worn with nothing over the chest (or only an
 * elytra) bring the rest of their suit: leather leggings an arming doublet (in the leggings' own dye), mail leggings a
 * quilted gambeson with mail sleeves, iron leggings a padded gambeson with an iron-studded collar. Drawn on the body and
 * arms of anything humanoid (players, folk, zombies), just over the skin and under anything worn later; posed as the
 * wearer is ({@link WornModel}). Textures are drawn by {@code tools/gen_under_armour.py}.
 * <p>
 * (0.7.484) On a body MCA draws it goes on MCA's armour body, past MCA's clothes ({@link McaUnderArmour}), and under a
 * costume or the symbiote's suit it isn't drawn at all ({@link PowersCover}); but a mail shirt worn in the harness goes on
 * over a costume, as the harness's other metal does (Andy, 2026-11-29: "only the metal and chain gear").
 * <p>
 * The under-armour is a real slot now ({@link com.jaymoskingdoms.Harness}): an arming doublet worn as padding is drawn in
 * its own dye, and a mail haubergeon over it, whatever is on the chest (their sleeves show past a cuirass). Leggings
 * alone still bring their suit's look as before, when neither is worn.
 */
public final class UnderArmourLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** How far the suit sits out from the skin (model pixels): over it, under a chestplate's 1.0. */
	static final float SIT = 0.3F;
	/**
	 * How far a haubergeon sits out: over the doublet, and off the leggings' 0.5 (it sat at their very depth, so the two
	 * fought where they met at the waist and hips; and a ki glow's 0.45 a little way in).
	 */
	static final float MAIL_SIT = 0.47F;
	static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("under_armour"), "main");
	static final ModelLayerLocation MAIL_LAYER = new ModelLayerLocation(JaymosKingdoms.id("under_armour_mail"), "main");
	/**
	 * (Mordhau harness 4) Hose, on the legs alone: they sit out from the skin less than the suit does. Close to the leg, just past
	 * MCA's clothes (0.0625), so a pair reads as cloth on the leg and not as a box round it (Andy, 2026-12-14: "what is this white
	 * on various npc and player legs?").
	 */
	static final ModelLayerLocation HOSE_LAYER = new ModelLayerLocation(JaymosKingdoms.id("under_armour_hose"), "main");
	static final float HOSE_SIT = 0.12F;
	private static final Identifier HAUBERGEON = JaymosKingdoms.id("textures/entity/under_armour/haubergeon.png");
	private static final Identifier DOUBLET = JaymosKingdoms.id("textures/entity/under_armour/doublet.png");
	private static final Identifier MAIL = JaymosKingdoms.id("textures/entity/under_armour/gambeson_mail.png");
	private static final Identifier IRON = JaymosKingdoms.id("textures/entity/under_armour/gambeson_iron.png");
	/** The other shirts of the harness (Harness 6): the aketon (tinted, as the doublet), the fur jerkin, the jazerant. */
	private static final Identifier AKETON = JaymosKingdoms.id("textures/entity/under_armour/aketon.png");
	private static final Identifier FUR_JERKIN = JaymosKingdoms.id("textures/entity/under_armour/fur_jerkin.png");
	private static final Identifier JAZERANT = JaymosKingdoms.id("textures/entity/under_armour/jazerant.png");
	/** An undyed aketon's colour (pale linen; the generator's DYED). */
	static final int AKETON_UNDYED = 0xD8CCB0;
	/** An undyed doublet's colour (brown leather, as vanilla's). */
	static final int UNDYED = 0xA06540;

	/**
	 * (Mordhau harness 3) A shirt of padding or mail drawn on the body and arms: its sheet, the colour an undyed one is tinted with
	 * (-1: drawn as painted) and, for a piece of two colours, a second sheet tinted with its second colour (the dye it was made with,
	 * else {@code secondUndyed}). The generator is kingdoms/tools/gen_heraldry_body.py.
	 */
	private record Sheet(Identifier texture, int undyed, @Nullable Identifier second, int secondUndyed) {
		static Sheet of(String name, int undyed, int secondUndyed) {
			return new Sheet(JaymosKingdoms.id("textures/entity/under_armour/" + name + ".png"), undyed,
				secondUndyed < 0 ? null : JaymosKingdoms.id("textures/entity/under_armour/" + name + "_second.png"), secondUndyed);
		}
	}

	private static final Sheet DOUBLET_SHEET = new Sheet(DOUBLET, UNDYED, null, -1), HAUBERGEON_SHEET = new Sheet(HAUBERGEON, -1, null, -1);
	/** Every padding and mail piece with a sheet of its own, by item name (the doublet and the haubergeon are the rest). */
	private static final Map<String, Sheet> SHEETS = Map.ofEntries(Map.entry("aketon", new Sheet(AKETON, AKETON_UNDYED, null, -1)),
		Map.entry("fur_jerkin", new Sheet(FUR_JERKIN, -1, null, -1)), Map.entry("jazerant", new Sheet(JAZERANT, -1, null, -1)),
		Map.entry("chequered_gambeson", Sheet.of("chequered_gambeson", 0x8E2B2B, 0xE8E0CC)), Map.entry("linen_shirt", Sheet.of("linen_shirt", 0xECE6D6, -1)),
		Map.entry("wool_tunic", Sheet.of("wool_tunic", 0x6B5A44, -1)), Map.entry("cloth_vest", Sheet.of("cloth_vest", 0x7A6A48, -1)),
		Map.entry("leather_jack", Sheet.of("leather_jack", -1, -1)), Map.entry("landsknecht_doublet", Sheet.of("landsknecht_doublet", 0x2B4A8E, 0xD8B034)),
		Map.entry("mail_hauberk", Sheet.of("mail_hauberk", -1, -1)), Map.entry("plated_mail", Sheet.of("plated_mail", -1, -1)),
		Map.entry("scale_shirt", Sheet.of("scale_shirt", -1, -1)), Map.entry("quilted_coat", Sheet.of("quilted_coat", 0xCEBE96, -1)));

	private final Suit suit;
	private final Suit mail;
	/** Hose on both legs, on the wearer's left leg alone and on the right alone (a piece of two colours has one on each). */
	private final Legs hose, hoseLeft, hoseRight;

	private UnderArmourLayer(RenderLayerParent<S, HumanoidModel<S>> renderer, EntityRendererProvider.Context context) {
		super(renderer);
		this.suit = new Suit(context.bakeLayer(LAYER), this::getParentModel);
		this.mail = new Suit(context.bakeLayer(MAIL_LAYER), this::getParentModel);
		this.hose = new Legs(context.bakeLayer(HOSE_LAYER), this::getParentModel, true, true);
		this.hoseLeft = new Legs(context.bakeLayer(HOSE_LAYER), this::getParentModel, true, false);
		this.hoseRight = new Legs(context.bakeLayer(HOSE_LAYER), this::getParentModel, false, true);
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(LAYER, () -> LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(SIT), 0.0F), 64, 32));
		ModelLayerRegistry.registerModelLayer(MAIL_LAYER, () -> LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(MAIL_SIT), 0.0F), 64, 32));
		ModelLayerRegistry.registerModelLayer(HOSE_LAYER, () -> LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(HOSE_SIT), 0.0F), 64, 32));
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer, context));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static UnderArmourLayer<?> create(LivingEntityRenderer<?, ?, ?> renderer, EntityRendererProvider.Context context) {
		return new UnderArmourLayer((RenderLayerParent) renderer, context);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		if (state.isBaby || state.isInvisible) {
			return;
		}
		if (PowersCover.costume(state)) {
			// over a costume, the mail shirt alone (no padding, hose or leggings' suit under it)
			harness(poseStack, collector, lightCoords, state, true);
			return;
		}
		if (PowersCover.body(state)) {
			return;
		}
		if (harness(poseStack, collector, lightCoords, state, false)) {
			return;
		}
		ItemStack chest = state.chestEquipment;
		if (!chest.isEmpty() && !chest.is(Items.ELYTRA)) {
			return;
		}
		ItemStack legs = state.legsEquipment;
		Identifier texture = texture(legs);
		if (texture == null) {
			return;
		}
		int color = -1;
		if (texture == DOUBLET) {
			DyedItemColor dyed = legs.get(DataComponents.DYED_COLOR);
			color = ARGB.opaque(dyed != null ? dyed.rgb() : UNDYED);
		}
		HumanoidModel<HumanoidRenderState> model = McaCompat.LOADED ? McaUnderArmour.model(state) : null;
		if (model == null) {
			model = this.suit;
		}
		collector.submitModel(model, state, poseStack, RenderTypes.armorCutoutNoCull(texture), lightCoords, OverlayTexture.NO_OVERLAY, color, null,
			state.outlineColor);
	}

	/**
	 * The padding and mail worn in the harness, if any: the doublet in its dye, the haubergeon over it. False when neither is
	 * worn. {@code metalOnly} (over a costume): the mail shirt alone, if it is metal ({@link HeraldryArmour#metal}).
	 */
	private boolean harness(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, boolean metalOnly) {
		java.util.List<ItemStack> worn = state.getData(HeraldryLayer.HARNESS);
		if (worn == null) {
			return false;
		}
		ItemStack padding = worn.get(com.jaymoskingdoms.Harness.Slot.PADDING.ordinal());
		ItemStack mail = worn.get(com.jaymoskingdoms.Harness.Slot.MAIL.ordinal());
		if (metalOnly) {
			if (HeraldryArmour.metal(mail)) {
				HumanoidModel<HumanoidRenderState> mca = McaCompat.LOADED ? McaUnderArmour.model(state) : null;
				shirt(poseStack, collector, lightCoords, state, mca != null ? mca : this.mail, mail,
					SHEETS.getOrDefault(BuiltInRegistries.ITEM.getKey(mail.getItem()).getPath(), HAUBERGEON_SHEET));
			}
			return true;
		}
		// (hose are drawn first, under it all; they don't stop the leggings' suit being drawn when no shirt is worn)
		ItemStack hose = worn.get(com.jaymoskingdoms.Harness.Slot.HOSE.ordinal());
		if (!hose.isEmpty()) {
			hose(poseStack, collector, lightCoords, state, hose);
		}
		if (padding.isEmpty() && mail.isEmpty()) {
			return false;
		}
		// (MCA's body has the one armour model: the outer shirt alone goes on it)
		HumanoidModel<HumanoidRenderState> mca = McaCompat.LOADED ? McaUnderArmour.model(state) : null;
		if (!padding.isEmpty() && (mca == null || mail.isEmpty())) {
			shirt(poseStack, collector, lightCoords, state, mca != null ? mca : this.suit, padding,
				SHEETS.getOrDefault(BuiltInRegistries.ITEM.getKey(padding.getItem()).getPath(), DOUBLET_SHEET));
		}
		if (!mail.isEmpty()) {
			shirt(poseStack, collector, lightCoords, state, mca != null ? mca : this.mail, mail,
				SHEETS.getOrDefault(BuiltInRegistries.ITEM.getKey(mail.getItem()).getPath(), HAUBERGEON_SHEET));
		}
		return true;
	}

	/**
	 * (Mordhau harness 4) A pair of hose on the legs: its sheet tinted with its dye on both legs; a piece of two colours either
	 * has the dye on the wearer's left leg and the second colour on the right, or (layered) the second colour showing through the
	 * slits of the dye's on both.
	 */
	private void hose(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, ItemStack worn) {
		Hose hose = HOSES.get(BuiltInRegistries.ITEM.getKey(worn.getItem()).getPath());
		if (hose == null) {
			return;
		}
		Legs first = hose.second() == null || hose.layered() ? this.hose : this.hoseLeft;
		collector.submitModel(first, state, poseStack, RenderTypes.armorCutoutNoCull(hose.texture()), lightCoords, OverlayTexture.NO_OVERLAY,
			ARGB.opaque(DyedItemColor.getOrDefault(worn, hose.undyed())), null, state.outlineColor);
		if (hose.second() != null) {
			collector.submitModel(hose.layered() ? this.hose : this.hoseRight, state, poseStack, RenderTypes.armorCutoutNoCull(hose.second()), lightCoords,
				OverlayTexture.NO_OVERLAY, ARGB.opaque(worn.getOrDefault(HeraldryArmour.SECOND_COLOUR, hose.secondUndyed())), null, state.outlineColor);
		}
	}

	/** {@code worn}'s sheet on {@code model}: tinted with its dye if it takes one, then the second colour's sheet if it has two colours. */
	private void shirt(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, HumanoidModel<HumanoidRenderState> model, ItemStack worn, Sheet sheet) {
		int color = sheet.undyed() < 0 ? -1 : ARGB.opaque(DyedItemColor.getOrDefault(worn, sheet.undyed()));
		collector.submitModel(model, state, poseStack, RenderTypes.armorCutoutNoCull(sheet.texture()), lightCoords, OverlayTexture.NO_OVERLAY, color, null,
			state.outlineColor);
		if (sheet.second() != null) {
			collector.submitModel(model, state, poseStack, RenderTypes.armorCutoutNoCull(sheet.second()), lightCoords, OverlayTexture.NO_OVERLAY,
				ARGB.opaque(worn.getOrDefault(HeraldryArmour.SECOND_COLOUR, sheet.secondUndyed())), null, state.outlineColor);
		}
	}

	/** The suit that comes with {@code legs}, or null for none (no leggings, or a kind without one). */
	private static @Nullable Identifier texture(ItemStack legs) {
		if (legs.is(Items.LEATHER_LEGGINGS)) {
			return DOUBLET;
		}
		if (legs.is(Items.CHAINMAIL_LEGGINGS)) {
			return MAIL;
		}
		if (legs.is(Items.IRON_LEGGINGS)) {
			return IRON;
		}
		return null;
	}

	/** (Mordhau harness 4) A pair of hose's sheet: its texture, the colour an undyed pair is tinted with, a second sheet and its colour (-1: none), and whether that shows through the first's slits (else it is the right leg's). */
	private record Hose(Identifier texture, int undyed, @Nullable Identifier second, int secondUndyed, boolean layered) {
		static Hose of(String name, int undyed, int secondUndyed, boolean layered) {
			return new Hose(JaymosKingdoms.id("textures/entity/under_armour/" + name + ".png"), undyed,
				secondUndyed < 0 ? null : JaymosKingdoms.id("textures/entity/under_armour/" + name + "_second.png"), secondUndyed, layered);
		}
	}

	/** Every pair of hose, by item name (gen_heraldry_legs.py's UNDYED). */
	private static final Map<String, Hose> HOSES = Map.ofEntries(Map.entry("shorts", Hose.of("shorts", 0xB8A878, -1, false)),
		Map.entry("breeches", Hose.of("breeches", 0x6B5A44, -1, false)), Map.entry("baggy_breeches", Hose.of("baggy_breeches", 0x7A6A48, -1, false)),
		Map.entry("linen_hose", Hose.of("linen_hose", 0xECE6D6, -1, false)), Map.entry("joined_hose", Hose.of("joined_hose", 0x8E2B2B, 0x2B4A8E, false)),
		Map.entry("riding_hose", Hose.of("riding_hose", 0x5E4A32, -1, false)), Map.entry("landsknecht_hose", Hose.of("landsknecht_hose", 0x2B4A8E, 0xD8B034, true)));

	/** Hose: the legs alone (the wearer's left, right or both), posed as the wearer is. */
	private static final class Legs extends WornModel {
		private final boolean left, right;

		Legs(ModelPart root, Supplier<HumanoidModel<?>> wearer, boolean left, boolean right) {
			super(root, wearer);
			this.left = left;
			this.right = right;
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			this.head.visible = false;
			this.hat.visible = false;
			this.body.visible = false;
			this.rightArm.visible = false;
			this.leftArm.visible = false;
			this.leftLeg.visible = this.left;
			this.rightLeg.visible = this.right;
		}
	}

	/** The suit: body and arms only, posed as the wearer is. */
	private static final class Suit extends WornModel {
		Suit(ModelPart root, Supplier<HumanoidModel<?>> wearer) {
			super(root, wearer);
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			this.head.visible = false;
			this.hat.visible = false;
			this.rightLeg.visible = false;
			this.leftLeg.visible = false;
		}
	}
}
