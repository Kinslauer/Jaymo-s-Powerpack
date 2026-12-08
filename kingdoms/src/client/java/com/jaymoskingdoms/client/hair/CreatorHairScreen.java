package com.jaymoskingdoms.client.hair;

import de.immersivehairgrowth.client.HairScreen;
import net.conczin.mca.client.gui.DestinyScreen;

/**
 * Andy: "use its editor when the hair page is clicked". The Hair page of MCA's creator is Immersive Hair Growth's editor
 * ({@code IhgCreatorHairMixin}): hair type, length, ties, style and colour (its natural shades only: no picker, no
 * fashion colours), everything open, as the hair you start with ({@code HairLooks}). A man picks his beard here too
 * ({@link CreatorBeard}). Done or Escape goes back to the creator, on the page you came from.
 */
final class CreatorHairScreen extends HairScreen {
	/** Where the Beard button sits: below the turn buttons, under the preview. */
	private static final int BEARD_X = 10, BEARD_Y = 160, BEARD_W = 120, BEARD_H = 20, PANEL_W = 400, PANEL_H = 250;
	private final DestinyScreen creator;
	private final boolean man;

	CreatorHairScreen(DestinyScreen creator, boolean man) {
		this.creator = creator;
		this.man = man;
	}

	@Override
	protected void init() {
		super.init();
		IhgHair.hideTabs(this.children());
		if (this.man) {
			int x0 = (this.width - PANEL_W) / 2, y0 = (this.height - PANEL_H) / 2;
			addRenderableWidget(CreatorBeard.button(x0 + BEARD_X, y0 + BEARD_Y, BEARD_W, BEARD_H));
		}
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.creator);
		} else {
			super.onClose();
		}
	}
}
