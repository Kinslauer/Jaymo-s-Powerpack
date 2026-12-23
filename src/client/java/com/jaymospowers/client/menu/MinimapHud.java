package com.jaymospowers.client.menu;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.implant.ImplantKind;
import com.jaymospowers.implant.Implants;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/**
 * A small map in the top-left corner (Andy, 2026-12-14, with Xaero's Minimap out of the pack: "Can it be enabled for
 * creative and tech users after implants?", then "Yes, eyepiece"): only in creative mode, or with the brass eyepiece
 * fitted ({@link ImplantKind#EYEPIECE}). North up, you in the middle, the Map page's waypoints on it ({@link MapScreen}),
 * held to its edge when they're further off. It's the first row of the top-left rail ({@link HudZones#RAIL}), so the
 * badges stack under it. Kingdoms' Cast Out road hides it ({@link MenuTabs#mapBlank}). Not drawn with Ember's Atlas,
 * whose own minimap keeps the same rule ({@code compat.EmbersAtlasRules}).
 */
public final class MinimapHud {
	/** The rail row: over the power badge (row 10) and everything under it. */
	public static final int ROW = 0;
	/** Its size on screen (gui px), one drawn cell (px) and the blocks a cell covers. */
	static final int SIZE = 64, CELL = 2, SCALE = 2;
	/** How often the land is sampled again (ticks), and how far you move before it is (blocks). */
	static final int REDRAW_TICKS = 20, REDRAW_MOVE = 4;

	private static int[] cells;
	/** The waypoints, read again with the land. */
	private static List<MapScreen.Pin> pins = List.of();
	private static int drawnX, drawnZ;
	private static long drawnAt = Long.MIN_VALUE;
	private static ClientLevel drawnIn;

	private MinimapHud() {
	}

	/** From {@code JaymosPowersClient}. */
	public static void init() {
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("embersatlas")) {
			// (Andy, 2026-12-23) Ember's Atlas's minimap takes over, under the same rule (compat.EmbersAtlasRules)
			return;
		}
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("minimap"), MinimapHud::draw);
	}

	/** Whether {@code player} gets the minimap: creative mode, or the brass eyepiece. */
	static boolean shown(LocalPlayer player) {
		return player.isCreative() || Implants.has(player, ImplantKind.EYEPIECE);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !(player.level() instanceof ClientLevel level) || !shown(player)
			|| MenuTabs.mapBlank() != null) {
			cells = null;
			return;
		}
		int[] at = HudZones.place(HudZones.RAIL, "jaymospowers:minimap", ROW, SIZE + 2, SIZE + 2);
		if (at == null) {
			return;
		}
		int n = SIZE / CELL;
		long now = level.getGameTime();
		if (cells == null || drawnIn != level || now - drawnAt >= REDRAW_TICKS
			|| Math.abs(player.getBlockX() - drawnX) >= REDRAW_MOVE || Math.abs(player.getBlockZ() - drawnZ) >= REDRAW_MOVE) {
			drawnX = player.getBlockX();
			drawnZ = player.getBlockZ();
			drawnAt = now;
			drawnIn = level;
			cells = MapScreen.draw(level, drawnX, drawnZ, SCALE, n);
			pins = MapScreen.pins(player);
		}
		int x = at[0] + 1, y = at[1] + 1;
		graphics.fill(x - 1, y - 1, x + SIZE + 1, y + SIZE + 1, HudStyle.PLATE);
		for (int row = 0; row < n; row++) {
			int run = 0;
			// (a row's cells of one colour are filled as one)
			for (int col = 1; col <= n; col++) {
				if (col == n || cells[row * n + col] != cells[row * n + run]) {
					graphics.fill(x + run * CELL, y + row * CELL, x + col * CELL, y + (row + 1) * CELL, cells[row * n + run]);
					run = col;
				}
			}
		}
		double perPixel = SCALE / (double)CELL, half = SIZE / 2.0;
		for (MapScreen.Pin p : pins) {
			int[] m = marker(x, y, p.pos(), perPixel, half);
			graphics.fill(m[0] - 2, m[1] - 2, m[0] + 2, m[1] + 2, 0xFF000000);
			graphics.fill(m[0] - 1, m[1] - 1, m[0] + 1, m[1] + 1, p.color());
		}
		// you: a white arrowhead, the way you face
		int[] me = marker(x, y, player.blockPosition(), perPixel, half);
		double yaw = Math.toRadians(player.getYRot());
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		for (int pass = 0; pass < 2; pass++) {
			int r = pass == 0 ? 2 : 1;
			for (int i = -1; i <= 3; i++) {
				int px = me[0] + (int)Math.round(fx * i), pz = me[1] + (int)Math.round(fz * i);
				graphics.fill(px - r, pz - r, px + r, pz + r, pass == 0 ? 0xFF000000 : 0xFFFFFFFF);
			}
		}
	}

	/** Where {@code pos} goes on the minimap (screen px), held to its edge when it's off it. */
	private static int[] marker(int x, int y, BlockPos pos, double perPixel, double half) {
		double px = (pos.getX() - drawnX) / perPixel + half, pz = (pos.getZ() - drawnZ) / perPixel + half;
		return new int[] {x + (int)Mth.clamp(px, 2, SIZE - 2), y + (int)Mth.clamp(pz, 2, SIZE - 2)};
	}
}
