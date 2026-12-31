package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import dev.tysontheember.embersatlas.api.AtlasClientApi;
import dev.tysontheember.embersatlas.client.AtlasClient;
import dev.tysontheember.embersatlas.client.MinimapRenderer;
import dev.tysontheember.embersatlas.client.lod.LodLand;
import dev.tysontheember.embersatlas.client.lod.MapImport;
import dev.tysontheember.embersatlas.client.marker.MarkerEvents;
import dev.tysontheember.embersatlas.client.worldmap.WorldMapScreen;
import dev.tysontheember.embersatlas.map.MapWorld;
import dev.tysontheember.embersatlas.map.WorldKeys;
import dev.tysontheember.embersatlas.marker.Marker;
import dev.tysontheember.embersatlas.marker.MarkerStore;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/**
 * A life's map in Ember's Atlas (Andy, 2026-12-31: "death markers from past lives need to be removed", and his picks):
 * <ul>
 * <li>When a new life begins (the server sends a life id other than the one last seen for this map, {@code LifeMarks}),
 * every marker the old life made goes, its own pins too, and so does the land it explored: the map starts blank. Distant
 * Horizons' land fills back in as Ember's Atlas brings it over again (Andy kept that on).</li>
 * <li>The first time a map is seen here, only its death markers are swept, once (nobody can tell which life they were from).</li>
 * <li>A death marker is never drawn in the world (Andy: "the marker can be in the list but never in world for deaths"): it
 * stays in Ember's Atlas's list and on its maps, untracked, and is untracked again if someone tracks it.</li>
 * </ul>
 * The life last seen for each map is kept in {@code config/jaymoskingdoms/embersatlas-lives.properties}, keyed by Ember's
 * Atlas's own name for the map ({@link WorldKeys}). Loaded only when Ember's Atlas is ({@link LifeMarksClient}).
 * <p>
 * Ember's Atlas has no call that blanks its map while you play, so this does what its own leaving a server does to the map
 * (its map, cave layers and other worlds' maps closed, their writes waited on), deletes the map's folder, and maps the
 * chunks about the player again. The fields it closes are Ember's Atlas's own and are reached by reflection; if they
 * can't be, only the markers go, and the map is left as it is.
 */
final class EmbersLives {
	static final String FILE = "embersatlas-lives.properties";
	/** How often (ticks) death markers are looked at, to keep them out of the world. */
	static final int DEATHS_EVERY = 5;

	/** The life the server last said the player is on, still to be checked against the map; null when there's nothing new. */
	private static @Nullable String pending;

	private static @Nullable Field world, markers, caves, viewers;
	private static @Nullable Method closeCaves;
	private static boolean reflected, reachable;

	private EmbersLives() {
	}

	/** The server says the player is on life {@code id}. */
	static void life(String id) {
		pending = id;
	}

	/** Left the server: nothing to check till the next one says. */
	static void left() {
		pending = null;
	}

