package com.jaymospowers.client.costume;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeDesign;
import com.jaymospowers.costume.CostumeSuits;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

/**
 * The ready-made suits ({@link CostumeSuits}), opened from the Costume Table's or a tailor's designer: a list of them, and
 * you wearing the one under the mouse (or the design as it stands). Clicking one puts the whole suit into the designer,
 * where every part of it can still be changed before it is sewn.
 */
public class ReadySuitsScreen extends Screen {
	private static final int W = 372, H = 236;
	private static final int ACCENT = 0xFFD0609A;
	private static final int PREVIEW_W = 110, PREVIEW_H = 168, PREVIEW_SCALE = 62;
	private static final float TURN_PER_PIXEL = 1.6F;
	private static final int COLUMNS = 2, BUTTON_W = 118, BUTTON_H = 16, PITCH = 20;
	/** A suit's three dyes, drawn along the foot of its button. */
	private static final int CHIP_W = 12, CHIP_H = 2;

	private final CostumeScreen back;
	private final List<CostumeSuits.Suit> suits = new ArrayList<>();
	private final List<Button> buttons = new ArrayList<>();
	private static float yaw = 20.0F;
	private boolean dragging;

	ReadySuitsScreen(CostumeScreen back) {
		super(Component.translatable("screen.jaymospowers.costume.ready"));
		this.back = back;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - H) / 2);
	}

	private int contentY() {
		return top() + UiStyle.HEADER;
	}

	private int listX() {
		return left() + 8 + PREVIEW_W + 8;
	}

	@Override
	protected void init() {
		this.suits.clear();
		this.buttons.clear();
		if (this.minecraft.player == null) {
			return;
		}
		this.suits.addAll(CostumeSuits.open(this.minecraft.player));
		for (int i = 0; i < this.suits.size(); i++) {
			CostumeSuits.Suit suit = this.suits.get(i);
			this.buttons.add(addRenderableWidget(FlatButton.builder(suit.title(), b -> CostumeScreen.design(suit.onto(CostumeScreen.design(), suit.title().getString())))
				.bounds(listX() + i % COLUMNS * (BUTTON_W + 4), contentY() + i / COLUMNS * PITCH, BUTTON_W, BUTTON_H).build()));
		}
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.suit.done"), b -> onClose())
			.bounds(left() + W - 8 - 64, top() + H - 20, 64, 14).build());
	}

	/** The suit under the mouse (or keyboard focus), or null. */
	private CostumeSuits.@org.jspecify.annotations.Nullable Suit pointed() {
		for (int i = 0; i < this.buttons.size(); i++) {
			if (this.buttons.get(i).isHoveredOrFocused()) {
				return this.suits.get(i);
			}
		}
		return null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		// back to the designer, which starts again from the design as it is now
		this.minecraft.gui.setScreen(this.back);
	}

	@Override
	public void tick() {
		if (this.minecraft.player == null) {
			this.minecraft.gui.setScreen(null);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		this.dragging = UiStyle.over((int)event.x(), (int)event.y(), left() + 8, contentY(), PREVIEW_W, PREVIEW_H);
		return this.dragging;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (this.dragging) {
			yaw = (yaw + (float)dx * TURN_PER_PIXEL) % 360.0F;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		this.dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		int x = left(), y = top();
		UiStyle.panel(graphics, x, y, W, H, ACCENT);
		UiStyle.header(graphics, this.font, x, y, W, new ItemStack(Costume.TABLE), this.title,
			Component.translatable("screen.jaymospowers.costume.ready_sub"), ACCENT, 0);
		CostumeSuits.Suit pointed = pointed();
		CostumeDesign shown = pointed != null ? pointed.design() : CostumeScreen.design();
		int px = x + 8, py = contentY();
		graphics.fill(px, py, px + PREVIEW_W, py + PREVIEW_H, UiStyle.ROW_ALT);
		UiStyle.lineCentred(graphics, this.font, Component.translatable("screen.jaymospowers.costume.turn"), px + PREVIEW_W / 2, py + PREVIEW_H - 10,
			PREVIEW_W - 4, UiStyle.HINT);
		CostumeScreen.drawWorn(graphics, player, shown, px, py, PREVIEW_W, PREVIEW_H - 12, PREVIEW_SCALE, yaw);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		CostumeDesign now = CostumeScreen.design();
		for (int i = 0; i < this.buttons.size(); i++) {
			Button button = this.buttons.get(i);
			CostumeDesign d = this.suits.get(i).design();
			if (now.cut() == d.cut()) {
				graphics.outline(button.getX() - 1, button.getY() - 1, button.getWidth() + 2, button.getHeight() + 2, UiStyle.TEXT);
			}
			DyeColor[] dyes = {d.primary(), d.secondary(), d.trim()};
			for (int c = 0; c < dyes.length; c++) {
				int cx = button.getX() + button.getWidth() / 2 - (dyes.length * CHIP_W) / 2 + c * CHIP_W;
				int cy = button.getY() + button.getHeight() - CHIP_H - 1;
				graphics.fill(cx, cy, cx + CHIP_W - 1, cy + CHIP_H, 0xFF000000 | dyes[c].getTextureDiffuseColor());
			}
		}
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.costume.ready_hint"), x + 10, y + H - 17, W - 8 - 64 - 20, UiStyle.HINT);
	}
}
