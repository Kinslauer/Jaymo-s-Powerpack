package com.jaymospowers.client.combat;

import com.jaymospowers.client.wounds.WoundColours;

/**
 * The fight's colours as this player sees them (Andy's accessibility pick b4, 2026-12-19: one Colour-blind colours switch,
 * {@link WoundColours#on}, for the wounds panel and the fight). The blow warnings ({@link IncomingBlowsClient}), how a
 * blow met your guard, the weapon-side star ({@code FlickStanceClient}) and the attack stars and shapes
 * ({@link TellGlintParticle}, {@link TellShapeParticle}) pass their colour through {@link #shown}.
 * <p>
 * Why so few swaps: with the unblockable blow violet (row b2), the plain colours (white, red, gold, violet, steel blue)
 * already stay apart for red-green (protan, deutan) and blue-yellow (tritan) colour blindness, by a simulation of each
 * (Machado, Oliveira and Fernandes' 2009 matrices; the closest pair, in CIELAB, about 29 apart, where the old yellow and gold
 * were 3 to 5). The switch swaps the two that come closest for a deeper violet and Okabe and Ito's sky blue, which lifts
 * the closest pair to about 35. Red stays red and the parry window stays gold: both already read for all three.
 */
public final class CombatColours {
	/** The unblockable blow's violet, and the colour-blind one. */
	static final int VIOLET = com.jaymospowers.combat.AttackTells.YELLOW_TELL_COLOR, CB_VIOLET = 0x9B59FF;
	/** A blocked blow's steel blue, and the colour-blind sky blue. */
	static final int STEEL = IncomingBlowsClient.STEEL, CB_STEEL = 0x56B4E9;

	private CombatColours() {
	}

	/** {@code rgb} (an alpha above it is kept) as it shows: swapped for its colour-blind one when the switch is on. */
	public static int shown(int rgb) {
		if (!WoundColours.on()) {
			return rgb;
		}
		int alpha = rgb & 0xFF000000;
		return switch (rgb & 0xFFFFFF) {
			case VIOLET -> alpha | CB_VIOLET;
			case STEEL -> alpha | CB_STEEL;
			default -> rgb;
		};
	}
}
