package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Harness;
import com.jaymoskingdoms.HeraldryArmour;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.client.bb.BbModel;
import com.jaymoskingdoms.client.disasters.WindCloth;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import org.jspecify.annotations.Nullable;

/**
 * {@link HeraldryArmour}'s harness, drawn over anything humanoid that wears it: each piece its own baked model
 * (kingdoms/tools/gen_heraldry_armour.py), hung on the wearer's head, body, arms and legs ({@link WornModel}, so it
 * takes every pose the vanilla armour does). The helm, cuirass and sabatons come from the armour slots; the spaulders,
 * arm harness, gauntlets, cuisses, greaves, the giornea or cloak, the hood and the crest from the {@link Harness} (put
 * on the render state by {@link #extract}). The padding and mail under it all are {@link UnderArmourLayer}'s.
 * <p>
 * A plate piece's texture is its finish's; cloth is tinted with its dye. A visored helm's visor turns up when it is
 * raised, and a crest (its beast, on a torse in the crest's dye) is lifted to stand on whichever helm is under it.
 * <p>
 * Over a Jaymo's Powers costume (Andy, 2026-11-29: "you need to be able to wear harness gear over the costumes ... only
 * the metal and chain gear") only the metal and mail is drawn ({@link HeraldryArmour#metal}): the cuirass, sabatons,
 * spaulders, arm harness, gauntlets, cuisses, greaves and the rest, but not the cloth, the hood or the crest (the
 * costume keeps the head). The costume hides its own trim where they sit ({@link #costumeBands}), so the two don't clip.
 */
