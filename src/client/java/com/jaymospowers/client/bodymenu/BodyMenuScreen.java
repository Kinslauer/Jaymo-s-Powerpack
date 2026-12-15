package com.jaymospowers.client.bodymenu;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.BodyMenu;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

/**
 * The body menu ({@link BodyMenu}): a small list beside the crosshair of what can be done to the body you tapped, its name
 * on top. Click a row, or press its number; right-click, Escape or stepping off closes it. It doesn't pause, and the world
 * stays in view.
 */
final class BodyMenuScreen extends Screen {
	// ===== the knobs ================================================================================================
	/** Gap from the crosshair to the menu's left edge, a row's height, the padding, and the narrowest the menu gets (gui pixels). */
	static final int GAP = 14, ROW_H = 14, PAD = 5, MIN_W = 90;
	/**
	 * On the vanilla look (Andy, 2026-12-09, his pick "vanilla buttons, one per choice") each row is one of vanilla's own
	 * buttons in vanilla's window: a button's height, the gap between buttons, the title's band and the window's inner margin.
	 */
	static final int BUTTON_H = 20, BUTTON_GAP = 1, TITLE_H = 16, EDGE = 6;
	/** It closes once the body is this much past your reach (blocks). */
	static final double CLOSE_SLACK = 2.0;
	// ================================================================================================================

	private final int entity;
	private final List<BodyMenu.Row> rows;
	private int hovered = -1;
	private boolean chosen;

	BodyMenuScreen(BodyMenu.Menu menu) {
		super(menu.title());
		this.entity = menu.entity();
		this.rows = menu.rows();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// no blur: the world stays in view
	}

	@Override
	public void tick() {
		LocalPlayer player = minecraft.player;
		Entity body = player == null ? null : player.level().getEntity(entity);
		if (player == null || !player.isAlive() || body == null || !BodyMenu.body(body) && !BodyMenu.thing(body) && !BodyMenu.horse(body) || !player.isWithinEntityInteractionRange(body, CLOSE_SLACK)) {
			onClose();
		}
	}

	private int menuWidth() {
		int pad = UiStyle.GREY ? EDGE + 6 : PAD;
		int w = Math.max(MIN_W, font.width(title) + pad * 2);
		for (int i = 0; i < rows.size(); i++) {
			w = Math.max(w, font.width(label(i)) + pad * 2);
		}
		return w;
	}

	/** One row's height, with the gap under it. */
	private static int rowStep() {
		return UiStyle.GREY ? BUTTON_H + BUTTON_GAP : ROW_H;
	}

	/** The title's band above the rows. */
	private static int titleBand() {
		return UiStyle.GREY ? TITLE_H : ROW_H;
	}

	private int left() {
		return width / 2 + GAP;
	}

	/** The top of the menu: its rows centred on the crosshair, the name above them. */
	private int top() {
		return height / 2 - (rows.size() * rowStep()) / 2 - titleBand();
	}

	private Component label(int i) {
		return Component.literal((i + 1) + "  ").append(rows.get(i).label());
	}

	private int rowAt(double x, double y) {
		int left = left(), top = top() + titleBand();
		if (UiStyle.GREY) {
			// (only on a button itself, not the window's margin or the gap between buttons)
			if (x < left + EDGE || x >= left + menuWidth() - EDGE || y < top) {
				return -1;
			}
			int i = (int) ((y - top) / rowStep());
			return i < rows.size() && y - top - i * rowStep() < BUTTON_H ? i : -1;
		}
		if (x < left || x >= left + menuWidth() || y < top) {
			return -1;
		}
		int i = (int) ((y - top) / ROW_H);
		return i < rows.size() ? i : -1;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			onClose();
			if (BodyMenuClient.again(entity) && rows.stream().anyMatch(row -> row.id().equals(BodyMenu.SEARCH))) {
				// (the second of a double tap, the menu already up from the first)
				BodyMenuClient.loot(entity);
			}
			return true;
		}
		int i = rowAt(event.x(), event.y());
		if (i >= 0) {
			choose(i);
		}
		return true;
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		int key = event.key();
		if (key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9) {
			int i = key - InputConstants.KEY_1;
			if (i < rows.size()) {
				choose(i);
			}
			return true;
		}
		return super.keyPressed(event);
	}

	private void choose(int i) {
		if (chosen) {
			return;
		}
		chosen = true;
		ClientPlayNetworking.send(new BodyMenu.Choose(entity, rows.get(i).id()));
		if (minecraft.player != null) {
			minecraft.player.level().playLocalSound(minecraft.player.getX(), minecraft.player.getEyeY(), minecraft.player.getZ(),
				SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.2F, 1.4F, false);
		}
		onClose();
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		hovered = rowAt(mouseX, mouseY);
		if (UiStyle.GREY) {
			vanilla(graphics);
			return;
		}
		int left = left(), top = top(), w = menuWidth(), h = (rows.size() + 1) * ROW_H + PAD;
		UiStyle.panel(graphics, left, top, w, h, UiStyle.ACCENT);
		UiStyle.line(graphics, font, title, left + PAD, top + (ROW_H - 8) / 2 + 1, w - PAD * 2, UiStyle.DIM);
		for (int i = 0; i < rows.size(); i++) {
			int y = top + ROW_H * (i + 1);
			UiStyle.row(graphics, left + 1, y, left + w - 1, y + ROW_H, i, i == hovered);
			UiStyle.line(graphics, font, label(i), left + PAD, y + (ROW_H - 8) / 2, w - PAD * 2, i == hovered ? UiStyle.GOLD : UiStyle.TEXT);
		}
	}

	/**
	 * The vanilla look: vanilla's window with its hard shadow ({@link UiStyle#window}), the body's name in vanilla's label
	 * grey, and a vanilla button per choice, the one under the mouse with vanilla's white rim and yellow-white words.
	 */
	private void vanilla(GuiGraphicsExtractor graphics) {
		int left = left(), top = top(), w = menuWidth(), h = titleBand() + rows.size() * rowStep() - BUTTON_GAP + EDGE;
		UiStyle.window(graphics, left, top - EDGE + 4, w, h + EDGE - 4);
		UiStyle.line(graphics, font, title, left + EDGE + 1, top + 3, w - (EDGE + 1) * 2, UiStyle.LIGHT ? 0xFF404040 : UiStyle.TEXT);
		for (int i = 0; i < rows.size(); i++) {
			int y = top + titleBand() + i * rowStep();
			UiStyle.vanillaButton(graphics, font, left + EDGE, y, w - EDGE * 2, BUTTON_H, label(i), left + EDGE + 6, i == hovered, true);
		}
	}
}
