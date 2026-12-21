package com.jaymoskitchen.client.gore.torn;

/**
 * What a body's torn ends are this frame, on its render state ({@link TornDraw#STATE}): the lost limbs drawn as torn stumps
 * ({@code stumps}, part bits: right arm 2, left arm 4, right leg 8, left leg 16), whether its head is gone (a torn collar on
 * its neck), or the one part a severed piece is ({@code severed}, 0 for a whole body); which of them a blade took
 * ({@code clean}: a clean cut, the rest torn); the variant ({@code seed}, the same on every client); what the body is made
 * of; and whether gore is shown (else the ragged shape in the skin's own colours).
 */
public record TornState(int stumps, boolean neck, int severed, int clean, int seed, TornKind kind, boolean gore) {
	/** Whether part bit {@code part} was taken by a blade. */
	boolean clean(int part) {
		return (this.clean & part) != 0;
	}
}
