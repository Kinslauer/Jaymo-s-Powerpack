package com.jaymospowers.client.power.web;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.power.web.WebWheel;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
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
 * The V wheel ({@link WebWheel}): Sneak + hold V, point the mouse at a move and let go (or click) to load it on V. Laid
 * out like the Z Fighter's technique wheel, clockwise from the top; a lit strip under what's on V now. It doesn't pause,
 * and the world stays in view.
 */
public final class WebWheelScreen extends Screen implements com.jaymospowers.client.WheelMode.Wheel {
	private static final int RADIUS = 62;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int ACCENT = 0xFFE0303A;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;

	private int selected = -1;
	private boolean chosen;
	/** The ] wheel slot that opened this ({@link com.jaymospowers.client.WheelMenu}): it then picks on a click. Null when its own key did. */
	private final @org.jspecify.annotations.Nullable String fromWheel = com.jaymospowers.client.WheelMenu.claim();

	private WebWheelScreen() {
		super(Component.translatable("screen.jaymospowers.web_wheel"));
	}

	/** Sneak + V down: the wheel, if there's anything on it yet. */
	static void open(LocalPlayer player) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && Powers.has(player, WebPower.INSTANCE) && !WebWheel.available(player).isEmpty()) {
			minecraft.gui.setScreen(new WebWheelScreen());
		}
	}

	/** Each move's icon, on the wheel and on the HUD's V chip. */
	static Item icon(int move) {
		return switch (move) {
			case WebWheel.SNATCH -> Items.TRIPWIRE_HOOK;
			case WebWheel.SNARE -> Items.COBWEB;
			case WebWheel.DRESS -> Items.PAPER;
			case WebWheel.WEBLINE -> Items.SCAFFOLDING;
			case WebWheel.PELLETS -> Items.STRING;
			case WebWheel.BLAST -> Items.SNOWBALL;
			case WebWheel.BOMB -> Items.SLIME_BALL;
			case WebWheel.MASS -> Items.INK_SAC;
			default -> Items.COBWEB;
		};
	}

	private static KeyMapping vKey() {
		return JaymosPowersClient.keyMapping(PowerKey.ABILITY_3);
	}

	/** Whether the ] wheel's Utility ring offers this wheel: a web slinger with a move to load on V. */
	public static boolean available(LocalPlayer player) {
		return Powers.has(player, WebPower.INSTANCE) && !WebWheel.available(player).isEmpty();
	}

	/** Opened from the ] wheel ({@link com.jaymospowers.client.WheelMenu}): it waits for a click. */
	public static void openFromWheel() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			open(player);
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
		return fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(vKey());
	}

	@Override
	public void tick() {
		// let go of V: take what's picked (polled, in case the release went elsewhere)
		InputConstants.Key bound = fromWheel != null ? null : KeyMappingHelper.getBoundKeyOf(vKey());
		if (bound != null && com.jaymospowers.client.WheelMode.letGo(bound)) {
			choose();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || !Powers.has(player, WebPower.INSTANCE)) {
			onClose();
		}
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (fromWheel == null && vKey().matches(event)) {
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
		LocalPlayer player = minecraft.player;
		if (player != null) {
			List<Integer> moves = WebWheel.available(player);
			if (selected >= 0 && selected < moves.size() && moves.get(selected) != WebWheel.current(player)) {
				ClientPlayNetworking.send(new WebWheel.Pick(moves.get(selected)));
				player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS,
					0.3F, 1.8F, false);
			}
		}
		onClose();
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<Integer> moves = WebWheel.available(player);
		int count = moves.size();
		if (count == 0) {
			return;
		}
		int slice = 360 / count;
		int loaded = WebWheel.current(player);
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = Math.floorMod((int)Math.round(angle / slice), count);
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
		for (int i = 0; i < count; i++) {
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			int move = moves.get(i);
			boolean picked = i == selected;
			boolean on = move == loaded;
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? ACCENT : on ? 0xA0E0303A : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(move)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, ACCENT);
			}
		}

		// the middle: the pick's name; under the ring, what it does
		int move = selected >= 0 ? moves.get(selected) : loaded;
		Component name = move >= 0 ? Component.translatable("screen.jaymospowers.web_wheel." + WebWheel.IDS[move]) : title;
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 20, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, ACCENT);
		Component status = move < 0 ? Component.translatable("screen.jaymospowers.web_wheel.hint")
			: Component.translatable("screen.jaymospowers.web_wheel." + WebWheel.IDS[move] + ".desc");
		UiStyle.line(graphics, font, status, ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
	}
}
