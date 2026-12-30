package com.jaymospowers.client.power.zfighter.others;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldMenu;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** A list to choose from in the Farwatch's hold ({@link HoldMenu}): a lift's floors, top first, or where to at the front desk. The world stays in view, and it doesn't pause. */
final class HoldScreen extends Screen {
	private static final int WIDE = 220, ROW = 16, TOP = 22, ACCENT = 0xFFFFD890;

	private final HoldMenu.Open menu;

	private HoldScreen(HoldMenu.Open menu) {
		super(menu.title());
		this.menu = menu;
	}

	static void open(HoldMenu.Open menu) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null && minecraft.player.isAlive() && !menu.rows().isEmpty()) {
			minecraft.gui.setScreen(new HoldScreen(menu));
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// no blur: the hold stays in view
	}

	@Override
	public void tick() {
		if (this.minecraft.player == null || !this.minecraft.player.isAlive()) {
			onClose();
		}
	}

	private int left() {
		return (this.width - WIDE) / 2;
	}

	private int row() {
		return Math.max(11, Math.min(ROW, (this.height - TOP - 16) / this.menu.rows().size()));
	}

	private int top() {
		return Math.max(4, (this.height - TOP - 8 - row() * this.menu.rows().size()) / 2);
	}

	/** The row under (x, y), or -1. */
	private int at(double x, double y) {
		int i = (int) Math.floor((y - top() - TOP) / row());
		return x < left() + 6 || x >= left() + WIDE - 6 || i < 0 || i >= this.menu.rows().size() ? -1 : i;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		int row = at(event.x(), event.y());
		if (row >= 0 && row != this.menu.here() && ClientPlayNetworking.canSend(HoldMenu.Pick.TYPE)) {
			ClientPlayNetworking.send(new HoldMenu.Pick(this.menu.kind(), row));
			if (this.minecraft.player != null) {
				this.minecraft.player.level().playLocalSound(this.minecraft.player.getX(), this.minecraft.player.getEyeY(), this.minecraft.player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
					SoundSource.PLAYERS, 0.25F, 1.0F, false);
			}
		}
		if (row != this.menu.here() || row < 0) {
			onClose();
		}
		return true;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		int x = left(), y = top(), row = row(), over = at(mouseX, mouseY);
		UiStyle.panel(graphics, x, y, WIDE, TOP + 8 + row * this.menu.rows().size(), ACCENT);
		UiStyle.line(graphics, this.font, this.title, x + 10, y + 7, WIDE - 20, ACCENT);
		for (int i = 0; i < this.menu.rows().size(); i++) {
			Component words = this.menu.rows().get(i);
			boolean here = i == this.menu.here();
			int top = y + TOP + i * row;
			UiStyle.row(graphics, x + 6, top, x + WIDE - 6, top + row - 1, i, i == over && !here);
			UiStyle.line(graphics, this.font, words, x + 12, top + (row - 8) / 2, WIDE - 24, here ? ACCENT : i == over ? UiStyle.TEXT : UiStyle.HINT);
		}
	}
}
