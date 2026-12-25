package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.hud.HudZones;
import java.lang.reflect.Field;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * Keeps the top-left rail ({@link HudZones#RAIL}: power badge, kin sense, party) under Ember's Atlas's minimap while it
 * shows in that corner ({@link EmbersAtlasPreset} puts it there), the way the rail sat under Xaero's.
 * <p>
 * Ember's Atlas notes where it drew the minimap and its lines each frame ({@code MinimapRenderer}'s {@code placed} and
 * {@code BOUNDS}: left, top, right, bottom). They aren't public, so they're read by reflection; if a later Ember's Atlas
 * renames them the rail just stays at the top (logged once). Two field reads a frame.
 */
public final class EmbersAtlasHud {
	private static final String RENDERER = "dev.tysontheember.embersatlas.client.MinimapRenderer";
	private static Field placed, bounds;

	private EmbersAtlasHud() {
	}

	/** From {@code JaymosPowersClient}. */
	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded(com.jaymospowers.compat.EmbersAtlasRules.MOD)) {
			return;
		}
		try {
			Class<?> renderer = Class.forName(RENDERER);
			placed = renderer.getDeclaredField("placed");
			bounds = renderer.getDeclaredField("BOUNDS");
			placed.setAccessible(true);
			bounds.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Ember's Atlas's minimap can't be found, so the top-left badges won't move under it", e);
			return;
		}
		HudElementRegistry.addLast(JaymosPowers.id("embersatlas_rail"), EmbersAtlasHud::draw);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (placed == null) {
			return;
		}
		// (a screen such as the journal can draw the map too: only the HUD's counts)
		if (minecraft.gui.screen() != null && !(minecraft.gui.screen() instanceof ChatScreen)) {
			return;
		}
		try {
			if (!placed.getBoolean(null)) {
				return;
			}
			int[] at = (int[])bounds.get(null);
			// (only in the top-left corner: moved elsewhere in its settings, the rail stays at the top)
			if (at[0] < graphics.guiWidth() / 2 && at[1] < graphics.guiHeight() / 2) {
				HudZones.reserveRail(at[3] + HudZones.GAP + 2);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			placed = null;
			JaymosPowers.LOGGER.warn("Couldn't read where Ember's Atlas drew its minimap", e);
		}
	}
}
