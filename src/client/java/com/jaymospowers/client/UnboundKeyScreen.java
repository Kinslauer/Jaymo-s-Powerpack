package com.jaymospowers.client;

import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.client.ui.ScreenMotion;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Asks for a key for something that has none ({@link UnboundKeyAsk}): the next key pressed (or middle or side mouse
 * button) becomes its key, as in Controls. Escape or "Not now" leaves it unbound; "Never ask" stops the question for it.
 * One opening just after the last one closed takes over from it: it slides in and its edge flashes ({@link ScreenMotion}).
 */
final class UnboundKeyScreen extends Screen {
	private static final int W = 240, PAD = 8;
	private static final int ACCENT = UiStyle.GOLD;

	private final KeyMapping mapping;
	private List<FormattedCharSequence> lines = List.of();
	/** When the last of these windows closed: one opening soon after takes over from it. */
	private static long closedAt = Long.MIN_VALUE;
	private static final long HANDOVER_MS = 4000L;
	private final ScreenMotion.Slide slide = new ScreenMotion.Slide();
	private final ScreenMotion.Flash flash = new ScreenMotion.Flash();

	UnboundKeyScreen(KeyMapping mapping) {
		super(Component.translatable("screen.jaymospowers.unbound_key"));
		this.mapping = mapping;
		if (net.minecraft.util.Util.getMillis() - closedAt < HANDOVER_MS) {
			this.slide.go(1);
			this.flash.go();
		}
	}

	@Override
	public void removed() {
		super.removed();
		closedAt = net.minecraft.util.Util.getMillis();
	}

	private int panelH() {
		return UiStyle.HEADER + this.lines.size() * (UiStyle.LINE + 2) + PAD + UiStyle.BUTTON_H + PAD;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	@Override
	protected void init() {
		this.lines = this.font.split(Component.translatable("screen.jaymospowers.unbound_key.body.short"), W - PAD * 2);
		int y = top() + panelH() - PAD - UiStyle.BUTTON_H;
		int half = (W - PAD * 3) / 2;
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.unbound_key.later"), b -> onClose())
			.bounds(left() + PAD, y, half, UiStyle.BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.unbound_key.never"), b -> {
			UnboundKeyAsk.neverAsk(this.mapping);
			onClose();
		}).bounds(left() + PAD * 2 + half, y, half, UiStyle.BUTTON_H).build());
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			return super.keyPressed(event);
		}
		bind(InputConstants.getKey(event));
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// left and right click work the buttons; the middle and side buttons can be the key
		if (event.button() > 1) {
			bind(InputConstants.Type.MOUSE.getOrCreate(event.button()));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void bind(InputConstants.Key key) {
		this.mapping.setKey(key);
		KeyMapping.resetMapping();
		this.minecraft.options.save();
		onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left();
		int y = top();
		UiStyle.panel(graphics, x, y, W, panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, W, null, this.title, Component.translatable(this.mapping.getName()), ACCENT, 0);
		this.slide.begin(graphics, x + 1, y + UiStyle.HEADER - 2, x + W - 1, y + panelH() - 1);
		int ty = y + UiStyle.HEADER;
		for (FormattedCharSequence line : this.lines) {
			graphics.text(this.font, line, x + PAD, ty, UiStyle.TEXT);
			ty += UiStyle.LINE + 2;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		this.slide.end(graphics);
		this.flash.draw(graphics, x, y, W, panelH(), ACCENT);
		// (whose key it is, Esc, and where to change it later: the hover box over the panel's text)
		if (UiStyle.over(mouseX, mouseY, x, y, W, ty - y)) {
			UiStyle.hover(graphics, this.font, Component.translatable(this.mapping.getName()), Component.translatable("screen.jaymospowers.unbound_key.body",
				Component.translatable(this.mapping.getName()), KeyClashScreen.category(this.mapping)), mouseX, mouseY);
		}
	}
}
