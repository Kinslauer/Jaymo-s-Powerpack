package com.jaymospowers.client;

import com.jaymospowers.client.power.zfighter.ZFighterScouterModesClient;
import com.jaymospowers.power.zfighter.ZFighterForensics;
import com.jaymospowers.power.zfighter.ZFighterScouter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The ] wheel's Scouter Mode sub-wheel: switch between Standard readout, Detective Mode (tactical dark sight +
 * threat-coded outlines + target readout) and Forensic Mode (footprints, blood traces, crime scenes and dropped
 * evidence). Clicking a slot picks it right away; a tap of ] toggles whichever mode was used last.
 */
final class ScouterModeWheelScreen extends Screen {
	private static final int[] MODES = {ZFighterForensics.OFF, ZFighterForensics.DETECTIVE, ZFighterForensics.FORENSIC};
	private static final String[] KEYS = {"standard", "detective", "forensic"};
	/** Top = Standard, Right = Detective, Left = Forensic. */
	private static final double[] AT = {-90.0, 30.0, 150.0};
	private static final int[] COLOURS = {0xFF7CFFB0, ZFighterScouterModesClient.DETECTIVE_ACCENT, ZFighterScouterModesClient.FORENSIC_ACCENT};

	private static final int RADIUS = 62;
	private static final int TILE = 28;
	private static final int DEAD_ZONE = 20;
	private static final int INFO_W = 240;
	private static final int INFO_H = 30;

	private int selected = -1;

	private ScouterModeWheelScreen() {
		super(Component.translatable("screen.jaymospowers.scouter_mode"));
	}

	static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null && ZFighterScouter.wearing(minecraft.player)) {
			minecraft.gui.setScreen(new ScouterModeWheelScreen());
		}
	}

	private static Item icon(int index) {
		return switch (index) {
			case 1 -> Items.ENDER_EYE;
			case 2 -> Items.SPYGLASS;
			default -> ZFighterScouter.SCOUTER != null ? ZFighterScouter.SCOUTER : Items.GLASS_PANE;
		};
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
		if (player == null || !player.isAlive() || !ZFighterScouter.wearing(player)) {
			onClose();
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && com.jaymospowers.client.ActionWheelScreen.stepBack("scouter")) {
			// (Andy, 2026-12-11) opened from the ] wheel: a right click steps back out to it
			onClose();
			return true;
		}
		LocalPlayer player = minecraft.player;
		int pick = selected;
		// (Andy, 2026-12-17: "When selecting anything from the ] wheel, it should tell you what is selected, then your next
		// press of ] or control activates it") readied, not switched: the next press of ] or the Wheel pick key switches to it,
		// and the one after back to Standard
		boolean readied = player != null && pick >= 0 && pick < MODES.length && WheelRepeat.arm("scouter",
			Component.translatable("screen.jaymospowers.scouter_mode." + KEYS[pick]), () -> flip(MODES[pick]), true);
		onClose();
		if (!readied && player != null && pick >= 0 && pick < MODES.length) {
			ZFighterScouterModesClient.setMode(player, MODES[pick]);
		}
		return true;
	}

	/** A readied mode made by ] or the Wheel pick key: on, or back to Standard if it's on already. */
	private static void flip(int mode) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null) {
			ZFighterScouterModesClient.setMode(player, mode == ZFighterScouterModesClient.mode() ? ZFighterForensics.OFF : mode);
		}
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

		int accent = selected >= 0 ? COLOURS[selected] : ZFighterScouterModesClient.DETECTIVE_ACCENT;
		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), accent);
		}
		int activeMode = ZFighterScouterModesClient.mode();
		for (int i = 0; i < AT.length; i++) {
			double t = Math.toRadians(AT[i]);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			boolean on = MODES[i] == activeMode;
			int col = COLOURS[i];
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? col : on ? (col & 0x00FFFFFF) | 0xB0000000 : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(i)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, col);
			}
		}

		Component name = selected < 0 ? title : Component.translatable("screen.jaymospowers.scouter_mode." + KEYS[selected]);
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 28, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 6, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, accent);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, accent);
		String descKey = selected < 0 ? "hint" : KEYS[selected] + ".desc";
		UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.scouter_mode." + descKey), ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
	}
}
