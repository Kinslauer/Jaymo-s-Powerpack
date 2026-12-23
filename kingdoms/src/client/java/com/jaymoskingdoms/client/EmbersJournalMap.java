package com.jaymoskingdoms.client;

import dev.tysontheember.embersatlas.client.AtlasClient;
import dev.tysontheember.embersatlas.client.ClientConfig;
import dev.tysontheember.embersatlas.client.ClientRules;
import dev.tysontheember.embersatlas.client.MinimapRenderer;
import dev.tysontheember.embersatlas.client.worldmap.WorldMapScreen;
import dev.tysontheember.embersatlas.map.MapWorld;
import dev.tysontheember.embersatlas.rules.Capability;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The traveller's journal's map page with Ember's Atlas installed (Andy, 2026-12-23: "it should also be what displays in
 * the travellers journal like xaeros used to"): its minimap, drawn in the page's map box the way its HUD draws it, in the
 * player's own style (the pack's is Antique), shape and markers, and the page's "World map" button opens its world map.
 * Loaded only when Ember's Atlas is ({@link JournalScreen#EMBERS_ATLAS}); without it the journal draws its own map.
 * <p>
 * The map is everyone's here, like Ember's Atlas's world map: only the server taking the world map away (the Cast Out
 * road, Kingdoms' {@code Unmapped}) leaves the page to the journal's own bare map. The HUD minimap's rule (creative or the
 * brass eyepiece) is for the corner of the screen, not the journal.
 * <p>
 * It's drawn from a copy of the player's settings ({@link #copy}), placed on the page, sized to the box, zoomed by the
 * page's own +/- and without the lines under it (the page writes where you stand beside it), so their HUD settings are
 * never changed. The HUD minimap isn't drawn while the journal is open, so the two never share a frame.
 */
final class EmbersJournalMap {
	/** Ember's Atlas's zoom steps (its {@code MinimapRenderer.ZOOMS}: 4, 2, 1, 1/2 px a block). */
	static final int ZOOMS = MinimapRenderer.ZOOMS.length;
	private static final Field[] FIELDS = java.util.Arrays.stream(ClientConfig.class.getFields())
		.filter(f -> !Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers())).toArray(Field[]::new);
	private static final ClientConfig COPY = new ClientConfig();

	private EmbersJournalMap() {
	}

	/** Whether the page can show it now: in a world Ember's Atlas is mapping, and the world map is allowed. */
	static boolean ready() {
		return AtlasClient.world() != null && ClientRules.allowed(Capability.WORLD_MAP);
	}

	/** The player's own minimap zoom step, where the page starts. */
	static int playerZoom() {
		return Math.clamp(AtlasClient.config().zoom, 0, ZOOMS - 1);
	}

	/**
	 * Draws the minimap {@code size} px across with its top-left corner at ({@code x}, {@code y}), at zoom step
	 * {@code zoom}; false (nothing drawn) while it can't be.
	 */
	static boolean draw(GuiGraphicsExtractor graphics, int x, int y, int size, int zoom) {
		MapWorld world = AtlasClient.world();
		if (world == null || !ClientRules.allowed(Capability.WORLD_MAP)) {
			return false;
		}
		ClientConfig config = copy(AtlasClient.config());
		config.anchor = ClientConfig.Anchor.TOP_LEFT;
		config.offsetX = x;
		config.offsetY = y;
		config.size = size;
		config.enlargedCentered = false;
		config.zoom = Math.clamp(zoom, 0, ZOOMS - 1);
		MinimapRenderer.render(graphics, Minecraft.getInstance().getDeltaTracker(), world, AtlasClient.cave() != null, config);
		return true;
	}

	/** Opens Ember's Atlas's world map, as its own key does; false (nothing opened) while it's not allowed. */
	static boolean openWorldMap() {
		if (!ready()) {
			return false;
		}
		WorldMapScreen.open();
		return true;
	}

	/** {@link #COPY} made the same as {@code from}, with every line under the map off (coordinates, biome, time...). */
	private static ClientConfig copy(ClientConfig from) {
		try {
			for (Field f : FIELDS) {
				Object value = f.get(from);
				if (f.getType() == boolean.class && f.getName().startsWith("show") && !f.getName().endsWith("Pings")) {
					value = false;
				}
				f.set(COPY, value);
			}
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
		return COPY;
	}
}
