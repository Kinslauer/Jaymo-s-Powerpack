package com.jaymoskingdoms.client.hair;

import java.util.UUID;
import net.conczin.mca.client.gui.CombScreen;

/**
 * MCA's comb screen opened on your hair by someone else's comb, once you agreed ({@code HairStyling}): it's their comb, so
 * nothing of yours wears down. The server keeps what you pick within your hair's length, as with your own comb.
 */
final class CombedScreen extends CombScreen {
	CombedScreen(UUID self) {
		super(self);
	}

	@Override
	protected void eventCallback(String event) {
		// (not your comb)
	}
}
