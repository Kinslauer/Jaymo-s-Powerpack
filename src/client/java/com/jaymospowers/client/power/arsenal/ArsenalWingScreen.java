package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalWing;
import com.mojang.blaze3d.platform.InputConstants;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Attendant Blades' order wheel (the wing's key held with the blades out, like the places menu): the three
 * formations, Whirl, the mark that spares what you look at, taking a blade into your hand, sending them home, Blade
 * Storm, Closing Ring and stepping to a blade. Let
 * go of the key over a slice (or click) and the order goes ({@link ArsenalWing.Order}); the middle cancels. It doesn't
 * pause.
 */
public final class ArsenalWingScreen extends Screen implements com.jaymospowers.client.WheelMode.Wheel {
	private static final int RADIUS = 60;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 22;
	private static final int ACCENT = 0xFFB38CFF;
	private static final int INFO_W = 230;
	private static final int INFO_H = 30;
	private static final Item[] ICONS = {Items.FEATHER, Items.ENDER_EYE, Items.SHIELD, Items.WIND_CHARGE, Items.POPPY, Items.IRON_SWORD, Items.BARRIER, Items.TRIDENT, Items.IRON_BARS, Items.ENDER_PEARL};

	private final KeyMapping key;
	private int selected = -1;
	private boolean chosen;
	/** The ] wheel slot that opened this ({@link com.jaymospowers.client.WheelMenu}): it then picks on a click. Null when its own key did. */
	private final @org.jspecify.annotations.Nullable String fromWheel = com.jaymospowers.client.WheelMenu.claim();

	ArsenalWingScreen(KeyMapping key) {
		super(Component.translatable("screen.jaymospowers.arsenal_wing"));
		this.key = key;
	}

	/** Whether the ] wheel's Utility ring offers this wheel: an Arsenal with the Attendant Blades out. */
	public static boolean available(net.minecraft.client.player.LocalPlayer player) {
		return Powers.has(player, ArsenalPower.INSTANCE) && player.getAttached(ArsenalWing.WING) != null;
	}

	/** Opened from the ] wheel ({@link com.jaymospowers.client.WheelMenu}): it waits for a click. */
	public static void openFromWheel() {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		net.minecraft.client.player.LocalPlayer player = minecraft.player;
		if (minecraft.gui.screen() == null && player != null && available(player)) {
			KeyMapping guard = com.jaymospowers.client.combat.GuardKeyClient.key();
			minecraft.gui.setScreen(new ArsenalWingScreen(guard != null ? guard : minecraft.options.keyShift));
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
		return fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(key);
	}

	@Override
	public void tick() {
		// let go of the key: the picked order goes (polled, in case the release went elsewhere)
		InputConstants.Key bound = fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(key);
		if (bound != null && com.jaymospowers.client.WheelMode.letGo(bound)) {
			choose();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || !Powers.has(player, ArsenalPower.INSTANCE) || player.getAttached(ArsenalWing.WING) == null) {
			onClose();
		}
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (fromWheel == null && key.matches(event)) {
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
		if (selected >= 0 && ClientPlayNetworking.canSend(ArsenalWing.Order.TYPE)) {
			ClientPlayNetworking.send(new ArsenalWing.Order(selected));
		}
		onClose();
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		ArsenalWing.Wing wing = player == null ? null : player.getAttached(ArsenalWing.WING);
		if (wing == null) {
			return;
		}
		int n = ArsenalWing.ORDERS;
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
			selected = Math.floorMod((int) Math.round(angle / slice), n);
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + selected * 0.04F, false);
		}
		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), ACCENT);
		}
		for (int i = 0; i < n; i++) {
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int) Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int) Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			// the formation the blades are in now is marked
			boolean current = i < ArsenalWing.SHAPES && i == wing.shape();
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked || current ? ACCENT : i == ArsenalWing.ORDER_HOME ? 0x80FF7070 : 0x60FFFFFF);
			graphics.item(new ItemStack(ICONS[i]), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		if (selected < 0) {
			UiStyle.line(graphics, font, title, ix + 8, iy + 6, INFO_W - 16, ACCENT);
			UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.arsenal_wing.hint"), ix + 8, iy + 17, INFO_W - 16, UiStyle.HINT);
		} else {
			UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.arsenal_wing." + selected), ix + 8, iy + 6, INFO_W - 16, ACCENT);
			UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.arsenal_wing." + selected + ".hint"), ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
		}
	}
}
