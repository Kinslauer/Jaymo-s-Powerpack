package com.jaymospowers.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Living Horizons (by TheKryzzz_; all rights reserved, shipped unchanged by its CurseForge id, build.gradle) draws
 * shore foam, ocean swells, ripples and boat wakes on water without a shader pack, plus haze, sun glare, night skies and
 * wildlife. Andy, 2026-12-01: "i dont usually play with shaders ... it's waves are nice, and the other effects are a
 * good bonus that we lack".
 *
 * <p>Once per install, before the game reads its config, this switches off the parts other pack mods already do, so
 * nothing is drawn twice: footprints (Soft Imprints), fireflies (Effectual and Vanilla Fireflies), wind streaks (Windy),
 * rain rings on water (Visuality) and grass/flower sway (Interactive Foliage with SWAY API; its leaves still sway).
 * Its ground bits go too (fallen leaves, pebbles, shells, dry twigs and tiny mushrooms), and its twigs on tree trunks; with Distant Horizons in, its haze at the render distance ({@link #FAR_OFF}). Everything else stays at its own defaults, and after this the player's choices in its settings (K) are never touched.
 * Writing its config file changes no file of the mod itself.
 */
public final class LivingHorizonsPreset implements PreLaunchEntrypoint {
	/** Bump to apply the preset again (for a new overlap in a later pack version). */
	private static final String MARKER = "jaymospowers-living-horizons-preset-v1";
	private static final String FILE = "livinghorizons.json";
	/** Its config keys we turn off, each already done by another mod in the pack. */
	private static final String[] OFF = {"footprints", "fireflies", "windStreaks", "rainRipples", "plantSway"};

	/**
	 * Its flat fallen leaves, switched off once on their own marker so the rest of the player's choices stay theirs. First
	 * done for Rustling Leaves (#2556), which dropped its own; Andy took that out for lag (2026-12-03: "you can remove the
	 * leaf litter mod, doesnt add enough to justify the lag"), and leaf litter stays off rather than coming back here.
	 */
	private static final String LEAVES_MARKER = "jaymospowers-living-horizons-leaves-v1";

	/**
	 * Andy (2026-12-02): "theres a weird haze band around the render distance". Living Horizons fades the land into haze by
	 * the render distance: its depth haze and biome fog pull the game's fog in, its soft edge starts the fade up to 112
	 * blocks short of the edge, and its aerial perspective pales land by depth in a post pass that takes Distant Horizons'
	 * far terrain (drawn to its own depth) for sky. With Distant Horizons drawing land on past the render distance, the
	 * near land faded to the sky's colour while the far land beyond came back clear: a pale band at the render distance.
	 * Those four are switched off once while Distant Horizons is in (its own far fog does that job), on their own marker.
	 */
	private static final String FAR_MARKER = "jaymospowers-living-horizons-distant-horizons-v1";
	private static final String[] FAR_OFF = {"depthFog", "softFogEdge", "aerialPerspective", "biomeFog"};

	/**
	 * Andy (2026-12-03): "The buttons placed on the ground naturally, should be able to be picked up as rocks [...] or remove
	 * em. same with those seashells, they cant be interacted with". Those are Living Horizons' ground bits: pebbles (little
	 * stone cubes on grass, dirt and gravel) and shells (on sand). They are client-side particles, not blocks, so they can't
	 * be picked up; our own loose rocks, pebble piles and flint (ground/GroundRocks) lie there as real blocks instead. Both
	 * switched off once, on their own marker.
	 */
	private static final String BITS_MARKER = "jaymospowers-living-horizons-pebbles-shells-v1";
	private static final String[] BITS_OFF = {"pebbles", "shells"};

	/**
	 * Andy (2026-12-04): "the living horizons debris should be removed". The rest of its ground bits: dry twigs on the
	 * forest floor ("groundTwigs") and tiny mushrooms under thick crowns ("mushrooms"), particles like the pebbles and
	 * shells, so none can be picked up. With these and the three above off it lays nothing on the ground. Its twigs on
	 * tree trunks ("treeTwigs") go too, on their own marker below. Switched off once, on their own marker.
	 */
	private static final String DEBRIS_MARKER = "jaymospowers-living-horizons-debris-v1";
	private static final String[] DEBRIS_OFF = {"groundTwigs", "mushrooms"};

	/**
	 * Andy (2026-12-04), of its twigs on tree trunks: "remove those too". Particles bobbing on the bark, like its ground bits.
	 * Switched off once, on their own marker, so installs that already had the ground debris switched off get it too.
	 */
	private static final String TREE_TWIGS_MARKER = "jaymospowers-living-horizons-tree-twigs-v1";

	@Override
	public void onPreLaunch() {
		FabricLoader loader = FabricLoader.getInstance();
		if (!loader.isModLoaded("livinghorizons") || loader.getEnvironmentType() != EnvType.CLIENT) {
			return;
		}
		Path config = loader.getConfigDir().resolve(FILE);
		turnOff(config, loader.getConfigDir().resolve(LEAVES_MARKER), new String[] {"fallenLeaves"},
			"Jaymo's Powers switched off Living Horizons' fallen leaves (for lag). Delete this file to do it again.\n");
		turnOff(config, loader.getConfigDir().resolve(BITS_MARKER), BITS_OFF,
			"Jaymo's Powers switched off Living Horizons' pebbles and shells (they can't be picked up; our loose rocks lie there "
				+ "instead). Delete this file to do it again.\n");
		turnOff(config, loader.getConfigDir().resolve(DEBRIS_MARKER), DEBRIS_OFF,
			"Jaymo's Powers switched off Living Horizons' dry twigs and tiny mushrooms on the ground (Andy: remove its debris). "
				+ "Delete this file to do it again.\n");
		turnOff(config, loader.getConfigDir().resolve(TREE_TWIGS_MARKER), new String[] {"treeTwigs"},
			"Jaymo's Powers switched off Living Horizons' twigs on tree trunks (Andy: remove those too). Delete this file to do "
				+ "it again.\n");
		if (loader.isModLoaded("distanthorizons")) {
			turnOff(config, loader.getConfigDir().resolve(FAR_MARKER), FAR_OFF,
				"Jaymo's Powers switched off Living Horizons' depth haze, soft world edge, aerial perspective and biome fog (with Distant "
					+ "Horizons they drew a pale band at the render distance). Delete this file to do it again.\n");
		}
		turnOff(config, loader.getConfigDir().resolve(MARKER), OFF, "Jaymo's Powers switched off Living Horizons' footprints, fireflies, "
			+ "wind streaks, rain ripples and plant sway (other pack mods draw those). Delete this file to do it again.\n");
	}

	/** Once (until {@code marker} is deleted): sets these keys of its config to false, keeping every other key as it is. */
	private static void turnOff(Path config, Path marker, String[] keys, String note) {
		if (Files.exists(marker)) {
			return;
		}
		try {
			JsonObject json = new JsonObject();
			if (Files.exists(config)) {
				try {
					json = JsonParser.parseString(Files.readString(config)).getAsJsonObject();
				} catch (RuntimeException e) {
					// a broken file: Living Horizons would fall back to its defaults too, so start from those
					json = new JsonObject();
				}
			}
			for (String key : keys) {
				json.addProperty(key, false);
			}
			// Missing keys keep Living Horizons' own defaults: Gson builds the config through its no-argument constructor.
			Gson gson = new GsonBuilder().setPrettyPrinting().create();
			Files.createDirectories(config.getParent());
			Files.writeString(config, gson.toJson(json));
			Files.writeString(marker, note);
		} catch (IOException e) {
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't set up {}", config, e);
		}
	}
}