	static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null || !AtlasClientApi.available()) {
			return;
		}
		String id = pending;
		if (id != null) {
			pending = null;
			check(minecraft, level, id);
		}
		if (minecraft.player.tickCount % DEATHS_EVERY == 0) {
			keepDeathsOutOfTheWorld();
		}
	}

	/** Life {@code id} against the one last seen for this map: a new one blanks it; the first ever only sweeps old skulls. */
	private static void check(Minecraft minecraft, ClientLevel level, String id) {
		Path root = minecraft.gameDirectory.toPath().resolve("embersatlas");
		String key = WorldKeys.current(minecraft, root);
		Path record = FabricLoader.getInstance().getConfigDir().resolve(JaymosKingdoms.MOD_ID).resolve(FILE);
		Properties seen = new Properties();
		try {
			if (Files.exists(record)) {
				try (Reader in = Files.newBufferedReader(record, StandardCharsets.UTF_8)) {
					seen.load(in);
				}
			}
			String last = seen.getProperty(key);
			if (id.equals(last)) {
				return;
			}
			if (last == null) {
				int swept = sweepDeaths();
				JaymosKingdoms.LOGGER.info("Ember's Atlas map {} seen for the first time: {} death markers swept", key, swept);
			} else {
				wipe(minecraft, level, root.resolve(key));
				JaymosKingdoms.LOGGER.info("A new life on Ember's Atlas map {}: its markers and explored land were wiped", key);
			}
			seen.setProperty(key, id);
			Files.createDirectories(record.getParent());
			try (Writer out = Files.newBufferedWriter(record, StandardCharsets.UTF_8)) {
				seen.store(out, "The life last seen on each Ember's Atlas map (Jaymo's Kingdoms: a new life starts it blank)");
			}
		} catch (IOException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't check which life Ember's Atlas map {} belongs to", key, e);
		}
	}

	/** Takes every death marker off the map; how many went. */
	static int sweepDeaths() {
		MarkerStore store = AtlasClient.markers();
		int n = 0;
		for (Marker m : List.copyOf(store.all())) {
			if (m.source == Marker.Source.DEATH && store.remove(m.id)) {
				n++;
			}
		}
		if (n > 0) {
			store.changed();
			store.saveIfDirty();
		}
		return n;
	}

	/** Every marker and all the land of the map in {@code dir} go, and the chunks about the player are mapped afresh. */
	private static void wipe(Minecraft minecraft, ClientLevel level, Path dir) throws IOException {
		if (minecraft.gui.screen() instanceof WorldMapScreen) {
			minecraft.gui.setScreen(null);
		}
		if (!reflect()) {
			// (the map can't be closed safely: only the markers go)
			MarkerStore store = AtlasClient.markers();
			for (Marker m : List.copyOf(store.all())) {
				store.remove(m.id);
			}
			store.changed();
			store.saveIfDirty();
			return;
		}
		// (Distant Horizons' land on its way into the old map stops first, as it does when Ember's Atlas leaves a server)
		LodLand.reset();
		MapImport.reset();
		MarkerEvents.reset();
		try {
			// as Ember's Atlas does on leaving a server: the other worlds' maps, the cave layers, then the map itself, writes awaited
			@SuppressWarnings("unchecked")
			Map<Object, MapWorld> open = (Map<Object, MapWorld>)viewers.get(null);
			for (MapWorld viewer : new ArrayList<>(open.values())) {
				viewer.close(true);
			}
			open.clear();
			closeCaves.invoke(caves.get(null), true);
			MapWorld map = (MapWorld)world.get(null);
			if (map != null) {
				map.close(true);
				world.set(null, null);
				MinimapRenderer.free();
			}
			// the markers are let go unsaved (their file goes with the folder) and read afresh, empty, when next asked for
			markers.set(null, null);
		} catch (ReflectiveOperationException e) {
			throw new IOException("Couldn't close Ember's Atlas's map", e);
		}
		try {
			if (Files.isDirectory(dir)) {
				try (Stream<Path> all = Files.walk(dir)) {
					for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
						Files.deleteIfExists(p);
					}
				}
			}
		} finally {
			// back to mapping what's about you: the chunk you stand in opens the new map, then every loaded one is read again
			AtlasClient.chunkLoaded(level, minecraft.player.chunkPosition().x(), minecraft.player.chunkPosition().z());
			AtlasClient.rescan();
		}
	}

	/** Death markers stay on the maps and in the list, but none is tracked (drawn in the world). */
	private static void keepDeathsOutOfTheWorld() {
		MarkerStore store = AtlasClient.markers();
		boolean changed = false;
		for (Marker m : store.all()) {
			if (m.source == Marker.Source.DEATH && m.tracked) {
				m.tracked = false;
				changed = true;
			}
		}
		if (changed) {
			store.changed();
		}
	}

	/** Ember's Atlas's own fields for its open maps and markers; false if they aren't there as expected. */
	private static boolean reflect() {
		if (reflected) {
			return reachable;
		}
		reflected = true;
		try {
			world = field("world");
			markers = field("markers");
			caves = field("CAVES");
			viewers = field("VIEWERS");
			closeCaves = caves.getType().getDeclaredMethod("close", boolean.class);
			closeCaves.setAccessible(true);
			reachable = world.getType() == MapWorld.class && markers.getType() == MarkerStore.class && Map.class.isAssignableFrom(viewers.getType());
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Ember's Atlas's map can't be blanked for a new life (only its markers will be)", e);
			reachable = false;
		}
		return reachable;
	}

	private static Field field(String name) throws NoSuchFieldException {
		Field f = AtlasClient.class.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}
}