public final class HeraldryLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** How far a raised visor is turned up (radians). */
	static final float VISOR_LIFT = 65.0F * Mth.DEG_TO_RAD;
	/** What a wearer has in the harness, by {@link Harness.Slot#ordinal()}; null for none. */
	static final RenderStateDataKey<List<ItemStack>> HARNESS = RenderStateDataKey.create(() -> "jaymoskingdoms:harness");

	/** How each loose piece (a hood, an over-garment) is drawn fitted to what is under it ({@link HarnessFit}), by model; set as the layer submits. */
	static final RenderStateDataKey<Map<String, HarnessFit.Fit>> FITS = RenderStateDataKey.create(() -> "jaymoskingdoms:harness_fit");

	/** What the wind does to the wearer's cloak: {back, side, flutter} in radians, from {@link WindCloth}; null for none. */
	static final RenderStateDataKey<float[]> WIND = RenderStateDataKey.create(() -> "jaymoskingdoms:cloak_wind");

	/** The model's bones, and the wearer's bone each hangs on. */
	private static final Map<String, String> BONES = Map.of("armorHead", "head", "armorBody", "body", "armorRightArm", "right_arm",
		"armorLeftArm", "left_arm", "armorRightLeg", "right_leg", "armorLeftLeg", "left_leg", "armorRightBoot", "right_leg", "armorLeftBoot", "left_leg");
	/** The harness places drawn here, innermost first. */
	private static final Harness.Slot[] DRAWN = {Harness.Slot.HOSE, Harness.Slot.PADDING, Harness.Slot.MAIL, Harness.Slot.SHINS, Harness.Slot.THIGHS, Harness.Slot.WAIST, Harness.Slot.HANDS, Harness.Slot.ARMS,
		Harness.Slot.NECK, Harness.Slot.SHOULDERS, Harness.Slot.OVER, Harness.Slot.HOOD, Harness.Slot.CREST};
	/** An undyed piece of cloth's colour, by piece (as its icon's: the generator's DYED). */
	private static final Map<String, Integer> UNDYED = Map.of("giornea", 0x8E2B2B, "cloak", 0x4A5568, "torn_cloak", 0x5A5246, "hood", 0x4A5568,
		"torn_hood", 0x5A5246, "tabard", 0x2B4A8E, "coat_of_plates", 0x7A2E2A);
	static final int TORSE_UNDYED = 0xB02E26;
	/** (Mordhau harness 2) The new cloth's undyed colours (gen_heraldry_hoods.py's DYED), and the second colour of a two-coloured piece made without one. */
	private static final Map<String, Integer> HOOD_UNDYED = Map.ofEntries(Map.entry("tight_hood", 0x6B5A44), Map.entry("monks_cowl", 0x5A4632),
		Map.entry("clerics_mantle", 0x8E2B2B), Map.entry("arming_cap", 0xD8CCB0), Map.entry("linen_coif", 0xECE6D6), Map.entry("bag_hat", 0x6E7F4A),
		Map.entry("archers_cap", 0x3F6B3A), Map.entry("hunters_hat", 0x5E4A32), Map.entry("landsknecht_bonnet", 0xA02828), Map.entry("turban", 0xE8E0CC),
		Map.entry("veiled_turban", 0x3A5A8E), Map.entry("jesters_hood", 0xB02E26));
	private static final Map<String, Integer> SECOND_UNDYED = Map.of("landsknecht_bonnet", 0xF0C838, "jesters_hood", 0xE8C83A, "jesters_motley", 0xE8C83A, "embroidered_skirt", 0xE8C83A, "landsknecht_hose", 0xD8B034,
		"landsknecht_doublet", 0xD8B034);
	/** (Mordhau harness 3) The body's cloth models' undyed colours (gen_heraldry_body.py's UNDYED), and the colour a covered plate piece shows undyed. */
	private static final Map<String, Integer> BODY_UNDYED = Map.ofEntries(Map.entry("wool_tunic", 0x6B5A44), Map.entry("quilted_coat", 0xCEBE96),
		Map.entry("surcoat", 0x2B4A8E), Map.entry("torn_surcoat", 0x5A5246), Map.entry("monks_robe", 0x5A4632), Map.entry("kaftan", 0x2F5A7A),
		Map.entry("jesters_motley", 0xB02E26), Map.entry("sash", 0xB02E26), Map.entry("ailettes", 0x2B4A8E), Map.entry("brigandine_coat", 0x7A2E2A),
		// (Mordhau harness 4, gen_heraldry_legs.py's UNDYED) the waist's and the legs' cloth
		Map.entry("coat_of_plates_skirt", 0x7A2E2A), Map.entry("padded_skirt", 0xD8CCB0), Map.entry("cloth_skirt", 0x6B5A44), Map.entry("short_skirt", 0x6E7F4A),
		Map.entry("long_skirt", 0x4A5568), Map.entry("apron", 0xCEBE96), Map.entry("pleated_base", 0x8E2B2B), Map.entry("embroidered_skirt", 0x2B4A8E),
		Map.entry("leg_wraps", 0xB8A878), Map.entry("baggy_breeches", 0x7A6A48), Map.entry("landsknecht_hose", 0x2B4A8E),
		Map.entry("landsknecht_doublet", 0x2B4A8E));
	private static final int COVERED_UNDYED = 0x7A2E3A;
	/** Dyed pieces with parts drawn as they are painted (feathers, bells, gilt: heraldry_PIECE_fixed). */
	private static final Set<String> TRIMMED = Set.of("clerics_mantle", "archers_cap", "hunters_hat", "landsknecht_bonnet", "turban", "veiled_turban",
		"jesters_hood", "surcoat", "torn_surcoat", "monks_robe", "kaftan", "jesters_motley", "ailettes", "coat_of_plates_skirt", "padded_skirt", "cloth_skirt", "short_skirt",
		"long_skirt", "apron", "pleated_base");
	/** Hats, worn bare-headed: not drawn under a helm (the hood, cowl, mantle, caps and coifs go on over or under one). */
	private static final Set<String> HATS = Set.of("tight_hood", "headsmans_hood", "bag_hat", "archers_cap", "field_hat", "hunters_hat",
		"landsknecht_bonnet", "fur_hat", "turban", "veiled_turban", "jesters_hood", "laurel_wreath");
	/** Crests worn without a torse under them (the crown rings the helm; the orle is worn in the torse's place), and crests in the torse's dye. */
	private static final Set<String> NO_TORSE = Set.of("crest_crown", "orle"), DYED_CRESTS = Set.of("orle", "crest_mantling");
	/** Any ruler's crown over a helm: one box (gen_heraldry_hoods.py), drawn with the crown's own armour-layer sheet. */
	private static final String CROWN_OVER_HELM = "heraldry_crown_over_helm";
	/** How many ordinaries a tabard's arms can show (the generator's ORDINARIES, one sheet each: heraldry_tabard_arms_N). */
	static final int ORDINARIES = 18;
	/** The share of a plate piece's durability gone when it shows dents, and when it shows many. */
	static final float DENTED = 0.5F, BATTERED = 0.8F;
	private static final String TORSE = "heraldry_torse";

	/** The models, each read once, and the textures by name. */
	private static final Map<String, BbModel> MODELS = new HashMap<>();
	private static final Map<String, Identifier> TEXTURES = new HashMap<>();

	/** This renderer's copy of each model it has drawn, hung on its own body. */
	private final Map<String, Worn> worn = new HashMap<>();

	private HeraldryLayer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
	}

	/** Puts this layer on every humanoid renderer. */
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static HeraldryLayer<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new HeraldryLayer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: what {@code entity} has in the harness. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(HARNESS, entity.hasAttached(Harness.WORN) ? com.jaymoskingdoms.HarnessWing.seen(entity) : null);
		state.setData(WIND, cloakWind(entity));
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		// (what is on so far, innermost first, so the hoods and over-garments are drawn close over it: HarnessFit)
		// (over a costume, only the metal and mail)
		boolean costume = PowersCover.costume(state);
		List<ItemStack> harness = state.getData(HARNESS);
		HarnessFit.Shell shell = new HarnessFit.Shell(foreign(state.headEquipment), foreign(state.chestEquipment), foreign(state.legsEquipment),
			foreign(state.feetEquipment), harness != null && !harness.get(Harness.Slot.MAIL.ordinal()).isEmpty());
		Map<String, HarnessFit.Fit> fits = new HashMap<>();
		state.setData(FITS, fits);
		for (ItemStack stack : new ItemStack[] {state.feetEquipment, state.chestEquipment, state.headEquipment}) {
			HeraldryArmour.Piece piece = HeraldryArmour.of(stack);
			if (piece != null && piece.slot() == null && (!costume || HeraldryArmour.metal(piece))) {
				// (the coat of plates is cloth outside, in its dye; plate covered in cloth the same)
				draw(poseStack, collector, lightCoords, state, piece.model(), texture(piece, stack), tint(piece, stack));
				dents(poseStack, collector, lightCoords, state, piece, stack);
				cover(shell, piece.model(), null);
			}
		}
		if (harness == null) {
			return;
		}
		for (Harness.Slot slot : DRAWN) {
			ItemStack stack = harness.get(slot.ordinal());
			if (costume && !overCostume(slot, stack)) {
				continue;
			}
			if (slot == Harness.Slot.CREST && HeraldryArmour.regaliaCrown(stack)) {
				// a ruler's crown over the helm, in its own sheet
				draw(poseStack, collector, lightCoords, state, CROWN_OVER_HELM, "equipment/humanoid/" + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), -1);
				continue;
			}
			HeraldryArmour.Piece piece = HeraldryArmour.of(stack);
			if (piece == null || piece.model().isEmpty()) {
				continue;
			}
			if (slot == Harness.Slot.CREST) {
				// the torse in the crest's dye, and the beast (or horns, or wings) on it
				int dye = ARGB.opaque(DyedItemColor.getOrDefault(stack, TORSE_UNDYED));
				if (!NO_TORSE.contains(piece.name())) {
					draw(poseStack, collector, lightCoords, state, TORSE, TORSE, dye);
				}
				if (!piece.model().equals(TORSE)) {
					draw(poseStack, collector, lightCoords, state, piece.model(), "heraldry_" + piece.name(), DYED_CRESTS.contains(piece.name()) ? dye : -1);
				}
			} else if (slot == Harness.Slot.HOOD && HATS.contains(piece.name()) && !state.headEquipment.isEmpty()
				|| (piece.name().equals("bevor") || piece.name().equals("armet_wrapper")) && sallet(state.headEquipment)) {
				// a hat isn't worn under a helm, and the sallet has its own bevor
				continue;
			} else {
				// a hood or an over-garment, cut to go over a helm and plate, drawn close over what is on (HarnessFit)
				HarnessFit.Fit fit = null;
				if ((slot == Harness.Slot.WAIST || slot == Harness.Slot.MAIL || slot == Harness.Slot.OVER || slot == Harness.Slot.HOOD) && !HATS.contains(piece.name())) {
					Worn worn = worn(piece.model());
					fit = worn == null ? null : shell.fit(worn.bounds);
					if (fit != null) {
						fits.put(piece.model(), fit);
					}
				}
				cover(shell, piece.model(), fit);
				draw(poseStack, collector, lightCoords, state, piece.model(), texture(piece, stack), tint(piece, stack));
				dents(poseStack, collector, lightCoords, state, piece, stack);
				// (Mordhau harness 2) feathers, bells and gilt as they are painted, and the second colour's cloth in it
				if (TRIMMED.contains(piece.name())) {
					draw(poseStack, collector, lightCoords, state, piece.model(), "heraldry_" + piece.name() + "_fixed", -1);
				}
				Integer second = SECOND_UNDYED.get(piece.name());
				if (second != null) {
					draw(poseStack, collector, lightCoords, state, piece.model(), "heraldry_" + piece.name() + "_second",
						ARGB.opaque(stack.getOrDefault(HeraldryArmour.SECOND_COLOUR, second)));
				}
				// a tabard in a realm's arms: its ordinary laid over the field, front and back, in the charge's colour
				HeraldryArmour.Arms arms = stack.get(HeraldryArmour.ARMS);
				if (arms != null && arms.ordinary() >= 0 && arms.ordinary() < ORDINARIES) {
					// (the ailettes' boards carry them on a sheet of their own)
					draw(poseStack, collector, lightCoords, state, piece.model(), (piece.name().equals("ailettes") ? "heraldry_ailettes_arms_" : "heraldry_tabard_arms_")
						+ arms.ordinary(), ARGB.opaque(arms.charge()));
				}
			}
		}
	}

	/** Whether {@code stack}, worn in {@code slot}, is drawn over a costume: metal or mail, and off the head (the costume's). */
	static boolean overCostume(Harness.Slot slot, ItemStack stack) {
		return slot != Harness.Slot.HOOD && slot != Harness.Slot.CREST && HeraldryArmour.metal(stack);
	}

	/** The bones {@link #costumeBands} answers for, in its order. */
	private static final String[] BAND_BONES = {"body", "right_arm", "left_arm", "right_leg", "left_leg"};
	/** How high a mail shirt's sheet ({@link UnderArmourLayer}) reaches on each of those bones at the least: the body, the upper arms. */
	private static final float[][] MAIL_BANDS = {{0.0F, 12.0F}, {-2.0F, 4.0F}, {-2.0F, 4.0F}, null, null};
	/** Per model, how high its boxes reach on each of {@link #BAND_BONES} ({minY, maxY}, or null for none there). */
	private static final Map<String, float[][]> MODEL_BANDS = new HashMap<>();

	/**
	 * For Jaymo's Powers' costume (its {@code CostumeModels}, by reflection): where the metal and mail drawn over a costume
	 * sits on the player whose render state this is, so the costume hides its own trim there (its pads, bracers, belts,
	 * boots stand out past the suit and would poke through the plate). Per bone (body, right arm, left arm, right leg,
	 * left leg), the heights covered as pairs {minY, maxY, minY, maxY...} in the bone's own pixels; null for a bone with
	 * nothing on it, and null altogether when no costume is worn or nothing metal is drawn over it.
	 */
	public static float @Nullable [] @Nullable [] costumeBands(Object state) {
		if (!(state instanceof HumanoidRenderState humanoid) || !PowersCover.costume(humanoid)) {
			return null;
		}
		List<float[]>[] bands = null;
		for (ItemStack stack : new ItemStack[] {humanoid.chestEquipment, humanoid.legsEquipment, humanoid.feetEquipment}) {
			HeraldryArmour.Piece piece = HeraldryArmour.of(stack);
			if (piece != null && piece.slot() == null && HeraldryArmour.metal(piece)) {
				bands = addBands(bands, modelBands(piece.model()));
			}
		}
		List<ItemStack> harness = humanoid.getData(HARNESS);
		if (harness != null) {
			for (Harness.Slot slot : DRAWN) {
				ItemStack stack = harness.get(slot.ordinal());
				if (!overCostume(slot, stack)) {
					continue;
				}
				HeraldryArmour.Piece piece = HeraldryArmour.of(stack);
				if (slot == Harness.Slot.MAIL) {
					bands = addBands(bands, MAIL_BANDS);
				}
				if (piece != null && !piece.model().isEmpty()) {
					bands = addBands(bands, modelBands(piece.model()));
				}
			}
		}
		if (bands == null) {
			return null;
		}
		float[][] out = new float[BAND_BONES.length][];
		for (int i = 0; i < out.length; i++) {
			if (bands[i] != null) {
				out[i] = new float[bands[i].size() * 2];
				for (int j = 0; j < bands[i].size(); j++) {
					out[i][j * 2] = bands[i].get(j)[0];
					out[i][j * 2 + 1] = bands[i].get(j)[1];
				}
			}
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private static List<float[]>[] addBands(List<float[]> @Nullable [] bands, float @Nullable [] @Nullable [] add) {
		if (bands == null) {
			bands = new List[BAND_BONES.length];
		}
		if (add != null) {
			for (int i = 0; i < add.length; i++) {
				if (add[i] != null) {
					if (bands[i] == null) {
						bands[i] = new java.util.ArrayList<>();
					}
					bands[i].add(add[i]);
				}
			}
		}
		return bands;
	}

	/** How high {@code model}'s boxes reach on each of {@link #BAND_BONES} (read once); null for a model the mod doesn't have. */
	private static float @Nullable [] @Nullable [] modelBands(String model) {
		if (MISSING.contains(model)) {
			return null;
		}
		return MODEL_BANDS.computeIfAbsent(model, name -> {
			BbModel bb;
			try {
				bb = MODELS.computeIfAbsent(name, HarnessFit::load);
			} catch (IllegalStateException e) {
				MISSING.add(name);
				return null;
			}
			float[][] out = new float[BAND_BONES.length][];
			BONES.forEach((piece, bone) -> {
				float[] box = bb.bounds(piece);
				for (int i = 0; box != null && i < BAND_BONES.length; i++) {
					if (BAND_BONES[i].equals(bone)) {
						out[i] = out[i] == null ? new float[] {box[2], box[3]} : new float[] {Math.min(out[i][0], box[2]), Math.max(out[i][1], box[3])};
					}
				}
			});
			return out;
		});
	}

	/**
	 * (Harness 5) Plate shows its wear: past {@link #DENTED} of its durability gone it is dented and scratched, past
	 * {@link #BATTERED} badly (the generator's {@code heraldry_PIECE_dents1} and {@code _dents2}, over any finish).
	 */
	private void dents(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, HeraldryArmour.Piece piece, ItemStack stack) {
		if (!piece.plate() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0 || HeraldryArmour.COVERED.equals(HeraldryArmour.finish(stack))) {
			return;
		}
		float worn = stack.getDamageValue() / (float)stack.getMaxDamage();
		int stage = worn >= BATTERED ? 2 : worn >= DENTED ? 1 : 0;
		if (stage > 0) {
			draw(poseStack, collector, lightCoords, state, piece.model(), "heraldry_" + piece.name() + "_dents" + stage, -1);
		}
	}

	/** The wind on a cloak {@code entity} wears over its harness: its cape streams back, sideways and flutters; null when it wears none or the air is still. */
	private static float @Nullable [] cloakWind(LivingEntity entity) {
		if (!entity.hasAttached(Harness.WORN)) {
			return null;
		}
		HeraldryArmour.Piece piece = HeraldryArmour.of(com.jaymoskingdoms.HarnessWing.seen(entity).get(Harness.Slot.OVER.ordinal()));
		if (piece == null || !piece.model().endsWith("cloak")) {
			return null;
		}
		return WindCloth.cape(entity);
	}

	/** An undyed piece of cloth's colour, or null for a piece that isn't dyed. */
	private static @Nullable Integer undyed(String name) {
		Integer undyed = UNDYED.get(name);
		if (undyed == null) {
			undyed = HOOD_UNDYED.get(name);
		}
		return undyed != null ? undyed : BODY_UNDYED.get(name);
	}

	/** The colour a piece is drawn tinted with: its dye if it is cloth, or plate covered in cloth (the cloth's colour); -1 for anything else. */
	private static int tint(HeraldryArmour.Piece piece, ItemStack stack) {
		Integer undyed = undyed(piece.name());
		if (undyed == null && piece.plate() && HeraldryArmour.COVERED.equals(HeraldryArmour.finish(stack))) {
			undyed = COVERED_UNDYED;
		}
		return undyed == null ? -1 : ARGB.opaque(DyedItemColor.getOrDefault(stack, undyed));
	}

	/** Whether {@code stack} is armour from anywhere but the harness (vanilla's, the Armory's, another mod's), which {@link HarnessFit} doesn't measure. */
	private static boolean foreign(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		HeraldryArmour.Piece piece = HeraldryArmour.of(stack);
		return piece == null || piece.slot() != null;
	}

	/** Adds {@code model}, drawn {@code fit} smaller (null for as made), to what {@code shell} has on. */
	private void cover(HarnessFit.Shell shell, String model, HarnessFit.@Nullable Fit fit) {
		Worn worn = worn(model);
		if (worn != null) {
			shell.cover(worn.bounds, fit);
		}
	}

	/** Whether {@code helm} is the sallet, whose bevor is part of it (a bevor or wrapper in the harness isn't drawn under it). */
	private static boolean sallet(ItemStack helm) {
		HeraldryArmour.Piece piece = HeraldryArmour.of(helm);
		return piece != null && piece.name().equals("sallet");
	}

	/** A piece's texture: its own name's, and for plate its finish's. */
	private static String texture(HeraldryArmour.Piece piece, ItemStack stack) {
		String finish = piece.plate() ? HeraldryArmour.finish(stack) : "";
		return "heraldry_" + piece.name() + (finish.isEmpty() ? "" : "_" + finish);
	}

	/**
	 * Models a piece names but the mod doesn't have, not drawn: a piece whose model was never made (Harness 3's tabard,
	 * fur-lined set and others) crashed every game that saw one worn (Andy, 2026-11-19 4:02 AM). Logged once each.
	 */
	private static final java.util.Set<String> MISSING = new java.util.HashSet<>();

	/** This renderer's copy of {@code model}, read the first time; null for a model the mod doesn't have. */
	private @Nullable Worn worn(String model) {
		if (MISSING.contains(model)) {
			return null;
		}
		try {
			return this.worn.computeIfAbsent(model, name -> new Worn(MODELS.computeIfAbsent(name, HarnessFit::load),
				this::getParentModel, name, 0));
		} catch (IllegalStateException e) {
			MISSING.add(model);
			JaymosKingdoms.LOGGER.warn("Heraldry piece model {} is missing; it isn't drawn", model, e);
			return null;
		}
	}

	private void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, String model, String texture, int color) {
		Worn piece = worn(model);
		if (piece == null) {
			return;
		}
		// (a crown over a helm is drawn with the crown's own armour-layer sheet)
		Identifier at = TEXTURES.computeIfAbsent(texture, name -> JaymosKingdoms.id(name.startsWith("equipment/") ? "textures/entity/" + name + ".png"
			: "textures/entity/bb/" + name + ".png"));
		if (McaCompat.LOADED && piece.chestCuts != null) {
			int cut = McaHarnessFit.chestCut(state);
			if (cut > 0) {
				if (piece.chestCuts[cut - 1] == null) {
					piece.chestCuts[cut - 1] = new Worn(MODELS.get(model), this::getParentModel, model, cut);
				}
				piece = piece.chestCuts[cut - 1];
			}
		}
		collector.submitModel(piece, state, poseStack, RenderTypes.armorCutoutNoCull(at), lightCoords, OverlayTexture.NO_OVERLAY, color, null, state.outlineColor);
	}

	/** Right before {@code model} is drawn, with every pose laid on it: the cloth of one of these pieces hung by its limbs as they are now. */
	public static void hang(Model<?> model) {
		if (model instanceof Worn worn) {
			worn.hang();
		} else if (model instanceof ReverentLayer.Hung hung) {
			hung.hang();
		}
	}

	/** One piece's model on the wearer's body. A helm turns its visor up when raised; a crest stands as high as the helm under it. */
	private static final class Worn extends WornModel {
		private final @Nullable ModelPart visor;
		/** The crest's own bone, lifted for a tall helm (null for anything else, and for horns and wings, which grow from the helm's sides). */
		private final @Nullable ModelPart crest;
		/** The cloak's cape, which the wind moves (null for anything else). */
		private final @Nullable ModelPart cape;
		/** How the cape hung before it was lifted off the legs and arms, and after. */
		private float capeHung, capeShown;
		/** The model's name, and the box round its cubes on each of the wearer's bones (by skeleton name; {@link HarnessFit}). */
		private final String name;
		final Map<String, float[]> bounds = new HashMap<>();
		/** The cloth on the body cut off to move with the arms and legs ({@link HarnessDrape}); null for a piece with none. */
		private final HarnessDrape.@Nullable Parts drape;

		private Worn @Nullable [] chestCuts;

		Worn(BbModel model, Supplier<HumanoidModel<?>> wearer, String name, int cut) {
			this(model, HarnessDrape.cut(model, "armorBody", cut), wearer, name);
			float[] torso = this.bounds.get("body");
			this.chestCuts = cut == 0 && torso != null && torso[2] < 7.0F && torso[4] < -2.0F ? new Worn[6] : null;
		}

		private Worn(BbModel model, HarnessDrape.@Nullable Cut cut, Supplier<HumanoidModel<?>> wearer, String name) {
			super(cut == null ? ReverentLayer.skeleton(model, BONES) : ReverentLayer.skeleton(model, BONES, p -> p.equals("armorBody") ? cut.body() : model.find(p)),
				wearer);
			this.drape = cut == null ? null : cut.parts();
			this.visor = model.find("visor");
			// (the crown, antlers, horns and wings are fixed round or to the sides of the helm, not on its crown)
			boolean stands = name.equals(TORSE) || name.equals("heraldry_orle") || name.startsWith("heraldry_crest_") && !name.equals("heraldry_crest_horns")
				&& !name.equals("heraldry_crest_wings") && !name.equals("heraldry_crest_crown") && !name.equals("heraldry_crest_antlers");
			this.crest = stands ? model.find("armorHead") : null;
			this.cape = name.endsWith("cloak") ? model.find("cape") : null;
			this.name = name;
			BONES.forEach((piece, bone) -> {
				float[] box = model.bounds(piece);
				if (box != null) {
					this.bounds.merge(bone, box, (a, b) -> {
						for (int i = 0; i < 6; i++) {
							a[i] = i % 2 == 0 ? Math.min(a[i], b[i]) : Math.max(a[i], b[i]);
						}
						return a;
					});
				}
			});
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			ItemStack helm = state.headEquipment;
			if (this.visor != null && helm.getOrDefault(HeraldryArmour.VISOR_UP, false)) {
				this.visor.xRot -= VISOR_LIFT;
			}
			// fitted close over what is under it (HarnessFit), the cloak's cape hanging nearer the back
			Map<String, HarnessFit.Fit> fits = state.getData(FITS);
			HarnessFit.Fit fit = fits == null ? null : fits.get(this.name);
			if (fit != null) {
				fit.apply(this);
				if (this.cape != null && fit.body() != null) {
					this.cape.xRot *= HarnessFit.CAPE_TILT;
				}
			}
			float[] wind = state.getData(WIND);
			if (this.cape != null && wind != null) {
				this.cape.xRot += wind[0] + wind[2] * Mth.sin(state.ageInTicks * WindCloth.FLAP_SPEED);
				this.cape.zRot += wind[1];
			}
			if (this.crest != null) {
				HeraldryArmour.Piece under = HeraldryArmour.of(helm);
				if (under != null) {
					this.crest.y -= under.crestRise();
				}
			}
			if (McaCompat.LOADED) {
				// (Andy, 2026-11-19) fitted to the body MCA draws: its head size, breasts and clothes
				McaHarnessFit.fit(this, state);
			}
			if (this.cape != null) {
				this.capeHung = this.capeShown = this.cape.xRot;
			}
			hang();
		}

		/** The cloth over the shoulders turned with the arms, the skirts swung with the legs, the cape lifted off them. */
		private void hang() {
			if (this.drape != null) {
				HarnessDrape.pose(this, this.drape);
			}
			if (this.cape != null && this.cape.xRot == this.capeShown) {
				this.cape.xRot = this.capeShown = HarnessDrape.capeClear(this, this.capeHung);
			}
		}
	}
}
