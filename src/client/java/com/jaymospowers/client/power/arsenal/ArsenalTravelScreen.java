package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.arsenal.ArsenalEmber;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.arsenal.ArsenalPlaces;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalSurface;
import com.jaymospowers.power.arsenal.ArsenalTravel;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Arsenal's Hold Z Travel wheel: tap Z for the Pocket Dimension (Sneak + Z still flips Emberborn Nether rifts), hold Z
 * to open a radial with Pocket Dimension, Places (Standing Portals), Mark here, Surface, and (for escaped Emberborn)
 * the Nether / Pocket rift flip. Void Arsenal's Footwork Z (Vanish) passes straight through without delay.
 */
public final class ArsenalTravelScreen extends Screen implements com.jaymospowers.client.WheelMode.Wheel {
	/** Held this long (ticks), Z opens the Travel wheel instead of tapping Pocket Dimension. */
	static final int HOLD_TICKS = 6;
	private static final int RADIUS = 62;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int ACCENT = 0xFFB38CFF;
	private static final int EMBER_ACCENT = 0xFFFFA040;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;

	private static final int SLOT_POCKET = 0;
	private static final int SLOT_PLACES = 1;
	private static final int SLOT_MARK = 2;
	private static final int SLOT_SURFACE = 3;
	private static final int SLOT_EMBER = 4;
	/** A door to another world with bare hands, once learned ({@link WorldDoors#learned}). */
	private static final int SLOT_WORLDS = 5;

	/** Z's state: ticks held so far (-1: not being held), a press let straight through, the wheel's key still down. */
	private static int held = -1;
	private static boolean passing, waitRelease;

	private final List<Integer> slots;
	private int selected = -1;
	private boolean chosen;
	/** The ] wheel slot that opened this ({@link com.jaymospowers.client.WheelMenu}): it then picks on a click. Null when its own key did. */
	private final @org.jspecify.annotations.Nullable String fromWheel = com.jaymospowers.client.WheelMenu.claim();

	private ArsenalTravelScreen(List<Integer> slots) {
		super(Component.translatable("screen.jaymospowers.arsenal_travel"));
		this.slots = slots;
	}

	/**
	 * Called each tick from {@code JaymosPowersClient} with Z's raw state and whether keys are blocked; returns whether
	 * Z counts as down for the power. Tap Z goes through as Pocket Dimension; hold Z opens the Travel wheel. Sneak + Z
	 * (Emberborn flip), Void Arsenal Footwork Z (Vanish), locked mode, and other powers pass straight through.
	 */
	public static boolean filter(Minecraft minecraft, LocalPlayer player, boolean raw, boolean blocked) {
		boolean down = raw && !blocked;
		if (passing) {
			passing = down;
			return down;
		}
		if (waitRelease) {
			waitRelease = raw;
			return false;
		}
		if (held < 0) {
			if (!down) {
				return false;
			}
			boolean voidFootwork = Fate.isCorrupted(player) && !Mastery.starterOnly(player)
				&& ArsenalLeaning.in(player, ArsenalLeaning.FOOTWORK);
			if (!Powers.has(player, ArsenalPower.INSTANCE) || !ArsenalPower.INSTANCE.slotUnlocked(player, "mode")
				|| player.isShiftKeyDown() || voidFootwork) {
				passing = true;
				return true;
			}
			held = 0;
			return false;
		}
		if (down) {
			if (++held >= HOLD_TICKS) {
				held = -1;
				waitRelease = true;
				List<Integer> list = buildSlots(player);
				if (!list.isEmpty()) {
					minecraft.gui.setScreen(new ArsenalTravelScreen(list));
				}
			}
			return false;
		}
		held = -1;
		if (!blocked) {
			JaymosPowersClient.tap(JaymosPowersClient.TAP_MODE);
		}
		return false;
	}

	private static List<Integer> buildSlots(LocalPlayer player) {
		List<Integer> list = new ArrayList<>();
		list.add(SLOT_POCKET);
		if (ArsenalPlaces.unlocked(player)) {
			list.add(SLOT_PLACES);
			list.add(SLOT_MARK);
		}
		if (ArsenalSurface.unlocked(player)) {
			list.add(SLOT_SURFACE);
		}
		if (ArsenalEmber.emberborn(player) && ArsenalEmber.escaped(player)) {
			list.add(SLOT_EMBER);
		}
		if (WorldDoors.learned(player)) {
			list.add(SLOT_WORLDS);
		}
		return list;
	}

	private static Item icon(int slot) {
		return switch (slot) {
			case SLOT_POCKET -> Items.ENDER_CHEST;
			case SLOT_PLACES -> Items.ENDER_EYE;
			case SLOT_MARK -> Items.LODESTONE;
			case SLOT_SURFACE -> Items.FEATHER;
			case SLOT_EMBER -> Items.BLAZE_POWDER;
			case SLOT_WORLDS -> com.jaymospowers.power.zfighter.others.DoorThings.LATCHLIGHT;
			default -> Items.ENDER_PEARL;
		};
	}

