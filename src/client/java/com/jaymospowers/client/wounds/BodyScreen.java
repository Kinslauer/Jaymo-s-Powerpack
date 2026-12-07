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
 */
public class BodyScreen extends Screen {
	private static final int MAX_W = 320;
	private static final int ROW = 18;
	private static final int BUTTON_W = 130;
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
			if ((state(i) & Treatment.HELPS) != 0) {
				return true;
			}
		}
		return false;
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
		return Math.min(this.body.parts().size(), Math.min(this.body.fractions().size(), this.body.states().size()));
	}

	private int panelW() {
		return Math.min(MAX_W, this.width - 12);
	}

	private int bodyH() {
		return Math.max(person() ? SIL_H * UNIT + 8 : 0, count() * ROW + 6);
	}

	private int panelH() {
		return UiStyle.HEADER + bodyH() + 6;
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
		return left() + panelW() - BUTTON_W - 8;
	}

	private int silX() {
		return person() ? left() + Math.max(8, (panelW() - BUTTON_W - 16 - SIL_W * UNIT) / 2) : left() + 8;
	}

	private BodyPart part(int i) {
		int ordinal = this.body.parts().get(i);
		return ordinal >= 0 && ordinal < BodyPart.values().length ? BodyPart.values()[ordinal] : BodyPart.BODY;
	}

	/** The part's state bits, plus {@link #WEAK} when it is there and at {@link PartStrain#LOW} of its health or less. */
	private int state(int i) {
		int state = this.body.states().get(i);
		if ((state & Treatment.MISSING) == 0 && this.body.fractions().get(i) <= PartStrain.LOW) {
			state |= WEAK;
		}
		return state;
	}

	private Component label(int i) {
		int percent = Math.round(Mth.clamp(this.body.fractions().get(i), 0.0F, 1.0F) * 100.0F);
		return Component.literal(part(i).displayName().getString() + "  " + percent + "%");
	}

	@Override
	protected void init() {
		for (int i = 0; i < count(); i++) {
			int index = i;
			Button button = addRenderableWidget(FlatButton.builder(label(i), b -> {
				ClientPlayNetworking.send(new Treatment.Treat(this.body.entity(), this.body.parts().get(index)));
				// to the game, where the treatment's bar shows
				this.minecraft.gui.setScreen(null);
			}).bounds(buttonX(), rowY(i) + 1, BUTTON_W, 16).build());
			button.active = (state(i) & Treatment.HELPS) != 0;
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

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left();
		int y = top();
		int w = panelW();
		UiStyle.panel(graphics, x, y, w, panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, w, null, this.title, 
			Component.translatable(treating() || !this.body.look() ? "screen.jaymospowers.wounds.body_sub" : "screen.jaymospowers.wounds.look_sub"), ACCENT, 0);
		int hovered = -1;
		for (int i = 0; i < count(); i++) {
			if (UiStyle.over(mouseX, mouseY, buttonX(), rowY(i), BUTTON_W, ROW - 2)) {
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
				int colour = (state(i) & Treatment.MISSING) != 0 ? WoundsHud.GONE : WoundColours.colour(this.body.fractions().get(i));
				if (i == hovered) {
					colour = WoundsHud.FLASH;
				}
				int x0 = sx + box[0] * UNIT, y0 = sy + box[1] * UNIT, x1 = sx + (box[0] + box[2]) * UNIT, y1 = sy + (box[1] + box[3]) * UNIT;
				graphics.fill(x0, y0, x1, y1, 0xFF000000 | colour);
				if ((state(i) & Treatment.MISSING) == 0 && i != hovered) {
					WoundColours.mark(graphics, x0, y0, x1, y1, this.body.fractions().get(i), 2, 0xFF);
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
		// what is wrong with each part, stacked at its button's right end (over the widgets): the more, the messier
		for (int i = 0; i < count(); i++) {
			int state = state(i);
			int ix = buttonX() + BUTTON_W - 3 - ICON;
			int iy = rowY(i) + 1 + (16 - ICON) / 2;
			int shown = 0;
			for (Object[] icon : ICONS) {
				if ((state & (int)icon[0]) != 0) {
					shown++;
				}
			}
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
		// (Andy's menu picks, 2026-12-03) a part's health and state are its hover box; how treating works is the header's
		if (hovered >= 0) {
			List<Component> lines = new ArrayList<>();
			int percent = Math.round(Mth.clamp(this.body.fractions().get(hovered), 0.0F, 1.0F) * 100.0F);
			lines.add(Component.translatable("screen.jaymospowers.wounds.health", percent));
			lines.add(states(hovered));
			if ((state(hovered) & Treatment.HELPS) == 0 && treating()) {
				lines.add(Component.translatable("screen.jaymospowers.wounds.state.cannot"));
			}
			UiStyle.hover(graphics, this.font, part(hovered).displayName(), lines, mouseX, mouseY);
		} else if (UiStyle.over(mouseX, mouseY, x, y, w, UiStyle.HEADER)) {
			UiStyle.hover(graphics, this.font, this.title,
				Component.translatable(treating() || !this.body.look() ? "screen.jaymospowers.wounds.help" : "screen.jaymospowers.wounds.look_help"), mouseX, mouseY);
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
}
