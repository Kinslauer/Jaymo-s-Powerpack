package com.jaymospowers.power.zfighter.outer;

import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The ten peoples of the uncharted worlds, and where each lives (Andy's picks, 2026-12-29): their towns are {@link OuterTowns}', their shapes and skins {@code tools/gen_outer_folk.py}'s. Never reorder. */
public enum OuterPeople {
	/** Glass-skinned, with a reef growing in them. */
	VELARI(OuterWorld.CORALLION, 0x5FC9C4, "Issa", "Oolun", "Mareh", "Tilith", "Sevanna", "Ulo", "Neriss", "Kaleth"),
	/** Slabs of living stone, slow to speak. */
	KORRUN(OuterWorld.REDSTAIR, 0xC08A5A, "Dorrum", "Hask", "Borra", "Gethun", "Marl", "Orrik", "Stennet", "Brugh"),
	/** Four arms, and a use for each. */
	IXI(OuterWorld.HIVEMERE, 0xE9A12B, "Tikka", "Zesh", "Ixtan", "Pirrit", "Chessek", "Riz", "Kittik", "Vex Sul"),
	/** Robes, and a light in them. */
	LUMENID(OuterWorld.SHARDHOLM, 0xB48CF0, "Aurel", "Sool", "Vesper", "Ilumen", "Caia", "Noct", "Halen", "Orison"),
	/** Long-necked, crowned with branches in flower. */
	SENNITH(OuterWorld.BLOSSOMDEEP, 0xF9B4D0, "Senna", "Lioren", "Miyel", "Tamsa", "Ferrow", "Ashiel", "Wenlis", "Orue"),
	/** Black hide, red stones, and a fire under both. */
	CORUNDI(OuterWorld.CINDERPERCH, 0xE0284A, "Garnek", "Ruvane", "Pyrra", "Scoria", "Tuffen", "Vashti", "Ember Cole", "Druse"),
	/** Grown, not born. */
	THALLOI(OuterWorld.TANGLEWOLD, 0x8FC04E, "Mossa", "Fennimor", "Burl", "Lichen", "Sorrel", "Tansel", "Old Bracken", "Pip"),
	/** Feathers, and a way of looking at you. */
	KAAVI(OuterWorld.OLD_THUNDER, 0x5A8FCC, "Skree", "Kestrin", "Aerie", "Tarn", "Whistle", "Corrah", "Jackda", "Merle"),
	/** Fur, whiskers and a very good coat. */
	MURREL(OuterWorld.HOARFELL, 0x6E9AC4, "Bosun", "Flosse", "Umik", "Tolly", "Shell", "Grandmother Ott", "Skerrin", "Nib"),
	/** Small, riveted, and in the middle of something. */
	FERRIK(OuterWorld.CROWNSCAR, 0xD8894A, "Sprocket", "Tam Bolt", "Gudge", "Ratchet", "Penny", "Shim", "Oilcan", "Widget");

	public final OuterWorld home;
	/** The colour of their words. */
	public final int rgb;
	private final String[] names;

	OuterPeople(OuterWorld home, int rgb, String... names) {
		this.home = home;
		this.rgb = rgb;
		this.names = names;
	}

	public String key() {
		return this.name().toLowerCase(java.util.Locale.ROOT);
	}

	public String name(int which) {
		return this.names[Math.floorMod(which, this.names.length)];
	}

	/** What they are called, many of them. */
	public Component title() {
		return Component.translatable("space.jaymospowers.people." + key());
	}

	/** Whose {@code world} is, or null for nobody's. */
	public static @Nullable OuterPeople of(OuterWorld world) {
		for (OuterPeople people : values()) {
			if (people.home == world) {
				return people;
			}
		}
		return null;
	}
}
