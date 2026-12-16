package com.jaymospowers.client.wounds;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.PartStrain;
import com.jaymospowers.core.wounds.Treatment;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymospowers.client.ui.FlatButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import com.jaymospowers.JaymosPowers;
import net.minecraft.resources.Identifier;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * (0.14.4) The body screen (Wounds phase 4): the creature being treated, its parts each a button (greyed where the
 * medicine in hand can't help), a person's drawn large as the HUD's silhouette beside them. Hovering a part or its
 * button shows its state in the box at the bottom. Picking one sends only the part ({@link Treatment.Treat}); the server
 * checks it again and runs the treatment (hold still). (0.15.18) Also opened from the inventory's {@link BodyButton}, to
 * look over your own wounds: Escape goes back to the inventory.
 * <p>
 * Opened with a healer's satchel in hand ({@link Treatment.Kit}), what it holds is in a row along the foot: each part
 * uses the satchel's best for it, or a kind clicked in the row (clicked again, back to the best). A whole-body remedy or
 * a drink in the row is used by clicking it.
 */
public class BodyScreen extends Screen {
	private static final int MAX_W = 360;
	private static final int ROW = 18;
	private static final int NAME_W = 54;
	/** Vanilla heart sprites drawn on each part row (9x9 pixels). */
	private static final int HEART = 9, HEART_STEP = 8, HEART_MIN_STEP = 5;
	/** Pixels of a heart sprite's left half (the half-heart sprite fills these). */
	private static final int HALF_HEART_W = 5;
	private static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
	private static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
	private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
	/** The silhouette's unit (pixels), and its size in units (as {@link WoundsHud}'s). */
	private static final int UNIT = 5, SIL_W = 8, SIL_H = 17;
	private static final int ACCENT = 0xFFC83232;
	/** A person's parts in plan order (head, body, left arm, right arm, left leg, right leg, left foot, right foot): x, y, w, h in units. */
	private static final int[][] BOXES = {
		{2, 0, 4, 4}, {2, 4, 4, 6}, {0, 4, 2, 6}, {6, 4, 2, 6}, {2, 10, 2, 5}, {4, 10, 2, 5}, {2, 15, 2, 2}, {4, 15, 2, 2},
	};

	/** A part's injury icons, stacked at the right end of its button: their size and how far each sits left of the last (pixels). */
	private static final int ICON = 10, ICON_STEP = 5;
	/**
	 * Andy's picks (2026-12-03): what is wrong with a part, at a glance. Each: the state bit (or {@link #WEAK}), its
	 * texture and that texture's size. Drawn in this order, so later ones lie on top. Bleeding and gone are OwlishMedia's
	 * CC0 icons (textures/gui/wounds/CREDITS.txt); the rest are sprites the game already has.
	 */
	private static final int WEAK = 1 << 16;
	private static final Object[][] ICONS = {
		{Treatment.BANDAGED, JaymosPowers.id("textures/item/linen_bandage.png"), 16},
		{Treatment.SPLINTED, JaymosPowers.id("textures/item/splint.png"), 16},
		{WEAK, Identifier.withDefaultNamespace("textures/mob_effect/weakness.png"), 18},
		{Treatment.FESTERING, Identifier.withDefaultNamespace("textures/mob_effect/poison.png"), 18},
		{Treatment.BLEEDING, JaymosPowers.id("textures/gui/wounds/bleeding.png"), 16},
		{Treatment.BROKEN, Identifier.withDefaultNamespace("textures/item/bone.png"), 16},
		{Treatment.MISSING, JaymosPowers.id("textures/gui/wounds/gone.png"), 32},
	};

	private final Treatment.OpenBody body;
	/** Opened from the inventory: Escape goes back to it. */
	private final boolean back;
	/** The satchel's row: a slot's size and step, and the kind clicked in it (-1: the best for each part). */
	private static final int KIT_SLOT = 18, KIT_STEP = 20;
	private int picked = -1;
	private final List<Button> partButtons = new ArrayList<>();

	public BodyScreen(Treatment.OpenBody body, boolean back) {
		super(body.look() ? Component.translatable("screen.jaymospowers.wounds.look") : Component.translatable("screen.jaymospowers.wounds.body", body.name()));
		this.body = body;
		this.back = back;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Treatment.OpenBody.TYPE, (payload, context) -> {
			var minecraft = context.client();
			boolean back = minecraft.gui.screen() instanceof InventoryScreen || minecraft.gui.screen() instanceof CreativeModeInventoryScreen;
			if (back && minecraft.player != null) {
				// leave the inventory as Escape would (the crafting grid empties on both sides), without going to the game
				minecraft.player.connection.send(new ServerboundContainerClosePacket(minecraft.player.containerMenu.containerId));
			}
			minecraft.gui.setScreen(new BodyScreen(payload, back));
		});
		BodyButton.init();
	}

	/** Whether the medicine in hand helps any part (when looking without medicine, none). */
	private boolean treating() {
		for (int i = 0; i < count(); i++) {
			if (helpsPart(i)) {
				return true;
			}
		}
		for (int k = 0; k < kitSize(); k++) {
			if ((kitHelps(k) & Treatment.Kit.USABLE) != 0) {
				return true;
			}
		}
		return false;
	}

	private int kitSize() {
		return this.body.kit().size();
	}

	private int kitHelps(int k) {
		return this.body.kit().helps().get(k);
	}

	private net.minecraft.world.item.ItemStack kitStack(int k) {
		return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(this.body.kit().items().get(k)),
			Math.max(1, this.body.kit().counts().get(k)));
	}

	/** The satchel kind part {@code i} would be treated with now: the one picked in the row, else its best; -1 if none helps. */
	private int kitFor(int i) {
		if (this.picked >= 0) {
			int helps = kitHelps(this.picked);
			return (helps & Treatment.Kit.WHOLE) == 0 && (helps & 1 << i) != 0 ? this.picked : -1;
		}
		List<Integer> best = this.body.kit().best();
		return i < best.size() ? best.get(i) : -1;
	}

	/** Whether part {@code i} can be treated from here: by the medicine in hand, or by the satchel's row. */
	private boolean helpsPart(int i) {
		return kitSize() > 0 ? kitFor(i) >= 0 : (state(i) & Treatment.HELPS) != 0;
	}

	private int kitPerRow() {
		return Math.max(1, (panelW() - 16) / KIT_STEP);
	}

	/** The satchel's row's height (0 without one). */
	private int kitH() {
		return kitSize() == 0 ? 0 : ((kitSize() + kitPerRow() - 1) / kitPerRow()) * KIT_STEP + 14;
	}

	private int kitX(int k) {
		return left() + 8 + (k % kitPerRow()) * KIT_STEP;
	}

	private int kitY(int k) {
		return top() + UiStyle.HEADER + bodyH() + 12 + (k / kitPerRow()) * KIT_STEP;
	}

	@Override
	public void onClose() {
		if (this.back && this.minecraft.player != null) {
			// (the inventory opens the creative one itself in creative)
			this.minecraft.gui.setScreen(new InventoryScreen(this.minecraft.player));
		} else {
			super.onClose();
		}
	}

	private boolean person() {
		return this.body.plan() == BodyPlan.HUMANOID.ordinal() && this.body.parts().size() == BOXES.length;
	}

	private int count() {
		return Math.min(this.body.parts().size(), Math.min(Math.min(this.body.points().size(), this.body.caps().size()), this.body.states().size()));
	}

	private int panelW() {
		return Math.min(MAX_W, this.width - 12);
	}

	private int buttonW() {
		return Math.max(120, Math.min(240, panelW() - (person() ? SIL_W * UNIT + 36 : 16)));
	}

	private int bodyH() {
		return Math.max(person() ? SIL_H * UNIT + 8 : 0, count() * ROW + 6);
	}

	private int panelH() {
		return UiStyle.HEADER + bodyH() + 6 + kitH();
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	private int rowY(int i) {
		return top() + UiStyle.HEADER + i * ROW;
	}

	private int buttonX() {
		return left() + panelW() - buttonW() - 8;
	}

	private int silX() {
		return person() ? left() + Math.max(8, (panelW() - buttonW() - 16 - SIL_W * UNIT) / 2) : left() + 8;
	}

	private BodyPart part(int i) {
		int ordinal = this.body.parts().get(i);
		return ordinal >= 0 && ordinal < BodyPart.values().length ? BodyPart.values()[ordinal] : BodyPart.BODY;
	}

	private float points(int i) {
		return Math.max(0.0F, this.body.points().get(i));
	}

	private float cap(int i) {
		return Math.max(0.0F, this.body.caps().get(i));
	}

	private float fraction(int i) {
		float cap = cap(i);
		return cap <= 0.0F ? 1.0F : Mth.clamp(points(i) / cap, 0.0F, 1.0F);
	}

	/** The part's state bits, plus {@link #WEAK} when it is there and at {@link PartStrain#LOW} of its health or less. */
	private int state(int i) {
		int state = this.body.states().get(i);
		if ((state & Treatment.MISSING) == 0 && fraction(i) <= PartStrain.LOW) {
			state |= WEAK;
		}
		return state;
	}

	/** Health points (2 per heart) rounded to whole half-hearts, as the heart bar draws them. */
	private static int halves(float healthPoints) {
		return Math.round(Math.max(0.0F, healthPoints));
	}

	/** A count of half-hearts as hearts: whole numbers without ".0", halves with ".5". */
	private static String heartsText(int halves) {
		return halves % 2 == 0 ? Integer.toString(halves / 2) : halves / 2 + ".5";
	}

	/** The part's hearts as the bar shows them, "now / most" (a part that is all there but a sliver shows at least half a heart). */
	private String partHearts(int i) {
		return heartsText(filledHalves(i)) + " / " + heartsText(capHalves(i));
	}

	/** The part's most, in whole half-hearts (at least one). */
	private int capHalves(int i) {
		return Math.max(1, halves(cap(i)));
	}

	/** The part's half-hearts now: all of them when it is whole, at least one while it has anything left. */
	private int filledHalves(int i) {
		int most = capHalves(i);
		if (fraction(i) >= 0.999F) {
			return most;
		}
		int now = Math.min(most, halves(points(i)));
		return now == 0 && points(i) > 0.01F ? 1 : now;
	}

	/** What the narrator reads for a part's button (its name is drawn over a blank button). */
	private Component narration(int i) {
		if ((this.body.states().get(i) & Treatment.MISSING) != 0) {
			return Component.translatable("screen.jaymospowers.wounds.narration_missing", part(i).displayName());
		}
		return Component.translatable("screen.jaymospowers.wounds.narration", part(i).displayName(), partHearts(i));
	}

	@Override
	protected void init() {
		int bw = buttonW();
		this.partButtons.clear();
		for (int i = 0; i < count(); i++) {
			int index = i;
			Button button = addRenderableWidget(new PartButton(buttonX(), rowY(i) + 1, bw, 16, narration(i), b -> {
				int kit = kitSize() > 0 && this.picked >= 0 ? this.body.kit().items().get(this.picked) : -1;
				ClientPlayNetworking.send(new Treatment.Treat(this.body.entity(), this.body.parts().get(index), kit));
				// to the game, where the treatment's bar shows
				this.minecraft.gui.setScreen(null);
			}));
			button.active = helpsPart(i);
			this.partButtons.add(button);
		}
		// (Andy's Visceral pick) the colour-blind colours, under the panel
		addRenderableWidget(FlatButton.builder(colourBlindLabel(), b -> {
			WoundColours.toggle();
			b.setMessage(colourBlindLabel());
		}).bounds(left(), Math.min(this.height - 18, top() + panelH() + 4), Math.min(160, panelW()), 14).build());
	}

	private static Component colourBlindLabel() {
		return Component.translatable(WoundColours.on() ? "screen.jaymospowers.wounds.colour_blind.on" : "screen.jaymospowers.wounds.colour_blind.off");
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** A click in the satchel's row: a part remedy is picked (again: back to the best), a whole-body one or a drink used. */
	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		int mx = (int)event.x(), my = (int)event.y();
		for (int k = 0; k < kitSize(); k++) {
			if (!UiStyle.over(mx, my, kitX(k), kitY(k), KIT_SLOT, KIT_SLOT)) {
				continue;
			}
			int helps = kitHelps(k);
			if ((helps & Treatment.Kit.WHOLE) != 0) {
				if ((helps & Treatment.Kit.USABLE) != 0) {
					ClientPlayNetworking.send(new Treatment.Treat(this.body.entity(), -1, this.body.kit().items().get(k)));
					this.minecraft.gui.setScreen(null);
				}
				return true;
			}
			this.picked = this.picked == k ? -1 : k;
			for (int i = 0; i < this.partButtons.size(); i++) {
				this.partButtons.get(i).active = helpsPart(i);
			}
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left();
		int y = top();
		int w = panelW();
		UiStyle.panel(graphics, x, y, w, panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, w, null, this.title, 
			Component.translatable(treating() || !this.body.look() ? "screen.jaymospowers.wounds.body_sub" : "screen.jaymospowers.wounds.look_sub"), ACCENT, 0);
		int hovered = -1;
		int bw = buttonW();
		for (int i = 0; i < count(); i++) {
			if (UiStyle.over(mouseX, mouseY, buttonX(), rowY(i), bw, ROW - 2)) {
				hovered = i;
			}
		}
		if (person()) {
			int sx = silX();
			int sy = y + UiStyle.HEADER + 4;
			for (int i = 0; i < BOXES.length; i++) {
				int[] box = BOXES[i];
				if (UiStyle.over(mouseX, mouseY, sx + box[0] * UNIT, sy + box[1] * UNIT, box[2] * UNIT, box[3] * UNIT)) {
					hovered = i;
				}
			}
			// the outline first, so shared edges stay dark
			for (int[] box : BOXES) {
				graphics.fill(sx + box[0] * UNIT - 1, sy + box[1] * UNIT - 1, sx + (box[0] + box[2]) * UNIT + 1, sy + (box[1] + box[3]) * UNIT + 1,
					0xFF000000 | WoundsHud.OUTLINE);
			}
			for (int i = 0; i < BOXES.length; i++) {
				int[] box = BOXES[i];
				int colour = (state(i) & Treatment.MISSING) != 0 ? WoundsHud.GONE : WoundColours.colour(fraction(i));
				if (i == hovered) {
					colour = WoundsHud.FLASH;
				}
				int x0 = sx + box[0] * UNIT, y0 = sy + box[1] * UNIT, x1 = sx + (box[0] + box[2]) * UNIT, y1 = sy + (box[1] + box[3]) * UNIT;
				graphics.fill(x0, y0, x1, y1, 0xFF000000 | colour);
				if ((state(i) & Treatment.MISSING) == 0 && i != hovered) {
					WoundColours.mark(graphics, x0, y0, x1, y1, fraction(i), 2, 0xFF);
				}
				// a red mark on a cut, green on festering, a pale bar on a splint
				if ((state(i) & Treatment.BLEEDING) != 0) {
					// (a heavy bleed's mark is bigger, and brighter)
					int size = heavy(state(i)) > 0 ? 4 : 2;
					graphics.fill(x0 + 1, y0 + 1, x0 + 1 + size, y0 + 1 + size, heavy(state(i)) > 0 ? 0xFFD01010 : 0xFF8A0303);
				}
				if ((state(i) & Treatment.FESTERING) != 0) {
					graphics.fill(x1 - 3, y0 + 1, x1 - 1, y0 + 3, WoundColours.on() ? 0xFF000000 | WoundColours.CB_FESTER : 0xFF5A8A20);
				}
				if ((state(i) & Treatment.SPLINTED) != 0) {
					graphics.fill(x0 + 1, y1 - 2, x1 - 1, y1 - 1, 0xFFD8C8A0);
				}
			}
		} else {
			for (int i = 0; i < count(); i++) {
				int ry = rowY(i);
				UiStyle.row(graphics, x + 6, ry, buttonX() - 4, ry + ROW - 2, i, i == hovered);
				UiStyle.line(graphics, this.font, states(i), x + 12, ry + 4, buttonX() - x - 20, UiStyle.DIM);
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// the satchel's row: what it holds, the one picked ringed
		int kitHovered = -1;
		if (kitSize() > 0) {
			Component label = this.picked >= 0 ? kitStack(this.picked).getHoverName() : Component.translatable("screen.jaymospowers.wounds.satchel_best");
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.wounds.satchel_row", label), x + 8, kitY(0) - 11, w - 16, UiStyle.DIM);
			for (int k = 0; k < kitSize(); k++) {
				int kx = kitX(k), ky = kitY(k);
				if (k == this.picked) {
					graphics.fill(kx - 2, ky - 2, kx + KIT_SLOT, ky + KIT_SLOT, ACCENT);
				}
				UiStyle.itemWell(graphics, this.font, kitStack(k), kx, ky);
				int helps = kitHelps(k);
				if ((helps & Treatment.Kit.WHOLE) != 0 && (helps & Treatment.Kit.USABLE) == 0) {
					// (nothing it can do for them now)
					graphics.fill(kx, ky, kx + 16, ky + 16, 0x90000000);
				}
				if (UiStyle.over(mouseX, mouseY, kx, ky, KIT_SLOT, KIT_SLOT)) {
					kitHovered = k;
				}
			}
		}
		// part name, scaling heart bar, and injury icons on each button (over the widgets)
		for (int i = 0; i < count(); i++) {
			int state = state(i);
			int bx = buttonX();
			int by = rowY(i) + 1;
			boolean active = helpsPart(i);
			int nameColour = active || this.body.look() ? UiStyle.TEXT : UiStyle.DIM;
			UiStyle.line(graphics, this.font, part(i).displayName(), bx + 5, by + 4, NAME_W, nameColour);
			int shown = 0;
			for (Object[] icon : ICONS) {
				if ((state & (int)icon[0]) != 0) {
					shown++;
				}
			}
			int ix = bx + bw - 3 - ICON;
			int iy = by + (16 - ICON) / 2;
			int iconsW = shown > 0 ? ICON + (shown - 1) * ICON_STEP + 4 : 0;
			int hx = bx + 5 + NAME_W + 4;
			int hy = by + (16 - HEART) / 2;
			int availW = bx + bw - 4 - iconsW - hx;
			drawHearts(graphics, i, state, hx, hy, availW);
			// the first drawn sits furthest left, so the last (on top) is at the right end
			int at = ix - (shown - 1) * ICON_STEP;
			for (Object[] icon : ICONS) {
				if ((state & (int)icon[0]) != 0) {
					int size = (int)icon[2];
					graphics.blit(RenderPipelines.GUI_TEXTURED, (Identifier)icon[1], at, iy, 0.0F, 0.0F, ICON, ICON, size, size, size, size);
					at += ICON_STEP;
				}
			}
		}
		// a part's hearts and state are its hover box; how treating works is the header's
		if (hovered >= 0) {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("screen.jaymospowers.wounds.health", heartsText(filledHalves(hovered)), heartsText(capHalves(hovered))));
			Component st = states(hovered);
			if (!st.getString().isEmpty()) {
				lines.add(st);
			}
			if (!helpsPart(hovered) && treating()) {
				lines.add(Component.translatable("screen.jaymospowers.wounds.state.cannot"));
			} else if (kitSize() > 0 && kitFor(hovered) >= 0) {
				lines.add(Component.translatable("screen.jaymospowers.wounds.satchel_uses", kitStack(kitFor(hovered)).getHoverName()));
			}
			UiStyle.hover(graphics, this.font, part(hovered).displayName(), lines, mouseX, mouseY);
		} else if (kitHovered >= 0) {
			int helps = kitHelps(kitHovered);
			String how = (helps & Treatment.Kit.WHOLE) != 0 ? (helps & Treatment.Kit.USABLE) != 0 ? "satchel_use_whole" : "satchel_whole_not_now"
				: kitHovered == this.picked ? "satchel_unpick" : "satchel_pick";
			UiStyle.hover(graphics, this.font, kitStack(kitHovered).getHoverName(), Component.translatable("screen.jaymospowers.wounds." + how), mouseX, mouseY);
		} else if (UiStyle.over(mouseX, mouseY, x, y, w, UiStyle.HEADER)) {
			UiStyle.hover(graphics, this.font, this.title,
				Component.translatable(treating() || !this.body.look() ? "screen.jaymospowers.wounds.help" : "screen.jaymospowers.wounds.look_help"), mouseX, mouseY);
		}
	}

	/** Draws a part's scaling heart bar inside its button, tightening spacing or collapsing to a counter if very large. */
	private void drawHearts(GuiGraphicsExtractor graphics, int i, int state, int x, int y, int availW) {
		if (availW < HEART) {
			return;
		}
		if ((state & Treatment.MISSING) != 0) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.wounds.state.missing"), x, y + 1, availW, UiStyle.DIM);
			return;
		}
		// containers and fill both count whole half-hearts, so a whole part fills every container; an odd count ends on
		// half a container, as the part's last half-heart
		int capHalf = capHalves(i);
		int filledHalf = filledHalves(i);
		int totalHearts = (capHalf + 1) / 2;
		int maxStep = totalHearts <= 1 ? HEART_STEP : (availW - HEART) / (totalHearts - 1);
		if (maxStep >= HEART_MIN_STEP) {
			int step = Math.min(HEART_STEP, maxStep);
			for (int h = 0; h < totalHearts; h++) {
				int hx = x + h * step;
				if (capHalf - h * 2 == 1) {
					// the last, half a heart deep: only the left half of its container
					graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, HEART, HEART, 0, 0, hx, y, HALF_HEART_W, HEART);
				} else {
					graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, hx, y, HEART, HEART);
				}
				int rem = filledHalf - h * 2;
				if (rem >= 2) {
					graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_FULL, hx, y, HEART, HEART);
				} else if (rem == 1) {
					graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_HALF, hx, y, HEART, HEART);
				}
			}
		} else {
			// extreme heart counts: single heart icon plus exact numeric count so nothing overflows the button
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, x, y, HEART, HEART);
			if (filledHalf >= 2) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_FULL, x, y, HEART, HEART);
			} else if (filledHalf == 1) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_HALF, x, y, HEART, HEART);
			}
			Component count = Component.literal(partHearts(i));
			UiStyle.line(graphics, this.font, count, x + HEART + 3, y + 1, Math.max(0, availW - HEART - 3), UiStyle.TEXT);
		}
	}

	/** The part's states, joined: broken, bleeding, festering, splinted, bandaged, gone, weak. */
	private Component states(int i) {
		int state = state(i);
		List<String> words = new ArrayList<>();
		String[] keys = {"broken", "bleeding", "festering", "splinted", "bandaged", "missing", "weak"};
		int[] bits = {Treatment.BROKEN, Treatment.BLEEDING, Treatment.FESTERING, Treatment.SPLINTED, Treatment.BANDAGED, Treatment.MISSING, WEAK};
		int heavy = heavy(state);
		for (int k = 0; k < keys.length; k++) {
			if ((state & bits[k]) != 0) {
				// a heavy bleed says how many more dressings it takes
				words.add(bits[k] == Treatment.BLEEDING && heavy > 0
					? Component.translatable("screen.jaymospowers.wounds.state.heavy_bleeding", heavy).getString()
					: Component.translatable("screen.jaymospowers.wounds.state." + keys[k]).getString());
			}
		}
		return Component.literal(String.join(", ", words));
	}

	/** A heavy bleed's layers in a part's state (0: none, or a plain cut). */
	private static int heavy(int state) {
		return state >>> Treatment.HEAVY_SHIFT & 0b111;
	}

	static int colour(float fraction) {
		if (fraction > 0.75F) {
			return WoundsHud.GOOD;
		}
		if (fraction > 0.5F) {
			return WoundsHud.FAIR;
		}
		if (fraction > 0.25F) {
			return WoundsHud.POOR;
		}
		return fraction > 0.0F ? WoundsHud.BAD : WoundsHud.GONE;
	}

	/**
	 * A part's row: a flat button drawn blank (the screen draws the part's name, hearts and marks over it), whose message is
	 * still the part's name and hearts, so the narrator reads it.
	 */
	private static final class PartButton extends FlatButton {
		PartButton(int x, int y, int w, int h, Component message, OnPress onPress) {
			super(x, y, w, h, message, onPress, UiStyle.DIM);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			UiStyle.button(graphics, Minecraft.getInstance().font, getX(), getY(), getWidth(), getHeight(), Component.empty(), UiStyle.DIM,
				isHoveredOrFocused(), this.active);
		}
	}
}
