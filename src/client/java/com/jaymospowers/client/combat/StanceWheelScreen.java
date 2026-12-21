package com.jaymospowers.client.combat;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.combat.StringStances;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The ] wheel's Stances wheel (Andy, 2026-12-12: "a new stance skill on the wheel that you save strings to, and you can
 * swap between saved stances as move loadouts"; {@link StringStances}). Four places round the ring: click a saved one to
 * fight in its strings, an empty one to save your strings there, and Shift+click a saved one to save over it. A right
 * click steps back out to the ] wheel. A tap of ] with Stances picked last goes on to the next saved stance
 * ({@link #next}), so a fight needs no wheel at all.
 */
public final class StanceWheelScreen extends Screen {
	/** Top, right, bottom, left. */
	private static final double[] AT = {-90.0, 0.0, 90.0, 180.0};
	/** Each place's colour: gold, red, sky blue, green. */
	private static final int[] COLOURS = {0xFFD8A040, 0xFFD86A4A, 0xFF6CB8E8, 0xFF7CC46A};
	private static final int RADIUS = 62;
	private static final int TILE = 28;
	private static final int DEAD_ZONE = 20;
	private static final int INFO_W = 240;
	private static final int INFO_H = 41;

	private int selected = -1;

	private StanceWheelScreen() {
		super(Component.translatable("screen.jaymospowers.stance_wheel"));
	}

	/** Opens the wheel, if nothing else is open. */
	public static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null) {
			minecraft.gui.setScreen(new StanceWheelScreen());
		}
	}

	/** A tap of ]: the next saved stance after the one worn; with none saved yet, the wheel opens to save one. */
	public static void next(Player player) {
		int place = StringStances.next(player);
		if (place == StringStances.NONE) {
			Minecraft.getInstance().schedule(StanceWheelScreen::open);
			return;
		}
		send(StringStances.WEAR, place);
	}

	/** Into the saved stance at {@code place} (0 to 3), as a click on it here does: from the skill bar ({@code BarKeysClient}). */
	public static void wear(int place) {
		send(StringStances.WEAR, place);
	}

	private static void send(int action, int place) {
		if (ClientPlayNetworking.canSend(StringStances.Use.TYPE)) {
			ClientPlayNetworking.send(new StringStances.Use(action, place));
		}
	}

	private static ItemStack icon(Player player, int place) {
		return new ItemStack(StringStances.stance(player, place) == null ? Items.BOOK : place == StringStances.worn(player) ? Items.ENCHANTED_BOOK
			: Items.WRITABLE_BOOK);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// no blur: the fight stays in view
	}

	@Override
	public void tick() {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive()) {
			onClose();
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
			// opened from the ] wheel: a right click steps back out to it
			com.jaymospowers.client.ActionWheelScreen.stepBack("stances");
			onClose();
			return true;
		}
		LocalPlayer player = minecraft.player;
		int pick = selected;
		boolean over = minecraft.hasShiftDown();
		onClose();
		if (player != null && pick >= 0 && pick < StringStances.MAX) {
			boolean saved = StringStances.stance(player, pick) != null;
			send(!saved || over ? StringStances.SAVE : StringStances.WEAR, pick);
		}
		return true;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx));
			int best = -1;
			double gap = Double.MAX_VALUE;
			for (int i = 0; i < AT.length; i++) {
				double d = Math.abs(Math.IEEEremainder(angle - AT[i], 360.0));
				if (d < gap) {
					gap = d;
					best = i;
				}
			}
			selected = best;
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), com.jaymospowers.core.RetroSounds.WHEEL_TICK, SoundSource.PLAYERS,
				0.15F, 1.0F + selected * 0.08F, false);
		}

		int worn = StringStances.worn(player);
		int accent = selected >= 0 ? COLOURS[selected] : COLOURS[0];
		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), accent);
		}
		for (int i = 0; i < AT.length; i++) {
			double t = Math.toRadians(AT[i]);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			boolean on = i == worn;
			int col = COLOURS[i];
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? col : on ? (col & 0x00FFFFFF) | 0xB0000000 : 0x60FFFFFF);
			graphics.item(icon(player, i), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, col);
			}
		}

		Component name = selected < 0 ? title : Component.translatable("screen.jaymospowers.stance_wheel.slot", selected + 1);
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 28, UiStyle.TEXT);
		}
		Component what;
		if (selected < 0) {
			what = Component.translatable("screen.jaymospowers.stance_wheel.hint");
		} else if (StringStances.stance(player, selected) == null) {
			what = Component.translatable("screen.jaymospowers.stance_wheel.empty");
		} else {
			what = Component.translatable(selected == worn ? "screen.jaymospowers.stance_wheel.worn" : "screen.jaymospowers.stance_wheel.saved",
				StringStances.strings(player, selected));
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 6, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, accent);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, accent);
		UiStyle.wrapped(graphics, font, what, ix + 8, iy + 17, INFO_W - 16, 2, UiStyle.LINE, UiStyle.DIM, false);
	}
}
