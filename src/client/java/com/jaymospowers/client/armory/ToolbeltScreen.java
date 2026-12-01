package com.jaymospowers.client.armory;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.Toolbelt;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.compat.ToolBeltCompat;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * The toolbelt menu (the server side is {@link Toolbelt}). Caps Lock, tapped: a ring of bare hands and every belt slot,
 * clockwise from the top: everyone's two base slots, then a worn belt's. Point at one and let go (or click): a slot's
 * thing comes to hand (a shield to the off hand) and what's held goes in its place; an empty slot takes what's held; bare
 * hands put what's held away. A weapon, a shield or bare hands picked puts Combo Clash's combat mode on
 * ({@link ComboClashClient#enter}). It stays open until a click, the key again (on what's pointed at), or Escape, and
 * doesn't pause.
 * <p>Caps Lock held is Jaymo's Kingdoms' slow pace, so only a tap ({@link #TAP_TICKS}) opens the menu: holding it to walk
 * slowly never does. Caps Lock was the Traveler Tool Belt's own menu key; that comes off it once per install
 * ({@code KeyConflicts}), as this menu shows the worn belt's slots too.
 */
public final class ToolbeltScreen extends Screen {
	private static final int TILE = 28;
	private static final int DEAD_ZONE = 22;
	private static final int ACCENT = UiStyle.ACCENT;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;
	/** A press let go within this many ticks is a tap, which opens the menu; longer is a hold (the slow pace). */
	private static final int TAP_TICKS = 5;

	private static KeyMapping key;
	/** How long the key has been down (ticks), -1 when it isn't. */
	private static int downTicks = -1;

	/** Index 0 bare hands, then the belt's slots ({@link Toolbelt#all}): copies taken as it opened. */
	private List<ItemStack> slots = List.of();
	private int selected = -1;
	private boolean chosen;

	private ToolbeltScreen() {
		super(Component.translatable("screen.jaymospowers.toolbelt"));
	}

	/** Called once from {@code JaymosPowersClient}: the menu's key, Caps Lock. */
	public static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.toolbelt", InputConstants.KEY_CAPSLOCK, JaymosPowersClient.CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (key.consumeClick()) {
				if (minecraft.gui.screen() == null) {
					downTicks = 0;
				}
			}
			if (downTicks < 0) {
				return;
			}
			if (key.isDown() && minecraft.gui.screen() == null) {
				downTicks++;
				return;
			}
			boolean tap = downTicks < TAP_TICKS;
			downTicks = -1;
			LocalPlayer player = minecraft.player;
			if (tap && player != null && minecraft.gui.screen() == null && !player.isSpectator() && player.isAlive()
				&& ClientPlayNetworking.canSend(Toolbelt.Pick.TYPE)) {
				minecraft.gui.setScreen(new ToolbeltScreen());
			}
		});
	}

	/** Whether picking {@code stack} is picking a fight: bare hands (empty), a weapon or a shield; not a tool. */
	public static boolean fighting(ItemStack stack) {
		BodyWeapons.Kind kind = BodyWeapons.kind(stack);
		return stack.isEmpty() || kind != null && kind != BodyWeapons.Kind.TOOL;
	}

	@Override
	protected void init() {
		LocalPlayer player = minecraft.player;
		slots = player == null ? List.of() : Toolbelt.all(player).stream().map(ItemStack::copy).toList();
	}

	private int tiles() {
		return 1 + slots.size();
	}

	/** Tile {@code i}'s thing: empty for bare hands (tile 0) and an empty slot. */
	private ItemStack stack(int i) {
		return i <= 0 || i > slots.size() ? ItemStack.EMPTY : slots.get(i - 1);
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
		if (player == null || !player.isAlive() || player.isSpectator()) {
			onClose();
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (key.matches(event)) {
			choose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		choose();
		return true;
	}

	private void choose() {
		if (chosen) {
			return;
		}
		chosen = true;
		LocalPlayer player = minecraft.player;
		if (player != null && selected >= 0) {
			ItemStack stack = stack(selected);
			boolean hands = selected == 0;
			boolean acts = hands ? !player.getMainHandItem().isEmpty() || BodyWeapons.kind(player.getOffhandItem()) != null
				: !stack.isEmpty() || storable(player, selected) != null;
			if (acts) {
				ClientPlayNetworking.send(new Toolbelt.Pick(hands ? Toolbelt.HANDS : selected - 1));
			}
			if ((hands || !stack.isEmpty()) && fighting(stack)) {
				ComboClashClient.enter();
			}
		}
		onClose();
	}

	/** What picking the empty slot {@code tile} would put in it (the main hand's, else an off-hand shield), or null when nothing fits. */
	private ItemStack storable(LocalPlayer player, int tile) {
		ItemStack held = !player.getMainHandItem().isEmpty() ? player.getMainHandItem()
			: Toolbelt.offHand(player.getOffhandItem()) ? player.getOffhandItem() : ItemStack.EMPTY;
		if (held.isEmpty()) {
			return null;
		}
		boolean base = tile - 1 < Toolbelt.BASE;
		return (base ? Toolbelt.fits(held) : ToolBeltCompat.holds(held) && !com.jaymospowers.baubles.Baubles.hipItem(held)) ? held : null;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int count = tiles();
		int radius = Math.max(52, count * (TILE + 8) / 6);
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		double step = 360.0 / count;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = Math.floorMod((int)Math.round(angle / step), count);
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + selected * 0.04F, false);
		}

		int outer = radius + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, radius, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, radius, TILE, Math.atan2(dy, dx), ACCENT);
		}
		for (int i = 0; i < count; i++) {
			double t = Math.toRadians(i * step - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * radius) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * radius) - TILE / 2;
			boolean picked = i == selected;
			ItemStack stack = stack(i);
			boolean worn = i - 1 >= Toolbelt.BASE;
			int rim = picked ? ACCENT : i == 0 ? 0x60FFFFFF : stack.isEmpty() ? UiStyle.ROW_ALT : worn ? 0x60FFD27F : 0x60FFFFFF;
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, rim);
			if (i == 0) {
				UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.toolbelt.hands_short"), x + TILE / 2, y + TILE / 2 - 4,
					TILE - 2, UiStyle.DIM);
			} else if (!stack.isEmpty()) {
				graphics.item(stack, x + (TILE - 16) / 2, y + (TILE - 16) / 2);
				graphics.itemDecorations(font, stack, x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			}
		}

		// the middle: what's pointed at
		int room = 2 * UiStyle.wheelInner(radius, TILE) - 8;
		ItemStack stack = selected < 0 ? ItemStack.EMPTY : stack(selected);
		Component name = selected < 0 ? title : selected == 0 ? Component.translatable("screen.jaymospowers.toolbelt.hands")
			: stack.isEmpty() ? Component.translatable("screen.jaymospowers.toolbelt.empty") : stack.getHoverName();
		UiStyle.lineCentred(graphics, font, name, cx, cy - 4, room, selected < 0 ? UiStyle.HINT : UiStyle.TEXT);

		// under the ring: what the pick does
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, ACCENT);
		UiStyle.line(graphics, font, status(player), ix + 8, iy + 17, INFO_W - 16, selected >= 0 ? UiStyle.DIM : UiStyle.HINT);
	}

	private Component status(LocalPlayer player) {
		if (selected < 0) {
			return Component.translatable("screen.jaymospowers.toolbelt.hint");
		}
		if (selected == 0) {
			boolean free = player.getMainHandItem().isEmpty() && BodyWeapons.kind(player.getOffhandItem()) == null;
			return Component.translatable(free ? "screen.jaymospowers.toolbelt.hands_free" : "screen.jaymospowers.toolbelt.put_away");
		}
		ItemStack stack = stack(selected);
		boolean worn = selected - 1 >= Toolbelt.BASE;
		String where = worn ? ".worn" : "";
		if (stack.isEmpty()) {
			ItemStack held = storable(player, selected);
			if (held != null) {
				return Component.translatable("screen.jaymospowers.toolbelt.stow", held.getHoverName());
			}
			return Component.translatable(player.getMainHandItem().isEmpty() ? "screen.jaymospowers.toolbelt.empty_slot" + where
				: "screen.jaymospowers.toolbelt.no_fit");
		}
		return Component.translatable(Toolbelt.offHand(stack) ? "screen.jaymospowers.toolbelt.draw_off_hand" : "screen.jaymospowers.toolbelt.draw");
	}
}
