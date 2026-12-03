package com.jaymoskingdoms.client;

import com.jaymoskingdoms.CityCard;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

/**
 * The card of a trade city's market stall or order board ({@link CityCard}): its title and the thing it's about, what it
 * says, and a button per thing to do, greyed out when it can't be done. The server does the rest.
 */
final class CityCardScreen extends Screen {
	private static final int W = 260, PAD = 10, GAP = 2;

	private final CityCard.Show card;
	private boolean answered;

	private CityCardScreen(CityCard.Show card) {
		super(card.title());
		this.card = card;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(CityCard.Show.TYPE, (payload, context) -> context.client().gui.setScreen(new CityCardScreen(payload)));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int textLines() {
		int n = 0;
		for (Component line : this.card.lines()) {
			n += Math.max(1, this.font.split(line, W - 2 * PAD).size());
		}
		return n;
	}

	private int height() {
		return Ui.HEADER + textLines() * (Ui.LINE + 1) + 6 + this.card.options().size() * (Ui.BUTTON_H + GAP) + PAD;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - height()) / 2);
	}

	private int buttonsTop() {
		return top() + Ui.HEADER + textLines() * (Ui.LINE + 1) + 6;
	}

	private void send(int option) {
		if (this.answered) {
			return;
		}
		this.answered = true;
		ClientPlayNetworking.send(new CityCard.Pick(this.card.pos(), option));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mx = (int)event.x(), my = (int)event.y();
		int y = buttonsTop();
		for (int i = 0; i < this.card.options().size(); i++) {
			if (this.card.enabled().get(i) && Ui.over(mx, my, left() + PAD, y, W - 2 * PAD, Ui.BUTTON_H)) {
				this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				send(i);
				// (a press that changes the card sends a new one, which takes this one's place)
				this.onClose();
				return true;
			}
			y += Ui.BUTTON_H + GAP;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void removed() {
		send(-1);
		super.removed();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top(), h = height();
		Ui.panel(graphics, x, y, W, h, Ui.GOLD);
		Ui.header(graphics, this.font, x, y, W, this.card.icon(), this.card.title(), null, Ui.GOLD, 0);
		int ty = y + Ui.HEADER;
		for (Component line : this.card.lines()) {
			List<FormattedCharSequence> split = this.font.split(line, W - 2 * PAD);
			if (split.isEmpty()) {
				ty += Ui.LINE + 1;
				continue;
			}
			for (FormattedCharSequence s : split) {
				graphics.text(this.font, s, x + PAD, ty, Ui.TEXT);
				ty += Ui.LINE + 1;
			}
		}
		int by = buttonsTop();
		for (int i = 0; i < this.card.options().size(); i++) {
			boolean on = this.card.enabled().get(i);
			boolean over = on && Ui.over(mouseX, mouseY, x + PAD, by, W - 2 * PAD, Ui.BUTTON_H);
			Ui.button(graphics, this.font, x + PAD, by, W - 2 * PAD, Ui.BUTTON_H, this.card.options().get(i), Ui.GOLD, over, on);
			by += Ui.BUTTON_H + GAP;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// (how the block works: the title's hover box)
		if (!this.card.about().isEmpty() && Ui.over(mouseX, mouseY, x, y, W, Ui.HEADER)) {
			Ui.hover(graphics, this.font, this.card.title(), this.card.about(), mouseX, mouseY);
		}
	}
}
