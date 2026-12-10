package com.jaymoskingdoms.client.mixin.mca;

import com.jaymoskingdoms.client.McaCreatorStyle;
import java.util.ArrayList;
import java.util.List;
import net.conczin.mca.client.gui.VillagerEditorScreen;
import net.conczin.mca.client.gui.widget.ColorPickerWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy (2026-12-10 clip): "buggy intro editor, and hanging color picker". MCA lays out its editor's right column for its
 * own buttons and the whole screen; ours takes some of them out and draws it inside a frame
 * ({@link McaCreatorStyle#drawBackground}).
 * <ul>
 * <li>The General page kept the room of the rows we hide (the gender buttons once the life story picked it,
 * {@code McaEditorHeritageMixin}; the body buttons, {@code McaVillagerBodyChoiceMixin}), so a wide empty gap stood
 * between the name and the voice sliders. The rows under an empty one move up into it.</li>
 * <li>MCA sizes its colour pickers (hair, skin, eyes) to the screen's bottom, not the frame's, so on the Hair page the
 * picker hung out under the frame. A picker that would run past the frame is made as tall as the room left inside it
 * and as wide as the column, so it is still a big target.</li>
 * </ul>
 */
@Mixin(VillagerEditorScreen.class)
abstract class McaEditorFitMixin extends Screen {
	/** MCA's right column width, a row's step, and the smallest picker MCA itself makes. */
	private static final int COLUMN_W = 175, ROW = 22, MIN_PICKER = 48;

	protected McaEditorFitMixin() {
		super(Component.empty());
	}

	@Inject(method = "setPage", at = @At("TAIL"))
	private void jaymoskingdoms$fit(String page, CallbackInfo ci) {
		int cx = this.width / 2, cy = this.height / 2;
		List<AbstractWidget> column = new ArrayList<>();
		for (GuiEventListener l : this.children()) {
			if (l instanceof AbstractWidget w && w.getX() >= cx) {
				column.add(w);
			}
		}
		if ("general".equals(page)) {
			// MCA's General page: the name at cy - 80, then the gender row (cy - 60) and, on your own look, the body row
			// (cy - 38). From the lowest up, any of those two rows left empty is closed.
			int[] rows = {cy - 38, cy - 60};
			for (int row : rows) {
				boolean empty = true;
				for (AbstractWidget w : column) {
					if (w.getY() >= row && w.getY() < row + ROW - 2) {
						empty = false;
						break;
					}
				}
				if (!empty) {
					continue;
				}
				for (AbstractWidget w : column) {
					if (w.getY() >= row) {
						w.setY(w.getY() - ROW);
					}
				}
			}
		}
		int bottom = McaCreatorStyle.frameInsideBottom(this.height);
		for (AbstractWidget w : column) {
			if (w instanceof ColorPickerWidget picker && picker.getY() + picker.getHeight() > bottom) {
				picker.setHeight(Math.max(MIN_PICKER, bottom - picker.getY()));
				picker.setWidth(COLUMN_W);
				picker.setX(cx);
			}
		}
	}
}
