package com.jaymospowers.client.implant;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.core.Prosthetics;
import com.jaymospowers.implant.Finish;
import com.jaymospowers.implant.Fitting;
import com.jaymospowers.implant.ImplantKind;
import com.jaymospowers.implant.ImplantSlot;
import com.jaymospowers.implant.Implants;
import com.jaymospowers.rig.RigImplant;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * The fitting menu ({@link Fitting}): the patient's six slots down the left, each with what's in it; pick one, and the
 * right shows what can go in it from what you carry, a button to take its part out, and the finishes to refinish it in.
 * The strain bar runs along the bottom, red past the limit. Every press goes to the server ({@link Fitting.Act}), which
 * checks it and sends the menu again.
 */
public class FittingScreen extends Screen {
	private static final int W = 320, ROW = 22, SLOT_W = 132, ACCENT = 0xFFD9A93A, OVER = 0xFFE05050;

	private final Fitting.Open menu;
	private int picked;

	public FittingScreen(Fitting.Open menu, int picked) {
		super(Component.translatable("screen.jaymospowers.fitting.title", name(menu.patient())));
		this.menu = menu;
		this.picked = Math.max(0, Math.min(ImplantSlot.values().length - 1, picked));
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Fitting.Open.TYPE, (payload, context) -> {
			int picked = context.client().gui.screen() instanceof FittingScreen open ? open.picked : 0;
			context.client().gui.setScreen(new FittingScreen(payload, picked));
		});
	}

	private static Component name(int id) {
		Minecraft minecraft = Minecraft.getInstance();
		Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(id);
		return entity == null ? Component.translatable("screen.jaymospowers.fitting.someone") : entity.getDisplayName();
	}

	private Fitting.Mode mode() {
		int m = this.menu.mode();
		return m >= 0 && m < Fitting.Mode.values().length ? Fitting.Mode.values()[m] : Fitting.Mode.LOOK;
	}

	private int slots() {
		return Math.min(ImplantSlot.values().length, Math.min(this.menu.slots().size(), this.menu.states().size()));
	}

	private int state(int i) {
		return i < this.menu.states().size() ? this.menu.states().get(i) : Fitting.CLOSED;
	}

	private ItemStack stack(int i) {
		return i < this.menu.slots().size() ? this.menu.slots().get(i) : ItemStack.EMPTY;
	}

	private int panelW() {
		return Math.min(W, this.width - 12);
	}

	private int panelH() {
		return UiStyle.HEADER + ImplantSlot.values().length * ROW + 34;
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	private int rowY(int i) {
		return top() + UiStyle.HEADER + 2 + i * ROW;
	}

	private int rightX() {
		return left() + SLOT_W + 14;
	}

	private int rightW() {
		return panelW() - SLOT_W - 22;
	}

	/** What from the viewer's pack could go in slot {@code i} (indices into the offers). */
	private List<Integer> fitting(int i) {
		ImplantSlot slot = ImplantSlot.values()[i];
		int state = state(i);
		List<Integer> out = new ArrayList<>();
		for (int o = 0; o < this.menu.offers().size(); o++) {
			ItemStack offer = this.menu.offers().get(o);
			ImplantKind kind = Implants.kindOf(offer);
			boolean fits;
			if (kind != null) {
				fits = kind.fits(slot) && state == Fitting.EMPTY;
			} else if (RigImplant.is(offer)) {
				fits = slot == ImplantSlot.CHEST && state == Fitting.EMPTY;
			} else if (Prosthetics.kindOf(offer) != null) {
				fits = state == Fitting.STUMP && slot.limb != 0 && slot.arm() == Prosthetics.isArm(offer);
			} else {
				fits = false;
			}
			if (fits) {
				out.add(o);
			}
		}
		return out;
	}

	private boolean prosthetic(int i) {
		return state(i) == Fitting.PROSTHETIC;
	}

	@Override
	protected void init() {
		for (int i = 0; i < slots(); i++) {
			int index = i;
			addRenderableWidget(new Blank(left() + 6, rowY(i), SLOT_W, ROW - 2, ImplantSlot.values()[i].label(), i == this.picked ? ACCENT : UiStyle.DIM, b -> {
				this.picked = index;
				this.rebuildWidgets();
			}));
		}
		int x = rightX();
		int y = rowY(0);
		int w = rightW();
		boolean looking = mode() == Fitting.Mode.LOOK;
		int state = state(this.picked);
		// take it out
		if (state == Fitting.IMPLANT || state == Fitting.REACTOR || state == Fitting.PROSTHETIC) {
			Component label = Component.translatable("screen.jaymospowers.fitting.out");
			if (!this.menu.outPrice().getString().isEmpty() && !prosthetic(this.picked)) {
				label = Component.translatable("screen.jaymospowers.fitting.priced", label, this.menu.outPrice());
			}
			FlatButton out = addRenderableWidget(FlatButton.builder(label, b -> act(Fitting.OUT, 0)).bounds(x, y, w, 16).build());
			out.active = !looking || prosthetic(this.picked);
			y += 20;
		}
		// refinish it
		if (state == Fitting.IMPLANT) {
			// (two to a row: four across left no room for their names)
			int bw = (w - 2) / 2;
			int n = 0;
			for (Finish finish : Finish.values()) {
				if (!finish.pickable) {
					continue;
				}
				FlatButton b = addRenderableWidget(new Swatch(x + n % 2 * (bw + 2), y + n / 2 * 18, bw, 16, finish));
				b.active = !looking;
				n++;
			}
			y += (n + 1) / 2 * 18 + 2;
		}
		// what could go in
		List<Integer> offers = fitting(this.picked);
		for (int o : offers) {
			if (y + 18 > rowY(ImplantSlot.values().length)) {
				break;
			}
			ItemStack offer = this.menu.offers().get(o);
			boolean limb = Prosthetics.kindOf(offer) != null;
			Component label = offer.getHoverName();
			// the Reactor Implant goes in for the Mad Tinkerer's own fee
			Component fee = RigImplant.is(offer) ? this.menu.reactorPrice() : this.menu.fitPrice();
			if (!limb && !fee.getString().isEmpty()) {
				label = Component.translatable("screen.jaymospowers.fitting.priced", label, fee);
			}
			int ref = this.menu.refs().get(o);
			FlatButton fit = addRenderableWidget(new Offer(x, y, w, 18, label, offer, b -> act(Fitting.FIT, ref)));
			fit.active = limb || !looking;
			y += 20;
		}
	}

	private void act(int action, int arg) {
		ClientPlayNetworking.send(new Fitting.Act(action, this.picked, arg));
	}

	@Override
	public void onClose() {
		ClientPlayNetworking.send(new Fitting.Close());
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private Component sub() {
		return switch (mode()) {
			case PAID -> Component.translatable("screen.jaymospowers.fitting.by", name(this.menu.fitter()));
			case SKILL -> Component.translatable("screen.jaymospowers.fitting.skilled");
			case FREE -> Component.translatable("screen.jaymospowers.fitting.free");
			case LOOK -> Component.translatable("screen.jaymospowers.fitting.look");
		};
	}

	private Component stateText(int i) {
		return switch (state(i)) {
			case Fitting.IMPLANT, Fitting.REACTOR, Fitting.PROSTHETIC -> stack(i).getHoverName();
			case Fitting.STUMP -> Component.translatable("screen.jaymospowers.fitting.stump");
			case Fitting.LIMB -> Component.translatable("screen.jaymospowers.fitting.own_legs");
			case Fitting.CLOSED -> Component.translatable("screen.jaymospowers.fitting.closed");
			default -> Component.translatable("screen.jaymospowers.fitting.empty");
		};
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left();
		int y = top();
		int w = panelW();
		UiStyle.panel(graphics, x, y, w, panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, w, null, this.title, sub(), ACCENT, 0);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// each slot: its part in a well, the slot's name and what's in it
		for (int i = 0; i < slots(); i++) {
			int ry = rowY(i);
			UiStyle.itemWell(graphics, this.font, stack(i), x + 9, ry + 2);
			UiStyle.line(graphics, this.font, ImplantSlot.values()[i].label(), x + 30, ry + 2, SLOT_W - 28, UiStyle.TEXT);
			UiStyle.line(graphics, this.font, stateText(i), x + 30, ry + 11, SLOT_W - 28, UiStyle.DIM);
		}
		if (fitting(this.picked).isEmpty() && state(this.picked) != Fitting.IMPLANT) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.fitting.nothing"), rightX(), rowY(0) + 4 + (state(this.picked)
				== Fitting.REACTOR || prosthetic(this.picked) ? 20 : 0), rightW(), UiStyle.DIM);
		}
		// the strain, red past the limit
		int strain = this.menu.strain();
		int limit = Math.max(1, this.menu.limit());
		int by = rowY(ImplantSlot.values().length) + 6;
		boolean over = strain > limit;
		UiStyle.line(graphics, this.font, Component.translatable(over ? "screen.jaymospowers.fitting.strain_over" : "screen.jaymospowers.fitting.strain",
			strain, limit), x + 8, by, w - 16, over ? OVER : UiStyle.TEXT);
		UiStyle.bar(graphics, x + 8, by + 11, w - 16, 4, strain / (float)limit, over ? OVER : ACCENT);
		// hovering a slot's part shows its item tip
		for (int i = 0; i < slots(); i++) {
			if (!stack(i).isEmpty() && UiStyle.over(mouseX, mouseY, x + 9, rowY(i) + 2, 16, 16)) {
				UiStyle.hover(graphics, this.font, stack(i).getHoverName(), List.of(stateText(i)), mouseX, mouseY);
			}
		}
	}

	/** A slot's row: drawn blank, the screen draws its part and words over it (its message is still the slot's name, for the narrator). */
	private static final class Blank extends FlatButton {
		private final int rim;

		Blank(int x, int y, int w, int h, Component message, int rim, OnPress onPress) {
			super(x, y, w, h, message, onPress, rim);
			this.rim = rim;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			UiStyle.button(graphics, Minecraft.getInstance().font, getX(), getY(), getWidth(), getHeight(), Component.empty(), this.rim, isHoveredOrFocused(),
				this.active);
		}
	}

	/** Something to fit: its item, then its name (and the fee). */
	private static final class Offer extends FlatButton {
		private final ItemStack stack;

		Offer(int x, int y, int w, int h, Component message, ItemStack stack, OnPress onPress) {
			super(x, y, w, h, message, onPress, ACCENT);
			this.stack = stack;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			UiStyle.button(graphics, Minecraft.getInstance().font, getX(), getY(), getWidth(), getHeight(), Component.empty(), ACCENT, isHoveredOrFocused(),
				this.active);
			graphics.item(this.stack, getX() + 1, getY() + 1);
			UiStyle.line(graphics, Minecraft.getInstance().font, getMessage(), getX() + 20, getY() + 5, getWidth() - 24, this.active ? UiStyle.TEXT : UiStyle.HINT);
		}
	}

	/** A finish to refinish in: a swatch of its colour with its name. */
	private final class Swatch extends FlatButton {
		private final Finish finish;

		Swatch(int x, int y, int w, int h, Finish finish) {
			super(x, y, w, h, finish.label(), b -> act(Fitting.REFINISH, finish.ordinal()), 0xFF000000 | finish.colour);
			this.finish = finish;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			super.extractContents(graphics, mouseX, mouseY, a);
			graphics.fill(getX() + 2, getY() + 2, getX() + 5, getY() + getHeight() - 2, 0xFF000000 | this.finish.colour);
		}
	}
}
