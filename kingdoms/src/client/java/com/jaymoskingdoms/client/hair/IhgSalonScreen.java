package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairSalon;
import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.ui.FlatButton;
import de.immersivehairgrowth.client.HairScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The tailor's chair ({@link HairSalon}) with Immersive Hair Growth: its editor on your own hair (Andy: the full menu opens
 * only in the creator and a tailor's barber chair), where the tailor cuts it shorter, ties it and combs it, never longer,
 * with the chair's own work beside: a trim, a close crop, the four natural dyes and a dye washed out, a shave or a beard
 * trimmed, the cut hair burned, a wig. The tailor's fee shows under the panel. Applying picks the work; when the screen
 * closes the tailor does it ({@code BarberChair}). Closing without applying costs nothing.
 */
final class IhgSalonScreen extends HairScreen {
	private static final int PANEL_W = 400, PANEL_H = 250, COLUMN_X = 142, COLUMN_W = 250, TOP = 154, BUTTON_H = 14, GAP = 2, COLUMNS = 3;
	private static final String[] DYES = {"walnut", "soot", "henna", "fair"};
	private final int fee, dyeFee;
	private int x0, y0, at;

	IhgSalonScreen(int fee, int dyeFee) {
		this.fee = fee;
		this.dyeFee = dyeFee;
	}

	@Override
	protected void init() {
		super.init();
		IhgHair.hideTabs(this.children());
		this.x0 = (this.width - PANEL_W) / 2;
		this.y0 = (this.height - PANEL_H) / 2;
		this.at = 0;
		button("trim", HairSalon.TRIM);
		button("crop", HairSalon.CROP);
		button("wash", HairSalon.WASH);
		for (int i = 0; i < DYES.length; i++) {
			button("dye." + DYES[i], HairSalon.DYE_FIRST + i);
		}
		button("shave", HairSalon.SHAVE);
		button("beard_trim", HairSalon.BEARD_TRIM);
		button("burn", HairSalon.BURN);
		button("wig", HairSalon.WIG);
	}

	/** The chair's next button, in a grid of three under the editor's rows. */
	private void button(String key, int act) {
		int w = (COLUMN_W - (COLUMNS - 1) * GAP) / COLUMNS;
		int x = this.x0 + COLUMN_X + this.at % COLUMNS * (w + GAP), y = this.y0 + TOP + this.at / COLUMNS * (BUTTON_H + GAP);
		this.at++;
		addRenderableWidget(FlatButton.builder(Component.translatable("salon.jaymoskingdoms." + key), b -> {
			ClientPlayNetworking.send(new HairSalon.Act(act));
			if (act == HairSalon.TRIM || act == HairSalon.CROP) {
				this.onClose();
			}
		}).bounds(x, y, w, BUTTON_H).build());
	}

	@Override
	public void removed() {
		// what was applied goes first; then the tailor sets to work on it
		super.removed();
		ClientPlayNetworking.send(new HairSalon.Act(HairSalon.DONE));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		int y = Math.min(this.y0 + PANEL_H + 6, this.height - 20);
		graphics.centeredText(this.font, Component.translatable("salon.jaymoskingdoms.screen_fee", this.fee, this.dyeFee), this.width / 2, y, Ui.GOLD);
		graphics.centeredText(this.font, Component.translatable("salon.jaymoskingdoms.screen_note"), this.width / 2, y + 10, Ui.DIM);
	}
}
