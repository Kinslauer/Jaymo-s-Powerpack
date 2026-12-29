package com.jaymospowers.baubles.rings;

import com.jaymospowers.baubles.BaubleItem.Bonus;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The twenty rings of power, one of each in the world ({@link PowerRings}), after Hummel009's mod The Rings of Power (Andy's picks, 2026-12-29;
 * docs/Power-Rings.md). The pictures are that mod's; the names, the places and most of what they do are ours. {@link RingEffects} has what
 * each does besides its {@link #bonuses}.
 */
public enum PowerRing {
	UNSEEN("unseen_band", Kin.LONE, "necromancer", 0xE8B830),
	EMBERHEART("emberheart_ring", Kin.LONE, null, 0xCE4242),
	CALM_SEA("calm_sea_ring", Kin.LONE, null, 0x9FC4D8),
	HIGH_WIND("high_wind_ring", Kin.LONE, null, 0x426ECF),

	HEARTHKEEPER("hearthkeepers_ring", Kin.PATRON, "hearthkeeper", 0xFF7575),
	ANVIL_FATHER("anvil_fathers_ring", Kin.PATRON, "anvil_father", 0x75FFBA),
	DEEP_MOTHER("deep_mothers_ring", Kin.PATRON, "deep_mother", 0x75D1FF),
	GREEN_HUNTSMAN("green_huntsmans_ring", Kin.PATRON, "green_huntsman", 0xA3FF75),
	LANTERN_WARDEN("lantern_wardens_ring", Kin.PATRON, "lantern_warden", 0x8C75FF),
	CROWNED_SUN("crowned_suns_ring", Kin.PATRON, "crowned_sun", 0xFFE875),
	ASH_WHISPERER("ash_whisperers_ring", Kin.PATRON, "ash_whisperer", 0xFF75FF),

	FIRST_KING("ring_of_the_first_king", Kin.KING, "barrow", 0x7575FF),
	FROST_KING("ring_of_the_frost_king", Kin.KING, "barrow", 0x75FFD1),
	BLIND_KING("ring_of_the_blind_king", Kin.KING, "barrow", 0xFFD175),
	RED_QUEEN("ring_of_the_red_queen", Kin.KING, "barrow", 0xFF7575),
	PLAGUE_KING("ring_of_the_plague_king", Kin.KING, "barrow", 0x75FF75),
	SHADOW_KING("ring_of_the_shadow_king", Kin.KING, "barrow", 0x75D1FF),
	HORSE_KING("ring_of_the_horse_king", Kin.KING, "barrow", 0xFF75D1),
	MAD_KING("ring_of_the_mad_king", Kin.KING, "barrow", 0xD175FF),
	HOUND_KING("ring_of_the_hound_king", Kin.KING, "barrow", 0xD1FF75);

	/** What the rings of one kind have in common. */
	public enum Kin {
		/** Each its own. */
		LONE(null, 0.0, null),
		/** The old patrons' seven: a tenth quicker at digging (and {@link RingEffects#PATRON_HURT}). */
		PATRON(Attributes.BLOCK_BREAK_SPEED, 0.1, Operation.ADD_MULTIPLIED_BASE),
		/** The dead kings' nine: half a heart more in every blow, and always a curse. */
		KING(Attributes.ATTACK_DAMAGE, 1.0, Operation.ADD_VALUE);

		final List<Bonus> bonuses;

		Kin(Holder<Attribute> attribute, double amount, Operation operation) {
			this.bonuses = attribute == null ? List.of() : List.of(new Bonus(attribute, amount, operation));
		}
	}

	/** The item's id, and the ring's name in the world's count. */
	public final String id;
	public final Kin kin;
	/** Whose death leaves it, as Jaymo's Kingdoms calls them ({@link PowerRings#fallen}); null for the ones found in chests. */
	final String keeper;
	/** Its stone's colour (or the band's). */
	public final int color;

	PowerRing(String id, Kin kin, String keeper, int color) {
		this.id = id;
		this.kin = kin;
		this.keeper = keeper;
		this.color = color;
	}

	/** The attributes it gives while worn. */
	public List<Bonus> bonuses() {
		return this.kin.bonuses;
	}
}
