package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.client.KitchenUi;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.CorpseLootMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A body's loot screen ({@link CorpseLootMenu}), in the Kitchen's panel like the lunch box's: its armour down the left,
 * the body itself in the well beside it, drawn as it lies (its own renderer: ragdoll, wounds, arrows, shut eyes) and seen
 * from above, turning a little with the mouse; its hands to the right of that, its pockets on the right, your inventory
 * below. What's taken comes off the body in the well too. A player's body has the wide screen ({@link CorpseLootMenu}), and
 * so does a mob's that wore harness or a fitted piece (a scouter, a made or a smith's limb): a block of it to the right of the pockets, titled.
 */
public class CorpseLootScreen extends AbstractContainerScreen<CorpseLootMenu> {
	private static final int WIDTH = 176, HEIGHT = 188;
	/** How steeply the body is looked down on (degrees), and how far the mouse turns it either way. */
	private static final float LOOK_DOWN = 60.0F, TURN = 60.0F;
	/** The most pixels a block is drawn at (a small body isn't blown up past this). */
	private static final float MAX_SCALE = 34.0F;
	private float xMouse;

	public CorpseLootScreen(CorpseLootMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, menu.width(WIDTH), HEIGHT);
		this.inventoryLabelY = CorpseLootMenu.INVENTORY_Y - 11;
		if (menu.inventoryX() != 8) {
			this.inventoryLabelX = menu.inventoryX();
		}
	}

	/** The cut-off button (in the free spot above the hands) and its list of parts, beside it over the pockets. */
	private static final int CUT_X = CorpseLootMenu.HANDS_X - 1, CUT_Y = CorpseLootMenu.TOP - 1, CUT_SIZE = 18,
		LIST_X = CorpseLootMenu.POCKETS_X - 1, LIST_W = 74, LIST_ROW = 12;
	private static final String[] PART_KEYS = {"head", "right_arm", "left_arm", "right_leg", "left_leg"};
	private static final net.minecraft.world.item.ItemStack CUT_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_AXE);
	/** A piece bolted on: a red wash over its slot. */
	private static final int LOCKED = 0x50C03030;
	private boolean listOpen;

	/** The Take all button: right-aligned on the line over your inventory, this tall. */
	private static final int TAKE_H = 11;

	/** Drawn in the arrow button (Andy, 2026-12-09: "a number of arrows displayed in the corpse inventory"). */
	private static final net.minecraft.world.item.ItemStack ARROW_ICON = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW);

	/** Whether the mouse is on the arrow button (shown while arrows are still stuck in the body). */
	private boolean overArrows(int mouseX, int mouseY) {
		return this.menu.arrowsIn() > 0
			&& KitchenUi.over(mouseX, mouseY, this.leftPos + CorpseLootMenu.ARROWS_X, this.topPos + CorpseLootMenu.ARROWS_Y, 18, 18);
	}

	private int takeWidth() {
		return this.font.width(Component.translatable("screen.jaymoskitchen.corpse.take_all")) + 10;
	}

	private int takeX() {
		return this.leftPos + this.imageWidth - 7 - takeWidth();
	}

	private int takeY() {
		return this.topPos + this.inventoryLabelY - 2;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
		float a = graphics.partialTicks();
		this.xMouse = mouseX;
		super.extractRenderState(graphics);
		boolean overTake = KitchenUi.over(mouseX, mouseY, takeX(), takeY(), takeWidth(), TAKE_H);
		KitchenUi.button(graphics, this.font, takeX(), takeY(), takeWidth(), TAKE_H, Component.translatable("screen.jaymoskitchen.corpse.take_all"),
			KitchenUi.ACCENT, overTake, true);
		int arrows = this.menu.arrowsIn();
		if (arrows > 0) {
			// the arrows still stuck in it, counted in the well's corner: a click pulls one out
			int ax = this.leftPos + CorpseLootMenu.ARROWS_X, ay = this.topPos + CorpseLootMenu.ARROWS_Y;
			boolean overArrows = overArrows(mouseX, mouseY);
			KitchenUi.button(graphics, this.font, ax, ay, 18, 18, Component.empty(), KitchenUi.ACCENT, overArrows, true);
			graphics.item(ARROW_ICON, ax + 1, ay + 1);
			graphics.itemDecorations(this.font, ARROW_ICON, ax + 1, ay + 1, String.valueOf(arrows));
			if (overArrows && !this.listOpen) {
				KitchenUi.tip(graphics, this.font, java.util.List.of(Component.translatable("screen.jaymoskitchen.corpse.arrows", arrows),
					Component.translatable("screen.jaymoskitchen.corpse.arrows.tip").withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, mouseY);
			}
		}
		if (!this.menu.canCut()) {
			return;
		}
		int x = this.leftPos, y = this.topPos;
		boolean overCut = KitchenUi.over(mouseX, mouseY, x + CUT_X, y + CUT_Y, CUT_SIZE, CUT_SIZE);
		KitchenUi.button(graphics, this.font, x + CUT_X, y + CUT_Y, CUT_SIZE, CUT_SIZE, Component.empty(), KitchenUi.ACCENT, overCut || this.listOpen, true);
		graphics.item(CUT_ICON, x + CUT_X + 1, y + CUT_Y + 1);
		for (int i = 0; i < 4 && this.menu.canCutOff(); i++) {
			if (this.menu.attached(i) >= 0 && this.menu.slots.get(i).isActive()) {
				var slot = this.menu.slots.get(i);
				graphics.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, LOCKED);
			}
		}
		if (this.listOpen) {
			int[] parts = partsOn();
			int top = y + CUT_Y;
			graphics.fill(x + LIST_X - 1, top - 1, x + LIST_X + LIST_W + 1, top + parts.length * LIST_ROW + 1, KitchenUi.WELL_EDGE);
			for (int i = 0; i < parts.length; i++) {
				int rowY = top + i * LIST_ROW;
				boolean over = KitchenUi.over(mouseX, mouseY, x + LIST_X, rowY, LIST_W, LIST_ROW);
				graphics.fill(x + LIST_X, rowY, x + LIST_X + LIST_W, rowY + LIST_ROW, KitchenUi.PANEL);
				KitchenUi.row(graphics, x + LIST_X, rowY, x + LIST_X + LIST_W, rowY + LIST_ROW, i, over);
				KitchenUi.line(graphics, this.font, Component.translatable("screen.jaymoskitchen.corpse.cut." + rowKey(parts[i])),
					x + LIST_X + 4, rowY + 2, LIST_W - 8, over ? KitchenUi.TEXT : KitchenUi.DIM);
			}
			if (parts.length == 0) {
				graphics.fill(x + LIST_X, top, x + LIST_X + LIST_W, top + LIST_ROW, KitchenUi.PANEL);
				KitchenUi.line(graphics, this.font, Component.translatable("screen.jaymoskitchen.corpse.cut.none"), x + LIST_X + 4, top + 2,
					LIST_W - 8, KitchenUi.HINT);
			}
		} else if (overCut) {
			KitchenUi.tip(graphics, this.font, Component.translatable("screen.jaymoskitchen.corpse.cut.tip"), mouseX, mouseY);
		}
	}

	/**
	 * The parts still on the body, as indexes into {@link CorpseLootMenu#PARTS}, then {@link #REACTOR_ROW} for a Reactor
	 * Implant still in it (Andy: "alongside arms legs and head").
	 */
	private int[] partsOn() {
		if (this.menu.corpse == null) {
			return new int[0];
		}
		int missing = this.menu.corpse.missing();
		java.util.stream.IntStream parts = this.menu.canCutOff()
			? java.util.stream.IntStream.range(0, CorpseLootMenu.PARTS.length).filter(i -> (missing & CorpseLootMenu.PARTS[i]) == 0)
			: java.util.stream.IntStream.empty();
		return java.util.stream.IntStream.concat(parts, this.menu.reactor() ? java.util.stream.IntStream.of(REACTOR_ROW) : java.util.stream.IntStream.empty())
			.toArray();
	}

	/** {@link #partsOn}'s row for the Reactor Implant. */
	private static final int REACTOR_ROW = CorpseLootMenu.PARTS.length;

	private static String rowKey(int row) {
		return row == REACTOR_ROW ? "reactor" : PART_KEYS[row];
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (this.minecraft != null && this.minecraft.gameMode != null && !this.listOpen && overArrows((int) event.x(), (int) event.y())) {
			// (the pull's own sound answers: an arrow drawn out whole, or snapping)
			this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, CorpseLootMenu.PULL_ARROW);
			return true;
		}
		if (this.minecraft != null && this.minecraft.gameMode != null && !this.listOpen
			&& KitchenUi.over((int) event.x(), (int) event.y(), takeX(), takeY(), takeWidth(), TAKE_H)) {
			this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, CorpseLootMenu.TAKE_ALL);
			this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
				net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.25F));
			return true;
		}
		if (this.menu.canCut() && this.minecraft != null && this.minecraft.gameMode != null) {
			int x = this.leftPos, y = this.topPos;
			if (this.listOpen) {
				int[] parts = partsOn();
				for (int i = 0; i < parts.length; i++) {
					if (KitchenUi.over((int) event.x(), (int) event.y(), x + LIST_X, y + CUT_Y + i * LIST_ROW, LIST_W, LIST_ROW)) {
						this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId,
							parts[i] == REACTOR_ROW ? CorpseLootMenu.CUT_REACTOR : CorpseLootMenu.CUT + parts[i]);
						this.listOpen = false;
						return true;
					}
				}
			}
			if (KitchenUi.over((int) event.x(), (int) event.y(), x + CUT_X, y + CUT_Y, CUT_SIZE, CUT_SIZE)) {
				this.listOpen = !this.listOpen;
				this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
					net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.25F));
				return true;
			}
			if (this.listOpen) {
				this.listOpen = false;
				return true;
			}
			// a piece bolted on: a click on it cuts off the part it's on
			net.minecraft.client.gui.components.inventory.SlotWidget hovered = this.getHoveredSlot();
			int index = hovered == null ? -1 : hovered.slot().index;
			if (this.menu.canCutOff() && index >= 0 && index < CorpseLoot_GEAR && this.menu.partFor(index) != 0) {
				this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, CorpseLootMenu.CUT_GEAR + index);
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** The worn pieces' tooltips also say which part of the body they're bolted to. */
	@Override
	protected void updateSlotWidgets() {
		java.util.List<net.minecraft.client.gui.components.inventory.SlotWidget> widgets = new java.util.ArrayList<>();
		for (net.minecraft.world.inventory.Slot slot : this.menu.slots) {
			widgets.add(new net.minecraft.client.gui.components.inventory.SlotWidget(slot, this.minecraft, this.imageWidth, this.leftPos,
				this.topPos, (on, stack) -> net.minecraft.client.gui.components.Tooltip.createForItem(tooltipFor(on.index, stack), stack)));
		}
		this.setSlotWidgets(widgets);
	}

	private java.util.List<Component> tooltipFor(int index, net.minecraft.world.item.ItemStack stack) {
		java.util.List<Component> lines = new java.util.ArrayList<>(getTooltipFromItem(this.minecraft, stack));
		if (index < CorpseLoot_GEAR) {
			int on = this.menu.attached(index);
			int part = this.menu.partFor(index);
			if (on == 0) {
				lines.add(Component.translatable("screen.jaymoskitchen.corpse.attached.torso").withStyle(net.minecraft.ChatFormatting.RED));
			} else if (part != 0) {
				int i = java.util.Arrays.stream(CorpseLootMenu.PARTS).boxed().toList().indexOf(part);
				lines.add(Component.translatable("screen.jaymoskitchen.corpse.attached." + PART_KEYS[i]).withStyle(net.minecraft.ChatFormatting.RED));
			}
		}
		return lines;
	}

	/** The gear slots come first in the menu ({@code CorpseLoot.GEAR}: head, chest, legs, feet, body, hands). */
	private static final int CorpseLoot_GEAR = 7;

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
		float a = graphics.partialTicks();
		super.extractBackground(graphics);
		int x = this.leftPos;
		int y = this.topPos;
		KitchenUi.panel(graphics, x, y, this.imageWidth, HEIGHT, KitchenUi.ACCENT);
		KitchenUi.rule(graphics, x + 6, x + this.imageWidth - 6, y + this.inventoryLabelY - 4);
		KitchenUi.slots(graphics, this.menu.slots, x, y);
		covers(graphics, x, y);
		int x0 = x + CorpseLootMenu.BODY_X, y0 = y + CorpseLootMenu.BODY_Y;
		KitchenUi.well(graphics, x0, y0, CorpseLootMenu.BODY_W, CorpseLootMenu.BODY_H);
		body(graphics, x0 + 1, y0 + 1, x0 + CorpseLootMenu.BODY_W - 1, y0 + CorpseLootMenu.BODY_H - 1);
	}

	/** A slot still to be searched: dark, and dimmer still. */
	private static final int COVER = 0xC0101014, COVER_MARK = 0xFF4A4F5A, SEARCH_FILL = 0x60E0A050, SPINNER_LIT = 0xFFE0A050;

	/**
	 * Andy (2026-12-09: "like tarkov or arc raiders"): each of the body's slots still to be searched is a dark slot with a faint
	 * mark; the one being searched now fills from the bottom as the search goes, a light running round its edge.
	 */
	private void covers(GuiGraphicsExtractor graphics, int x, int y) {
		if (!this.menu.searches()) {
			return;
		}
		long ms = net.minecraft.util.Util.getMillis();
		for (int i = 0; i < CorpseLoot_SIZE && i < this.menu.slots.size(); i++) {
			if (!this.menu.searched(i) || this.menu.turnedUp(i)) {
				continue;
			}
			var slot = this.menu.slots.get(i);
			int sx = x + slot.x, sy = y + slot.y;
			KitchenUi.well(graphics, sx - 1, sy - 1, 18, 18);
			graphics.fill(sx, sy, sx + 16, sy + 16, COVER);
			if (this.menu.searchingNow(i)) {
				int h = Math.round(16 * this.menu.searchProgress());
				graphics.fill(sx, sy + 16 - h, sx + 16, sy + 16, SEARCH_FILL);
				// (a light running round the edge, a turn every 0.8 s)
				int step = (int) (ms / 50L % 16L);
				int[][] ring = {{0, 0}, {5, 0}, {10, 0}, {15, 0}, {15, 5}, {15, 10}, {15, 15}, {10, 15}, {5, 15}, {0, 15}, {0, 10}, {0, 5}};
				int lit = step % ring.length;
				for (int k = 0; k < ring.length; k++) {
					int[] p = ring[k];
					int d = Math.floorMod(lit - k, ring.length);
					if (d < 3) {
						graphics.fill(sx + p[0], sy + p[1], sx + p[0] + 1, sy + p[1] + 1, KitchenUi.fade(SPINNER_LIT, 1.0F - d / 3.0F));
					}
				}
			} else {
				graphics.text(this.font, Component.literal("?"), sx + 5, sy + 4, COVER_MARK);
			}
		}
	}

	/** All the body's slots, before your inventory's ({@code CorpseLoot.SIZE}). */
	private static final int CorpseLoot_SIZE = 7 + 36 + CorpseEntity.EXTRA_SLOTS;

	/** The body, drawn by its own renderer, centred in the box and fitted to it. */
	private void body(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
		CorpseEntity corpse = this.menu.corpse;
		if (corpse == null || corpse.isRemoved() || this.minecraft == null) {
			return;
		}
		EntityRenderer<? super CorpseEntity, ?> renderer = this.minecraft.getEntityRenderDispatcher().getRenderer(corpse);
		EntityRenderState state = renderer.createRenderState(corpse, 1.0F);
		state.shadowPieces.clear();
		state.outlineColor = 0;
		// (on the client the corpse's box takes in the whole drawn ragdoll: see CorpseEntity#makeBoundingBox)
		AABB box = corpse.getBoundingBox();
		Vec3 centre = box.getCenter();
		Vector3f middle = new Vector3f((float) (centre.x - corpse.getX()), (float) (centre.y - corpse.getY()), (float) (centre.z - corpse.getZ()));
		float turn = KMth.clamp((this.xMouse - (x0 + x1) / 2.0F) / ((x1 - x0) / 2.0F), -1.0F, 1.0F) * TURN;
		Quaternionf camera = new Quaternionf().rotateX(LOOK_DOWN * Mth.DEG_TO_RAD);
		Quaternionf rotation = new Quaternionf().rotateZ(Mth.PI).mul(camera).rotateY(turn * Mth.DEG_TO_RAD);
		// moved so the middle of the body is at the middle of the box (the model is turned about its own feet)
		Vector3f translation = rotation.transform(middle).negate();
		float size = (float) Math.max(0.5, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())));
		float scale = Math.min(MAX_SCALE, (x1 - x0 - 6) / (size * 1.15F));
		graphics.entity(state, scale, translation, rotation, camera, x0, y0, x1, y1);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics) {
		int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
		if (this.menu.harnessPlaces > 0) {
			// (the name stops where the harness block starts)
			KitchenUi.line(graphics, this.font, this.title, this.titleLabelX, this.titleLabelY, CorpseLootMenu.MOB_HARNESS_X - this.titleLabelX - 6, KitchenUi.ACCENT);
			// (the pieces of the Frostborn's work or a smith's limbs come after the harness: titled for what's there)
			String block = this.menu.fitted == 0 ? "harness" : this.menu.fitted == this.menu.harnessPlaces ? "fitted" : "harness_fitted";
			KitchenUi.line(graphics, this.font, Component.translatable("container.jaymoskitchen.corpse." + block), CorpseLootMenu.MOB_HARNESS_X, this.titleLabelY,
				CorpseLootMenu.MOB_HARNESS_COLUMNS * 18, KitchenUi.ACCENT);
		} else {
			KitchenUi.line(graphics, this.font, this.title, this.titleLabelX, this.titleLabelY, this.imageWidth - this.titleLabelX * 2, KitchenUi.ACCENT);
		}
		graphics.text(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, KitchenUi.DIM);
	}
}
