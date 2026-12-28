package com.jaymospowers.wreaths;

/**
 * The nine sigil wreaths of the Farwatch, one for each element and one of each in the world (docs/Farwatch-Wreaths-Plan.md; Lore.md,
 * "The nine wreaths"), each a small sigil in its own colour that hangs over its wearer's chest and turns into a suit ({@link WreathSuit}). The world's count knows all nine ({@link SigilWreaths#OUT}); a wreath is an item once {@link SigilWreaths#init} makes it one.
 */
public enum SigilWreath {
	RESOLVE("verdant_resolve", 0x3FBF5A),
	HOPE("azure_hope", 0x3BA4FF),
	WRATH("crimson_wrath", 0xE0352B),
	DREAD("amber_dread", 0xFFD23A),
	AVARICE("ochre_avarice", 0xE07A1E),
	MERCY("indigo_mercy", 0x5A5AE0),
	DEVOTION("violet_devotion", 0xB06AF0),
	ECLIPSE("ashen_eclipse", 0x4A4652),
	/** The one wreath a Solmeri's blood doesn't turn away. */
	DAWN("starlight_dawn", 0xFFF6E0);

	/** The item's id, and the wreath's name in the world's count. */
	public final String id;
	/** The colour of everything it does (0xRRGGBB). */
	public final int color;

	SigilWreath(String id, int color) {
		this.id = id;
		this.color = color;
	}
}
