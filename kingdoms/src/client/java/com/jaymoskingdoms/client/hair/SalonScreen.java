package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairSalon;
import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.ui.FlatButton;
import java.util.UUID;
import net.conczin.mca.client.gui.CombScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The tailor's chair ({@link HairSalon}): MCA's comb editor on your own hair, with the tailor's fee over it and the chair's
 * own work down the left: a trim, a close crop, the four natural dyes and a dye washed out, a shave, the cut hair burned,
 * a wig. A style picked on MCA's page is cut as far as your hair reaches (the server keeps the length; nothing here adds
 * any), and is your hair from then on: MCA's own flat hair, not the 3D hair ({@code IhgMcaHairPageMixin}). A button goes over
 * to the 3D hair editor in the same chair. When the screen closes the tailor does the work ({@code BarberChair}). Escape
 * costs nothing.
 */
final class SalonScreen extends CombScreen {
	private static final int BUTTON_W = 96, BUTTON_H = 14, GAP = 2;
	private static final String[] DYES = {"walnut", "soot", "henna", "fair"};
	private final int fee, dyeFee;
	/** Going over to the 3D hair editor: the sitting goes on there, so the tailor doesn't set to work yet. */
	private boolean switching;

	SalonScreen(UUID self, int fee, int dyeFee) {
		super(self);
		this.fee = fee;
		this.dyeFee = dyeFee;
	}

	@Override
	protected void eventCallback(String event) {
		// no comb to wear down in the tailor's chair
	}

	@Override
	protected void setPage(String page) {
		super.setPage(page);
		if (!"loading".equals(page)) {
			chairButtons();
		}
	}

	private void chairButtons() {
		int x = 8, y = this.height / 2 - 80;
		y = button(x, y, "trim", HairSalon.TRIM);
		y = button(x, y, "crop", HairSalon.CROP);
		y += 5;
		for (int i = 0; i < DYES.length; i++) {
			y = button(x, y, "dye." + DYES[i], HairSalon.DYE_FIRST + i);
		}
		y = button(x, y, "wash", HairSalon.WASH);
		y += 5;
		y = button(x, y, "shave", HairSalon.SHAVE);
		y = button(x, y, "beard_trim", HairSalon.BEARD_TRIM);
		y += 5;
		y = button(x, y, "burn", HairSalon.BURN);
		y = button(x, y, "wig", HairSalon.WIG);
		if (com.jaymoskingdoms.HairGrowth.IHG) {
			// the other kind of hair: the 3D hair editor, in the same chair (Andy's pick)
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.hair3d.open"), b -> {
				this.switching = true;
				IhgHair.openSalon(this.fee, this.dyeFee);
			}).bounds(x, y + 5, BUTTON_W, BUTTON_H).build());
		}
	}

	@Override
	public void removed() {
		// MCA's editor sends what was picked first; then the tailor sets to work on it
		super.removed();
		if (!this.switching) {
			ClientPlayNetworking.send(new HairSalon.Act(HairSalon.DONE));
		}
	}

	private int button(int x, int y, String key, int act) {
		addRenderableWidget(FlatButton.builder(Component.translatable("salon.jaymoskingdoms." + key), b -> {
			ClientPlayNetworking.send(new HairSalon.Act(act));
			if (act == HairSalon.TRIM || act == HairSalon.CROP) {
				this.onClose();
			}
		}).bounds(x, y, BUTTON_W, BUTTON_H).build());
		return y + BUTTON_H + GAP;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(this.font, Component.translatable("salon.jaymoskingdoms.screen_fee", this.fee, this.dyeFee), this.width / 2,
			this.height / 2 - 114, Ui.GOLD);
		graphics.text(this.font, Component.translatable("salon.jaymoskingdoms.screen_note"), 8, this.height / 2 - 94, Ui.DIM);
	}
}
