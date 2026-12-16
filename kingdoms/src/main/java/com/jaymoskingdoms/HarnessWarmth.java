package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What the harness worn over the armour does for body heat (Kitchen's {@code BodyHeat.addWorn} and
 * {@code ArmourKinds.addLayers}): furs, cloaks, hoods and padding keep the cold off, turbans and wide hats keep the sun
 * off. Counted in Kitchen's warm and cool pieces (one piece is a wool shirt's worth).
 * <p>
 * Andy's armour-warmth picks (2026-12-16): every layer of cloth keeps some cold out (a quarter of a wool shirt, padding
 * and the wool tunic a half, furs a whole); plate lined with fur or quilting is half a wool shirt warm. What each piece is
 * made of (plate, mail, leather, padding, fur, cloth) is in Kitchen's {@code armour_kind} tags; which part of the body each
 * place covers and which layer it is, here ({@link #layers}), so Kitchen can tell padding under the plate from padding
 * elsewhere, and the three layers on the body (under, mail or chest piece, over-garment) that trap air between them.
 */
public final class HarnessWarmth {
	/** Warm pieces each harness piece counts as, by item id. */
	static final Map<String, Float> WARM = Map.ofEntries(
		// furs
		Map.entry("fur_hat", 1.0F), Map.entry("fur_hood", 1.0F), Map.entry("fur_jerkin", 1.0F),
		// padding, wool and the heavier cloth
		Map.entry("aketon", 0.5F), Map.entry("arming_doublet", 0.5F), Map.entry("chequered_gambeson", 0.5F),
		Map.entry("landsknecht_doublet", 0.5F), Map.entry("quilted_coat", 0.5F), Map.entry("wool_tunic", 0.5F),
		Map.entry("leather_jack", 0.5F), Map.entry("riding_hose", 0.5F),
		Map.entry("cloak", 0.5F), Map.entry("hood", 0.5F), Map.entry("monks_cowl", 0.5F),
		// every other piece of cloth: a quarter of a wool shirt
		Map.entry("arming_cap", 0.25F), Map.entry("torn_cloak", 0.25F), Map.entry("torn_hood", 0.25F),
		Map.entry("padded_cuisses", 0.25F), Map.entry("padded_skirt", 0.25F),
		Map.entry("linen_shirt", 0.25F), Map.entry("cloth_vest", 0.25F),
		Map.entry("linen_hose", 0.25F), Map.entry("joined_hose", 0.25F), Map.entry("landsknecht_hose", 0.25F), Map.entry("breeches", 0.25F),
		Map.entry("baggy_breeches", 0.25F), Map.entry("shorts", 0.25F),
		Map.entry("cloth_skirt", 0.25F), Map.entry("short_skirt", 0.25F), Map.entry("long_skirt", 0.25F), Map.entry("apron", 0.25F),
		Map.entry("pleated_base", 0.25F), Map.entry("embroidered_skirt", 0.25F), Map.entry("leg_wraps", 0.25F),
		Map.entry("surcoat", 0.25F), Map.entry("torn_surcoat", 0.25F), Map.entry("tabard", 0.25F), Map.entry("giornea", 0.25F),
		Map.entry("kaftan", 0.25F), Map.entry("sash", 0.25F), Map.entry("monks_robe", 0.25F), Map.entry("jesters_motley", 0.25F),
		Map.entry("tight_hood", 0.25F), Map.entry("clerics_mantle", 0.25F), Map.entry("headsmans_hood", 0.25F), Map.entry("linen_coif", 0.25F),
		Map.entry("bag_hat", 0.25F), Map.entry("archers_cap", 0.25F), Map.entry("hunters_hat", 0.25F), Map.entry("landsknecht_bonnet", 0.25F),
		Map.entry("jesters_hood", 0.25F));
	/** Cool pieces each counts as. */
	static final Map<String, Float> COOL = Map.ofEntries(
		Map.entry("turban", 1.0F), Map.entry("veiled_turban", 1.0F), Map.entry("field_hat", 0.5F));
	/** Plate with fur or quilting inside it (the fur-lined pieces, or a fur-lined or quilted finish): this much of a warm piece. */
	static final float LINED = 0.5F;
	private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private HarnessWarmth() {
	}

	public static double warm(Player player) {
		double n = 0.0;
		for (ItemStack piece : Harness.worn(player)) {
			n += warmth(piece);
		}
		// lined plate in the armour slots (a fur-lined cuirass, a helm given the fur-lined finish)
		for (EquipmentSlot slot : ARMOUR) {
			if (lined(player.getItemBySlot(slot))) {
				n += LINED;
			}
		}
		return n;
	}

	public static double cool(Player player) {
		double n = 0.0;
		for (ItemStack piece : Harness.worn(player)) {
			n += ours(piece) ? COOL.getOrDefault(path(piece), 0.0F) : 0.0F;
		}
		return n;
	}

	/** What {@code piece}, worn in the harness, counts as in warm pieces. */
	static float warmth(ItemStack piece) {
		if (!ours(piece)) {
			return 0.0F;
		}
		return WARM.getOrDefault(path(piece), 0.0F) + (lined(piece) ? LINED : 0.0F);
	}

	/** Plate with fur or quilting inside it: the fur-lined pieces, or plate given the fur-lined or quilted finish. */
	static boolean lined(ItemStack piece) {
		HeraldryArmour.Piece made = HeraldryArmour.of(piece);
		if (made == null || !made.plate()) {
			return false;
		}
		String finish = HeraldryArmour.finish(piece);
		return made.name().startsWith("fur_lined_") || HeraldryArmour.FUR_LINED.equals(finish) || HeraldryArmour.QUILTED.equals(finish);
	}

	/** Kitchen's {@code ArmourKinds.addKindOf}: plate lined with fur or quilting is "lined_plate"; anything else is left to the tags. */
	public static @Nullable String kindOf(ItemStack piece) {
		return lined(piece) ? "lined_plate" : null;
	}

	/**
	 * Kitchen's {@code ArmourKinds.addLayers}: each harness piece worn, the part of the body its place covers, and its layer
	 * ({@code {piece, region, layer, armour, warmth}}).
	 */
	public static List<Object[]> layers(Player player) {
		List<ItemStack> worn = Harness.worn(player);
		List<Object[]> out = new ArrayList<>();
		for (Harness.Slot slot : Harness.Slot.values()) {
			ItemStack piece = worn.get(slot.ordinal());
			if (piece.isEmpty()) {
				continue;
			}
			HeraldryArmour.Piece made = HeraldryArmour.of(piece);
			String region = switch (slot) {
				case HOOD, CREST -> "head";
				case THIGHS, SHINS, HOSE, WAIST -> "legs";
				default -> "body";
			};
			String layer = switch (slot) {
				case PADDING, HOSE, HOOD -> "under";
				case MAIL -> "mid";
				case OVER -> "over";
				default -> "outer";
			};
			out.add(new Object[] {piece, region, layer, made == null ? 0 : made.armour(), warmth(piece)});
		}
		return out;
	}

	private static boolean ours(ItemStack piece) {
		return !piece.isEmpty() && JaymosKingdoms.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(piece.getItem()).getNamespace());
	}

	private static String path(ItemStack piece) {
		return BuiltInRegistries.ITEM.getKey(piece.getItem()).getPath();
	}
}
