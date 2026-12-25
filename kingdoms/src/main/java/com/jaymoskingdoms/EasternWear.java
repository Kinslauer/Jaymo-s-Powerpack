package com.jaymoskingdoms;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Which of theblackchimera's eastern pieces ({@link BlossomArmour}) a land's guards wear. Among the cherry trees the levy
 * goes in ashigaru armour and the better men in a samurai's, in the one of his four lacquers nearest the realm's colour;
 * the savanna's riders in lamellar over the deel, and the desert's in the Saracen's mail, their veterans under the Mamluk
 * helm. Half of a land's men, always the same ones, so its older harness stays in the ranks beside them.
 */
final class EasternWear {
	/** His four lacquers: the name on the piece and its colour. */
	private static final String[] LACQUER = {"black", "blue", "red", "white"};
	private static final int[] LACQUER_RGB = {0x1D1D21, 0x3C44AA, 0xB02E26, 0xF9FFFE};
	/** A kabuto's cuts, the plain ones first. A leader's is horned. */
	private static final String[] KABUTO = {"", "_halfmask", "_menpo", "_menpo_moustache", "_menpo_beard"};

	private EasternWear() {
	}

	/** Whether the man of this hash is one of the half who wear them. */
	static boolean wears(long mobHash) {
		return (mix(mobHash) & 1) == 0;
	}

	/**
	 * What a guard of {@code land} wears of it in armour slot {@code i} (0 the helm to 2 the leggings), or empty: the
	 * {@code levy}'s, a {@code knight}'s (one who {@code leads} them has horns on his kabuto), or for neither a soldier's.
	 */
	static ItemStack piece(Climate land, int i, boolean levy, boolean knight, boolean leads, int field, long mobHash) {
		return switch (land) {
			case CHERRY -> knight ? samurai(i, field, leads, mobHash) : ashigaru(i, field, !levy);
			case SAVANNA -> levy ? one(i, null, "mongol_deel", null)
				: one(i, "mongolian_lamellar_helm", "mongolian_lamellar_armour", "mongolian_lamellar_leggings");
			case DESERT, BADLANDS -> levy ? ItemStack.EMPTY : one(i, knight ? "mamluk_helm" : "saracen_helm", "saracen_armour", null);
			default -> ItemStack.EMPTY;
		};
	}

	/** {@code mob} in the whole of a samurai's armour, in the lacquer nearest {@code color}. */
	static void dress(LivingEntity mob, DyeColor color) {
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS};
		for (int i = 0; i < slots.length; i++) {
			mob.setItemSlot(slots[i], samurai(i, color.getTextureDiffuseColor() & 0xFFFFFF, false, mob.getUUID().hashCode()));
		}
	}

	static boolean wearsSamurai(LivingEntity mob) {
		ItemStack chest = mob.getItemBySlot(EquipmentSlot.CHEST);
		for (String lacquer : LACQUER) {
			if (chest.is(BlossomArmour.piece("samurai_armour_" + lacquer).getItem())) {
				return !chest.isEmpty();
			}
		}
		return false;
	}

	private static ItemStack samurai(int i, int field, boolean leads, long mobHash) {
		String lacquer = lacquer(field);
		String cut = KABUTO[Math.floorMod(mix(mobHash) >>> 8, KABUTO.length)];
		return one(i, "kabuto_" + lacquer + (leads ? "_horned" : "") + cut, "samurai_armour_" + lacquer, "samurai_leggings_" + lacquer);
	}

	private static ItemStack ashigaru(int i, int field, boolean sergeant) {
		String lacquer = lacquer(field);
		return one(i, sergeant ? "kabuto_" + lacquer : "sandogasa", (sergeant ? "ashigaru_armour_" : "light_ashigaru_armour_") + lacquer, "ashigaru_leggings_" + lacquer);
	}

	private static ItemStack one(int i, @Nullable String helm, String chest, @Nullable String legs) {
		String name = i == 0 ? helm : i == 1 ? chest : i == 2 ? legs : null;
		return name == null ? ItemStack.EMPTY : BlossomArmour.piece(name);
	}

	/** The lacquer nearest {@code rgb}. */
	static String lacquer(int rgb) {
		int best = 0, least = Integer.MAX_VALUE;
		for (int i = 0; i < LACQUER.length; i++) {
			int r = (rgb >> 16 & 255) - (LACQUER_RGB[i] >> 16 & 255), g = (rgb >> 8 & 255) - (LACQUER_RGB[i] >> 8 & 255), b = (rgb & 255) - (LACQUER_RGB[i] & 255);
			int far = r * r + g * g + b * b;
			if (far < least) {
				least = far;
				best = i;
			}
		}
		return LACQUER[best];
	}

	private static long mix(long hash) {
		long h = hash * 0x9E3779B97F4A7C15L;
		return h ^ h >>> 31;
	}
}