	private static String keyName(int slot, LocalPlayer player) {
		return switch (slot) {
			case SLOT_POCKET -> ArsenalEmber.emberborn(player) && ArsenalEmber.escaped(player) && ArsenalEmber.netherMode(player)
				? "pocket_nether" : "pocket";
			case SLOT_PLACES -> "places";
			case SLOT_MARK -> "mark";
			case SLOT_SURFACE -> "surface";
			case SLOT_EMBER -> ArsenalEmber.netherMode(player) ? "ember_pocket" : "ember_nether";
			case SLOT_WORLDS -> "worlds";
			default -> "pocket";
		};
	}

	/** Whether the ] wheel's Utility ring offers this wheel: an Arsenal with Power Mode (Z) unlocked. */
	public static boolean available(LocalPlayer player) {
		return Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPower.INSTANCE.slotUnlocked(player, "mode");
	}

	/** Opened from the ] wheel ({@link com.jaymospowers.client.WheelMenu}): it waits for a click. */
	public static void openFromWheel() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (minecraft.gui.screen() == null && player != null && available(player)) {
			List<Integer> list = buildSlots(player);
			if (!list.isEmpty()) {
				minecraft.gui.setScreen(new ArsenalTravelScreen(list));
			}
		}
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
	public InputConstants.@org.jspecify.annotations.Nullable Key wheelKey() {
		return fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(JaymosPowersClient.modeKey());
	}

	@Override
	public void tick() {
		// let go of Z: take what's picked (polled, in case the release went elsewhere)
		InputConstants.Key bound = fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(JaymosPowersClient.modeKey());
		if (bound != null && com.jaymospowers.client.WheelMode.letGo(bound)) {
			choose();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || !Powers.has(player, ArsenalPower.INSTANCE)) {
			onClose();
		}
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (fromWheel == null && JaymosPowersClient.modeKey().matches(event)) {
			choose();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (com.jaymospowers.client.WheelMenu.back(fromWheel, event)) {
			// opened from the ] wheel: a right click steps back out to it
			chosen = true;
			onClose();
			return true;
		}
		choose();
		return true;
	}

	private void choose() {
		if (chosen) {
			return;
		}
		chosen = true;
		int pick = selected >= 0 && selected < slots.size() ? slots.get(selected) : -1;
		onClose();
		LocalPlayer player = minecraft.player;
		if (player == null || pick < 0) {
			return;
		}
		switch (pick) {
			case SLOT_POCKET -> send(ArsenalTravel.POCKET);
			case SLOT_PLACES -> Minecraft.getInstance().schedule(ArsenalPlacesScreen::open);
			case SLOT_MARK -> send(ArsenalTravel.MARK);
			case SLOT_SURFACE -> send(ArsenalTravel.SURFACE);
			case SLOT_EMBER -> send(ArsenalTravel.EMBER_FLIP);
			case SLOT_WORLDS -> {
				if (ClientPlayNetworking.canSend(WorldDoors.Pick.TYPE)) {
					ClientPlayNetworking.send(new WorldDoors.Pick(WorldDoors.HANDS, ""));
				}
			}
			default -> {
			}
		}
	}

	private static void send(int action) {
		if (ClientPlayNetworking.canSend(ArsenalTravel.Action.TYPE)) {
			ClientPlayNetworking.send(new ArsenalTravel.Action(action));
		}
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int n = slots.size();
		double slice = 360.0 / n;
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = Math.floorMod((int)Math.round(angle / slice), n);
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + selected * 0.04F, false);
		}

		int accent = selected >= 0 && slots.get(selected) == SLOT_EMBER ? EMBER_ACCENT : ACCENT;
		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), accent);
		}

		for (int i = 0; i < n; i++) {
			int slot = slots.get(i);
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			boolean emberOn = slot == SLOT_EMBER && ArsenalEmber.netherMode(player);
			int col = slot == SLOT_EMBER ? EMBER_ACCENT : ACCENT;
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? col : emberOn ? 0xA0FFA040 : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(slot)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (emberOn) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, EMBER_ACCENT);
			}
		}

		String key = selected >= 0 ? keyName(slots.get(selected), player) : null;
		Component name = key == null ? title : Component.translatable("screen.jaymospowers.arsenal_travel." + key);
		if (key != null) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 24, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, accent);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, accent);
		Component desc = Component.translatable("screen.jaymospowers.arsenal_travel." + (key == null ? "hint" : key + ".desc"));
		UiStyle.line(graphics, font, desc, ix + 8, iy + 17, INFO_W - 16, key == null ? UiStyle.HINT : UiStyle.DIM);
	}
}
