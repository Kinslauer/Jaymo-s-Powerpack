package com.jaymoskingdoms.client.mixin.mca;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.jaymoskingdoms.client.DialogueCinematic;
import com.jaymoskingdoms.client.TalkChips;
import com.jaymoskingdoms.client.TalkLook;
import net.conczin.mca.client.gui.AbstractDynamicScreen;
import net.conczin.mca.client.gui.InteractScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Andy: "can these buttons or UI be made any more legible?" MCA's villager screen puts its buttons in one column on the
 * right, 80 wide, so longer labels (Ask about Money, Talk Them Round, Where Were You) scrolled and read cut off, with
 * gaps where hidden buttons sat, grey on a busy world. After every page is laid out (and after our own page mixins have
 * added, hidden and stacked theirs, hence the later priority) the column is tidied: every button is as wide as the
 * longest label needs (still growing leftwards from MCA's right edge, capped so it never covers the middle of the
 * screen; a label still too long keeps its scroll and gets its full text as a tooltip), the shown ones stack with no
 * gaps from the top, the back arrow moves out to the left, and a dark panel sits behind the column. Every button keeps
 * its own press handler, so all options and chat interactions work as before.
 * <p>Andy (2026-11-21): the list of responses "pops up after the villager finishes their sentence". On a villager's talk
 * screen the column (and its panel) is hidden while the villager's words are still coming out in the talk's box
 * ({@link DialogueCinematic#answersUp}), and comes back as they were once they're out.
 * <p>Andy's pick t7 (2026-12-25, after "the talk and hails screen are too large and distracting"): on a villager's talk
 * screen there's no column at all. Its buttons (Gift and Trade) are taken out of it ({@link TalkChips}) and the answers'
 * list draws them small at the end of its who-they-are line ({@link TalkList.Head}); a click there presses them as before.
 */
@Mixin(value = AbstractDynamicScreen.class, priority = 1100)
abstract class McaButtonColumnMixin extends Screen implements TalkChips {
	/** MCA's column: buttons at x -90 from the right edge, 80 wide, so their right edge is 10 in from the screen's. */
	@Unique
	private static final int RIGHT_GAP = 10, MCA_WIDTH = 80;
	/** Room either side of a label, the widest the column may grow, and how much of the screen it may take. */
	@Unique
	private static final int LABEL_PAD = 12, MAX_WIDTH = 150;
	/** The panel's margin round the buttons (clear of vanilla's bevel on the vanilla look), and the space between it and the back arrow. */
	@Unique
	private static final int PANEL_PAD = TalkLook.VANILLA ? 5 : 3, ARROW_GAP = 2;
	@Unique
	private static final String BACK = "gui.button.backarrow";

	/** The column's buttons on this page, shown or not, for the panel. */
	@Unique
	private final List<AbstractWidget> jaymoskingdoms$column = new ArrayList<>();
	/** The column's buttons hidden here while the villager is still speaking, to be shown again. */
	@Unique
	private final List<AbstractWidget> jaymoskingdoms$waiting = new ArrayList<>();
	/** On a villager's talk screen, the column's buttons as the list's small buttons (top first). */
	@Unique
	private final List<AbstractButton> jaymoskingdoms$chips = new ArrayList<>();

	@Override
	public List<AbstractButton> jaymoskingdoms$chips() {
		return this.jaymoskingdoms$chips;
	}

	protected McaButtonColumnMixin(Component title) {
		super(title);
	}

	@Inject(method = "setLayout", at = @At("TAIL"))
	private void jaymoskingdoms$tidyColumn(String layout, CallbackInfo ci) {
		this.jaymoskingdoms$column.clear();
		this.jaymoskingdoms$waiting.clear();
		this.jaymoskingdoms$chips.clear();
		int right = this.width - RIGHT_GAP;
		List<AbstractWidget> arrows = new ArrayList<>();
		for (GuiEventListener l : this.children()) {
			if (!(l instanceof AbstractButton w)) {
				continue;
			}
			if (l instanceof McaButtonExAccessor ex && BACK.equals(ex.jaymoskingdoms$apiButton().identifier())) {
				arrows.add(w);
			} else if (w.getRight() == right && w.getWidth() >= MCA_WIDTH) {
				this.jaymoskingdoms$column.add(w);
			}
		}
		if (this.jaymoskingdoms$column.isEmpty()) {
			return;
		}
		if ((Object) this instanceof InteractScreen) {
			// (Andy's pick t7) the shown ones go to the list's who-they-are line, top first; none stays a widget
			List<AbstractWidget> shown = new ArrayList<>(this.jaymoskingdoms$column.stream().filter(w -> w.visible).toList());
			shown.sort(Comparator.comparingInt(AbstractWidget::getY));
			for (AbstractWidget w : shown) {
				if (w instanceof AbstractButton b) {
					this.jaymoskingdoms$chips.add(b);
				}
			}
			for (AbstractWidget w : this.jaymoskingdoms$column) {
				w.visible = false;
			}
			return;
		}
		// as wide as the longest shown label needs, never narrower than MCA's, never past a third of the screen
		int cap = Math.max(MCA_WIDTH, Math.min(MAX_WIDTH, this.width / 3));
		int want = MCA_WIDTH;
		for (AbstractWidget w : this.jaymoskingdoms$column) {
			if (w.visible) {
				want = Math.max(want, this.font.width(w.getMessage()) + LABEL_PAD);
			}
		}
		int wide = Math.min(want, cap), left = right - wide;
		for (AbstractWidget w : this.jaymoskingdoms$column) {
			w.setWidth(wide);
			w.setX(left);
			if (this.font.width(w.getMessage()) > wide - 4) {
				w.setTooltip(Tooltip.create(w.getMessage()));
			}
		}
		// the shown ones one under another from the top, no gaps where hidden ones sat
		List<AbstractWidget> shown = new ArrayList<>(this.jaymoskingdoms$column.stream().filter(w -> w.visible).toList());
		shown.sort(Comparator.comparingInt(AbstractWidget::getY));
		if (!shown.isEmpty()) {
			int y = shown.get(0).getY();
			for (AbstractWidget w : shown) {
				w.setY(y);
				y += w.getHeight() + 1;
			}
		}
		for (AbstractWidget a : arrows) {
			a.setX(left - PANEL_PAD - ARROW_GAP - a.getWidth());
		}
	}

	/** The panel behind the column, drawn before the buttons. */
	@Inject(method = "extractRenderState", at = @At("HEAD"))
	private void jaymoskingdoms$panel(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		// (MCA's Talk button clears the screen's buttons without a new layout: the old column's are gone, and so is the
		// panel, which otherwise stood empty behind the talk wheel)
		this.jaymoskingdoms$column.removeIf(w -> !this.children().contains(w));
		this.jaymoskingdoms$waiting.removeIf(w -> !this.children().contains(w));
		this.jaymoskingdoms$chips.removeIf(w -> !this.children().contains(w));
		if ((Object) this instanceof InteractScreen) {
			// (Andy's pick t7) no column here: its buttons are the list's, drawn small on its who-they-are line
			for (AbstractWidget w : this.jaymoskingdoms$column) {
				w.visible = false;
			}
			return;
		}
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
		for (AbstractWidget w : this.jaymoskingdoms$column) {
			if (w.visible) {
				x0 = Math.min(x0, w.getX());
				y0 = Math.min(y0, w.getY());
				x1 = Math.max(x1, w.getRight());
				y1 = Math.max(y1, w.getBottom());
			}
		}
		if (x0 > x1) {
			return;
		}
		x0 -= PANEL_PAD;
		y0 -= PANEL_PAD;
		x1 += PANEL_PAD;
		y1 += PANEL_PAD;
		// (in the talk look: vanilla's window on the vanilla look, our dark panel on ours)
		TalkLook.box(g, x0, y0, x1, y1);
	}
}
