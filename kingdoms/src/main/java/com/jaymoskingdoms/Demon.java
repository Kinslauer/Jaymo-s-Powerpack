package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Who a Warlock's pact is with (Andy, Black Panther pick A8: "this should be how warlock works instead of pacts with patrons
 * its pacts with demons, and all the patrons despise that"): one of the three demon masters below (Jaymo's Powers' demon
 * villages and the Master of the Abyss on his throne), or the Reaper, which keeps no throne ({@link Reaper#pact}). Each gives
 * its Warlock a spell to begin with ({@link #spell}), takes its own offerings for a debt paid In Kind ({@link PactArts}),
 * forbids its own terms ({@link Vows#PACTS}) and lets its own rules be written in the book ({@link VowBook#PACT_RULES}).
 * <p>
 * Every patron god despises the pact ({@link Warlocks#despised}). The Master of the Abyss alone gives fire ({@link Warlocks#fire}).
 */
public enum Demon {
	GLOAM("gloam", 0x6A3FA0, "darkness", Items.BONE),
	ASH("ash", 0x8A5A4A, "fire", Items.BLAZE_POWDER),
	ABYSS("abyss", 0xFF4A1A, "draining", Items.NETHER_WART),
	/** The Reaper: no master, no offerings; paid in blood and deaths ({@link Warlocks#REAPER_KINDS}). */
	REAPER("reaper", 0x3A3A44, "blight", null);

	public final String key;
	public final int colour;
	/** The spell it gives a new Warlock besides the arcane one. */
	public final String spell;
	/** What pays a debt In Kind (null: nothing does). */
	public final @Nullable Item offering;

	Demon(String key, int colour, String spell, @Nullable Item offering) {
		this.key = key;
		this.colour = colour;
		this.spell = spell;
		this.offering = offering;
	}

	/** The Warlock's options on the class screen, in order. */
	public static final List<String> KEYS = List.of("gloam", "ash", "abyss", "reaper");

	public static @Nullable Demon byKey(String key) {
		for (Demon d : values()) {
			if (d.key.equals(key)) {
				return d;
			}
		}
		return null;
	}

	/**
	 * The demon a Warlock from before the demon pacts, sworn to a patron god, is held to now: the Ash Whisperer's to the Ash,
	 * the Sun's and the Anvil-Father's to the Abyss, any other god's to the Gloam.
	 */
	public static Demon fromPatron(String patron) {
		Demon d = byKey(patron);
		if (d != null) {
			return d;
		}
		return switch (patron) {
			case "ash_whisperer" -> ASH;
			case "crowned_sun", "anvil_father" -> ABYSS;
			default -> GLOAM;
		};
	}

	public Component named() {
		return Component.translatable("class.jaymoskingdoms.option." + key);
	}
}
