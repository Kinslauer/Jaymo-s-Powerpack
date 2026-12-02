package com.jaymoskingdoms;

import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.conczin.mca.network.Network;
import net.conczin.mca.network.s2c.PlayerDataMessage;
import net.conczin.mca.resources.data.skin.LayeredHair;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.conczin.mca.util.NbtHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * MCA's side of {@link HairGrowth}: the five layers of someone's hair (base, bangs, back, front, extra) and its dye, read
 * and set on an MCA villager, or on the look MCA keeps for a player (shown to everyone when it changes). Only loaded
 * with MCA.
 */
final class McaHair {
	/** MCA's data keys for the five layers, in {@link HairGrowth}'s order. */
	static final String[] KEYS = {"HairBase", "HairBangs", "HairBack", "HairFront", "HairExtra"};
	static final String DYE = "HairColor";
	private static final LayeredHair.Category[] CATEGORIES = {LayeredHair.Category.BASE, LayeredHair.Category.BANGS, LayeredHair.Category.BACK,
		LayeredHair.Category.FRONT, LayeredHair.Category.EXTRA};

	private McaHair() {
	}

	/** Whether {@code who} has an MCA look of their own to grow hair on. */
	static boolean has(LivingEntity who) {
		return who instanceof VillagerEntityMCA || who instanceof ServerPlayer p && PlayerSaveData.get(p).isEntityDataSet();
	}

	/** {@code who}'s five hair layers as MCA has them now (null: no MCA look). */
	static String @Nullable [] layers(LivingEntity who) {
		if (who instanceof VillagerEntityMCA v) {
			String[] out = new String[CATEGORIES.length];
			for (int i = 0; i < out.length; i++) {
				String s = v.getLayeredHair(CATEGORIES[i]);
				out[i] = s == null ? "" : s;
			}
			return out;
		}
		if (who instanceof ServerPlayer p && PlayerSaveData.get(p).isEntityDataSet()) {
			CompoundTag mca = NbtHelper.getCompoundOrSelf(PlayerSaveData.get(p).getEntityData(), "MCAData");
			String[] out = new String[KEYS.length];
			for (int i = 0; i < out.length; i++) {
				out[i] = mca.getStringOr(KEYS[i], "");
			}
			return out;
		}
		return null;
	}

	/** {@code who}'s hair dye (MCA's ARGB; {@link HairGrowth#UNDYED} for none). */
	static int dye(LivingEntity who) {
		if (who instanceof VillagerEntityMCA v) {
			return v.getHairDye();
		}
		if (who instanceof ServerPlayer p && PlayerSaveData.get(p).isEntityDataSet()) {
			return NbtHelper.getCompoundOrSelf(PlayerSaveData.get(p).getEntityData(), "MCAData").getIntOr(DYE, HairGrowth.UNDYED);
		}
		return HairGrowth.UNDYED;
	}

	/** Sets {@code who}'s five layers to {@code layers} and (if not null) their dye; for a player, shown to everyone. */
	static void set(LivingEntity who, String[] layers, @Nullable Integer dye) {
		if (who instanceof VillagerEntityMCA v) {
			for (int i = 0; i < CATEGORIES.length; i++) {
				String now = v.getLayeredHair(CATEGORIES[i]);
				if (!layers[i].equals(now == null ? "" : now)) {
					v.setLayeredHair(CATEGORIES[i], layers[i]);
				}
			}
			if (dye != null && dye != v.getHairDye()) {
				v.setHairDye(dye);
			}
			return;
		}
		if (!(who instanceof ServerPlayer p) || !PlayerSaveData.get(p).isEntityDataSet()) {
			return;
		}
		CompoundTag data = PlayerSaveData.get(p).getEntityData().copy();
		CompoundTag mca = NbtHelper.getCompoundOrSelf(data, "MCAData");
		for (int i = 0; i < KEYS.length; i++) {
			mca.putString(KEYS[i], layers[i]);
		}
		if (dye != null) {
			mca.putInt(DYE, dye);
		}
		PlayerSaveData.get(p).setEntityData(data);
		for (ServerPlayer other : p.level().getServer().getPlayerList().getPlayers()) {
			Network.sendToPlayer(new PlayerDataMessage(p.getUUID(), data), other);
		}
	}

	/** Whether {@code who} is male by MCA's reckoning: a villager's genes, or the look a player chose (for beards). */
	static boolean male(LivingEntity who) {
		if (who instanceof VillagerEntityMCA v) {
			return v.getGenetics().getGender() == Gender.MALE;
		}
		return who instanceof ServerPlayer p && PlayerSaveData.get(p).isEntityDataSet() && PlayerSaveData.get(p).getGender() == Gender.MALE;
	}

	/** Whether {@code who} is a man by MCA's reckoning (players never count: nobody is born bald who picks their own look). */
	static boolean man(LivingEntity who) {
		return who instanceof VillagerEntityMCA v && v.getGenetics().getGender() == Gender.MALE;
	}

	/**
	 * The hair keys of an editor's data ({@code data} itself and its {@code MCAData}, whichever hold them): each value that
	 * is {@code shown[i]} becomes {@code styled[i]}, so MCA's editor sees the style and not our cut of it.
	 */
	static void uncut(CompoundTag data, String[] shown, String[] styled) {
		for (CompoundTag tag : new CompoundTag[] {data, data.getCompoundOrEmpty("MCAData")}) {
			for (int i = 0; i < KEYS.length; i++) {
				if (tag.contains(KEYS[i])) {
					String v = tag.getStringOr(KEYS[i], "");
					if (v.equals(shown[i]) || HairCuts.isCut(v)) {
						tag.putString(KEYS[i], v.equals(shown[i]) ? styled[i] : HairCuts.original(v));
					}
				}
			}
		}
	}
}
