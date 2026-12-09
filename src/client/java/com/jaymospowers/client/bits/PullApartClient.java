package com.jaymospowers.client.bits;

import com.jaymospowers.bits.PullApart;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.bits.mixin.HoveredSlotAccessor;
import com.jaymospowers.client.mixin.ContainerScreenAccessor;
import com.jaymospowers.client.packlook.DarkPanels;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Pulling things apart in the inventory, the client's half ({@link PullApart} has the rest). Two ways in:
 * <ul>
 * <li>Andy: "there should also be an iron pick icon that you can click to enter the deconstruct mode, hovering the button
 * should tell you this, and a tool tip should appear after clicking explaining", then "make it smaller than an item, and
 * place it next to the crafting square, within the inventory window". So a small pick sits in the survival inventory,
 * under the crafting grid's result slot (clear of the recipe book's button). Hover it and it says what it does;
 * click it and deconstruct mode is on: the things that come apart are outlined in gold, an explanation shows beside
 * the pick for a few seconds, and holding a click on one pulls one apart (Shift, the whole stack). Click the pick
 * again, or close the screen, and it's off.</li>
 * <li>Without the mode, holding Ctrl + right-click pulls one apart and Ctrl + Shift + right-click the whole stack.</li>
 * </ul>
 * Either way the click is held for {@link #HOLD_MS} while the slot fills with gold, and only then does it come apart;
 * letting go or moving off the slot before then leaves it whole.
 * The Ctrl click works in every container screen (chests too); both only with nothing on the cursor, and not in the
 * creative inventory (its slots aren't the server's).
 */
public final class PullApartClient {
	/** How long the explanation stays up after the mode is turned on (ms). */
	static final long EXPLAIN_MS = 6000L;

	/** Whether deconstruct mode is on, and the screen it was turned on in (a new screen starts with it off). */
	private static boolean on;
	private static @Nullable Screen modeScreen;
	/** When the mode was last turned on (for the explanation). */
	private static long turnedOn;
	/**
	 * How long a click must be held on a thing before it comes apart (Andy: "the deconstruction should play a small
	 * animation so you dont misclick"), and how long the slot flashes once it has.
	 */
	static final long HOLD_MS = 450L, FLASH_MS = 200L;
	/** The hold under way: the screen and slot, the stack it started on, the mouse button (-1: none), whether Shift was down. */
	private static @Nullable AbstractContainerScreen<?> holdScreen;
	private static @Nullable Slot holdSlot, flashSlot;
	private static ItemStack holdItem = ItemStack.EMPTY;
	private static int holdButton = -1;
	private static boolean holdWhole;
	private static long holdFrom, flashFrom;

	private PullApartClient() {
	}

	public static void init() {
		// what the server takes apart by recipe (Deconstruct)
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.bits.Deconstruct.Known.TYPE, (payload, ctx) -> {
			java.util.Set<net.minecraft.world.item.Item> known = new java.util.HashSet<>();
			for (net.minecraft.resources.Identifier id : payload.items()) {
				net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).ifPresent(known::add);
			}
			com.jaymospowers.bits.Deconstruct.clientKnown = known;
		});
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof CreativeModeInventoryScreen) {
				return;
			}
			if (screen != modeScreen) {
				on = false;
				modeScreen = screen;
			}
			if (screen instanceof InventoryScreen) {
				Pick pick = new Pick(container);
				pick.place();
				Screens.getWidgets(screen).add(pick);
				// the recipe book moves the inventory about: follow it every frame
				ScreenEvents.beforeExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> pick.place());
				ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> drawMode(container, graphics));
			}
			ScreenEvents.remove(screen).register(s -> {
				if (s == modeScreen) {
					on = false;
					modeScreen = null;
				}
				if (s == holdScreen) {
					holdScreen = null;
					holdSlot = flashSlot = null;
					holdButton = -1;
				}
			});
			ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> holdFrame(container, graphics));
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
				boolean modeClick = on && event.button() == InputConstants.MOUSE_BUTTON_LEFT;
				boolean ctrlClick = event.button() == InputConstants.MOUSE_BUTTON_RIGHT && event.hasControlDown();
				if (!modeClick && !ctrlClick || !ClientPlayNetworking.canSend(PullApart.Pull.TYPE) || !container.getMenu().getCarried().isEmpty()) {
					return true;
				}
				Slot slot = ((HoveredSlotAccessor)container).jaymospowers$hoveredSlot();
				if (!pullable(slot) || container.getMenu().slots.indexOf(slot) < 0) {
					return true;
				}
				// not pulled yet: held for HOLD_MS while the slot fills, so a stray click tears nothing
				holdScreen = container;
				holdSlot = slot;
				holdItem = slot.getItem().copy();
				holdButton = event.button();
				holdWhole = event.hasShiftDown();
				holdFrom = Util.getMillis();
				return false;
			});
			// the button that started a hold is the game's no more until it's let go (its release ends the hold early)
			ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> {
				if (holdButton < 0 || event.button() != holdButton) {
					return true;
				}
				holdButton = -1;
				holdSlot = null;
				return false;
			});
		});
	}

	/**
	 * Each frame while a click is held on something that comes apart: the slot fills with gold from the bottom up, and when
	 * full the pull goes to the server and the slot flashes. Moving off the slot, or the stack changing, lets it go.
	 */
	private static void holdFrame(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		ContainerScreenAccessor at = (ContainerScreenAccessor)screen;
		long now = Util.getMillis();
		if (flashSlot != null && screen == holdScreen) {
			float left = 1.0F - (now - flashFrom) / (float)FLASH_MS;
			if (left <= 0.0F) {
				flashSlot = null;
			} else {
				int x = at.jaymospowers$leftPos() + flashSlot.x, y = at.jaymospowers$topPos() + flashSlot.y;
				graphics.fill(x, y, x + 16, y + 16, (int)(left * 0xC0) << 24 | 0xFFFFFF);
			}
		}
		Slot slot = holdSlot;
		if (slot == null || screen != holdScreen) {
			return;
		}
		if (((HoveredSlotAccessor)screen).jaymospowers$hoveredSlot() != slot || !ItemStack.isSameItemSameComponents(slot.getItem(), holdItem)
			|| !screen.getMenu().getCarried().isEmpty()) {
			holdSlot = null;
			return;
		}
		float done = Math.min(1.0F, (now - holdFrom) / (float)HOLD_MS);
		int x = at.jaymospowers$leftPos() + slot.x, y = at.jaymospowers$topPos() + slot.y;
		int filled = Math.round(16 * done);
		graphics.fill(x, y + 16 - filled, x + 16, y + 16, 0x90 << 24 | UiStyle.GOLD & 0xFFFFFF);
		graphics.outline(x - 1, y - 1, 18, 18, UiStyle.GOLD);
		if (done < 1.0F) {
			return;
		}
		int number = screen.getMenu().slots.indexOf(slot);
		if (number >= 0 && ClientPlayNetworking.canSend(PullApart.Pull.TYPE)) {
			ClientPlayNetworking.send(new PullApart.Pull(screen.getMenu().containerId, number, holdWhole));
			flashSlot = slot;
			flashFrom = now;
		}
		// one pull a hold: keep holding and nothing more comes apart until the button is let go and pressed again
		holdSlot = null;
	}

	/** Whether the server will pull this slot's stack apart: one that comes apart, in a slot that isn't an output (a crafted wool is taken, not torn). */
	private static boolean pullable(@Nullable Slot slot) {
		return slot != null && (PullApart.of(slot.getItem()) != null || com.jaymospowers.bits.Deconstruct.can(slot.getItem(), true))
			&& slot.mayPlace(slot.getItem());
	}

	/** While the mode is on: gold outlines on what comes apart (the explanation is the pick's own, {@link Pick#extractContents}). */
	private static void drawMode(AbstractContainerScreen<?> screen, GuiGraphicsExtractor graphics) {
		if (!on || screen != modeScreen) {
			return;
		}
		ContainerScreenAccessor at = (ContainerScreenAccessor)screen;
		for (Slot slot : screen.getMenu().slots) {
			if (slot.isActive() && pullable(slot)) {
				graphics.outline(at.jaymospowers$leftPos() + slot.x - 1, at.jaymospowers$topPos() + slot.y - 1, 18, 18, UiStyle.GOLD);
			}
		}
	}

	/**
	 * The iron pick: a vanilla-grey square (the inventory keeps vanilla's look) smaller than a slot, with the pickaxe drawn
	 * at half size in it, its rim gold while on.
	 */
	static final class Pick extends AbstractButton {
		static final int SIZE = 10;
		/**
		 * Under the crafting result slot (154, 28 to 170, 44 from the inventory's corner), centred on it; the recipe book's
		 * button is further left (104 to 124) and lower (61 on).
		 */
		static final int RIGHT = 157, DOWN = 47;
		private static final int BORDER = 0xFF373737, FACE = 0xFF8B8B8B, FACE_HOVER = 0xFFC6C6C6;
		private static final ItemStack ICON = new ItemStack(Items.IRON_PICKAXE);

		private final AbstractContainerScreen<?> screen;
		private boolean shownOn;

		Pick(AbstractContainerScreen<?> screen) {
			super(0, 0, SIZE, SIZE, Component.translatable("button.jaymospowers.pull_apart"));
			this.screen = screen;
			tooltip();
		}

		static int x(ContainerScreenAccessor at) {
			return at.jaymospowers$leftPos() + RIGHT;
		}

		static int y(ContainerScreenAccessor at) {
			return at.jaymospowers$topPos() + DOWN;
		}

		void place() {
			ContainerScreenAccessor at = (ContainerScreenAccessor)this.screen;
			setPosition(x(at), y(at));
			if (this.shownOn != on) {
				tooltip();
			}
		}

		private void tooltip() {
			this.shownOn = on;
			setTooltip(UiStyle.tipOf(Component.translatable(on ? "button.jaymospowers.pull_apart.hover_on" : "button.jaymospowers.pull_apart.hover")));
		}

		@Override
		public void onPress(InputWithModifiers input) {
			on = !on;
			modeScreen = this.screen;
			if (on) {
				turnedOn = Util.getMillis();
			}
			tooltip();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
			int x = getX();
			int y = getY();
			boolean dark = DarkPanels.dark();
			int border = on ? UiStyle.GOLD : dark ? (isHoveredOrFocused() ? UiStyle.FRAME : UiStyle.WINDOW_EDGE) : BORDER;
			int face = dark
				? (isHoveredOrFocused() ? UiStyle.WINDOW_WELL_LIGHT : UiStyle.WINDOW_CANVAS)
				: (isHoveredOrFocused() ? FACE_HOVER : FACE);
			graphics.fill(x, y, x + SIZE, y + SIZE, border);
			graphics.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, face);
			graphics.pose().pushMatrix();
			graphics.pose().translate(x + 1, y + 1);
			graphics.pose().scale(0.5F, 0.5F);
			graphics.item(ICON, 0, 0);
			graphics.pose().popMatrix();
			// for a while after it's turned on, the explanation beside it (Andy: "use this shorter descp", the hover text).
			// Set here, as the widget draws, so it goes out with the screen's tooltips (set after the screen, it was lost)
			if (on && Util.getMillis() - turnedOn < EXPLAIN_MS && !isHovered() && com.jaymospowers.client.hud.TipCard.enabled()) {
				UiStyle.tip(graphics, Minecraft.getInstance().font, Component.translatable("button.jaymospowers.pull_apart.hover"),
					x + SIZE, y + SIZE + 4);
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput output) {
			defaultButtonNarrationText(output);
		}
	}
}
