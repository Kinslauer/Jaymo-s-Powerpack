package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.SuitColors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

/**
 * Any color for the suit: 216 colors beyond the dyes for its plates or its lights (see SuitColors.PALETTE), in a
 * grid: a hue in each column (red to violet and round), and in the rows soft, rich and full colors, each dark to bright.
 * Click one and the suit takes it (everyone sees it). Opened from the powers screen's suit colors.
 */
public final class ColorPickerScreen extends Screen {
	private static final int CELL = 13;
	private final @Nullable Screen lastScreen;
	private final boolean plates;
	private int left;
	private int top;
	private double mouseX = -1.0;
	private double mouseY = -1.0;

	public ColorPickerScreen(final @Nullable Screen lastScreen, final boolean plates) {
		super(plates ? Txt.t("screen.any_color.title.plates", "Any color for your suit's plates")
			: Txt.t("screen.any_color.title.lights", "Any color for your suit's lights"));
		this.lastScreen = lastScreen;
		this.plates = plates;
	}

	@Override
	protected void init() {
		this.left = (this.width - SuitColors.HUES * CELL) / 2;
		this.top = Math.max(26, (this.height - SuitColors.SHADES * CELL - 60) / 2 + 8);
		this.addRenderableWidget(Button.builder(net.minecraft.network.chat.CommonComponents.GUI_DONE, button -> this.onClose())
			.bounds(this.width / 2 - 75, this.height - 26, 150, 20).build());
	}

	/** The color under this point (a palette number), or -1. */
	private int at(final double x, final double y) {
		final int column = (int) Math.floor((x - this.left) / CELL);
		final int row = (int) Math.floor((y - this.top) / CELL);
		if (x < this.left || y < this.top || column >= SuitColors.HUES || row >= SuitColors.SHADES) {
			return -1;
		}
		return SuitColors.paletteIndex(column, row);
	}

	/** The color picked now for what this screen paints. */
	private int picked() {
		return this.plates ? NanoSettings.suitPlates : NanoSettings.suitLights;
	}

	/** Picks a palette color: the suit takes it, and the world hears it. */
	public void pick(final int index) {
		if (!SuitColors.palette(index)) {
			return;
		}
		if (this.plates) {
			NanoSettings.setSuitColors(index, NanoSettings.suitLights);
		} else {
			NanoSettings.setSuitColors(NanoSettings.suitPlates, index);
		}
		NanoSettings.save();
	}

	@Override
	public void mouseMoved(final double x, final double y) {
		this.mouseX = x;
		this.mouseY = y;
		super.mouseMoved(x, y);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		final int index = this.at(event.x(), event.y());
		if (index >= 0) {
			this.pick(index);
			return true;
		}
		return false;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partial) {
		super.extractRenderState(graphics, mouseX, mouseY, partial);
		com.jaymospowers.client.UiStyle.titleCentred(graphics, this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
		final int hovered = this.at(this.mouseX, this.mouseY);
		final int picked = this.picked();
		for (int hue = 0; hue < SuitColors.HUES; hue++) {
			for (int shade = 0; shade < SuitColors.SHADES; shade++) {
				final int index = SuitColors.paletteIndex(hue, shade);
				final int x = this.left + hue * CELL;
				final int y = this.top + shade * CELL;
				if (index == picked || index == hovered) {
					// a frame round the one picked (the nanites' amethyst) or under the pointer (white)
					final int frame = index == picked ? 0xFFB23FFF : 0xFFFFFFFF;
					graphics.fill(x - 2, y - 2, x + CELL + 1, y + CELL + 1, frame);
				}
				graphics.fill(x, y, x + CELL - 1, y + CELL - 1, 0xFF000000 | SuitColors.paletteRgb(index));
			}
		}
		// the hovered (or picked) color, big, under the grid
		final int shown = hovered >= 0 ? hovered : SuitColors.palette(picked) ? picked : -1;
		final int below = this.top + SuitColors.SHADES * CELL + 6;
		if (shown >= 0) {
			final int rgb = this.plates ? SuitColors.plateTint(shown) : SuitColors.lightColor(shown);
			graphics.fill(this.width / 2 - 40, below, this.width / 2 + 40, below + 10, 0xFF000000 | rgb);
		}
		graphics.centeredText(this.font, Txt.t("screen.any_color.hint", "Click a color: your suit takes it, and everyone sees it."), this.width / 2,
			below + 14, 0xFFA0A8B0);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.lastScreen);
	}
}
