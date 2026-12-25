package com.jaymospowers.client.power.nanite;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Client-side switches for the cube body. Changed with the /nano chat command, and saved to
 * config/com.jaymospowers.power.nanite-client.json so they stay the way you set them.
 */
public final class NanoSettings {
	private NanoSettings() {
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("jaymosnanites-client.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** What gets saved (field names are what you see in the file). */
	private static final class Saved {
		boolean enabled = true;
		float cubeFill = 0.84F;
		boolean shimmer = true;
		boolean glow = true;
		boolean climbView = true;
		boolean swarmView = true;
		boolean labels = true;
		boolean hints = true;
		/** Gestures switched on (Gestures bits); missing in older settings files, so null means all on. */
		Integer gestures = null;
		boolean detail = true;
		boolean cubeHands = true;
		boolean cubeArmor = true;
		boolean cubeMannequins = false;
		String quality = "normal";
		/** Has the power wheel been opened yet (until then, your own body shows a reminder of its key)? */
		boolean wheelUsed = false;
		/** The suit's colors (SuitColors numbers: 0 the suit's own, 1 to 16 the dyes white to black). */
		int suitPlates = 0;
		int suitLights = 0;
		/** The footsteps the suit leaves (SuitColors.STEPS_*: none, prints, sparks, ripples). */
		int suitSteps = 0;
		/** How the suit looks beside its colors (Looks, packed). */
		int looks = 0;
		/** The visor: the sky view, the threat arrows (off until switched on), the clock and place names, the zoom's step. */
		boolean skyView = true;
		boolean threats = false;
		boolean visorClock = true;
		int zoom = 4;
	}

	/** Reads the saved settings (if there are any). */
	public static void load() {
		if (!Files.exists(FILE)) {
			return;
		}
		try {
			final Saved saved = GSON.fromJson(Files.readString(FILE), Saved.class);
			if (saved == null) {
				return;
			}
			enabled = saved.enabled;
			cubeFill = Math.max(0.5F, Math.min(1.0F, saved.cubeFill));
			shimmer = saved.shimmer;
			glow = saved.glow;
			climbView = saved.climbView;
			swarmView = saved.swarmView;
			labels = saved.labels;
			hints = saved.hints;
			wheelUsed = saved.wheelUsed;
			gestures = saved.gestures == null ? com.jaymospowers.power.nanite.form.Gestures.DEFAULT : saved.gestures & com.jaymospowers.power.nanite.form.Gestures.ALL;
			com.jaymospowers.power.nanite.form.Gestures.clientGlide = gesture(com.jaymospowers.power.nanite.form.Gestures.GLIDE);
			detail = saved.detail;
			cubeHands = saved.cubeHands;
			cubeArmor = saved.cubeArmor;
			cubeMannequins = saved.cubeMannequins;
			suitPlates = com.jaymospowers.power.nanite.form.SuitColors.valid(saved.suitPlates);
			suitLights = com.jaymospowers.power.nanite.form.SuitColors.valid(saved.suitLights);
			suitSteps = com.jaymospowers.power.nanite.form.SuitColors.validSteps(saved.suitSteps);
			looks = com.jaymospowers.power.nanite.form.Looks.clean(saved.looks);
			skyView = saved.skyView;
			threats = saved.threats;
			visorClock = saved.visorClock;
			zoom = saved.zoom;
			final int level = com.jaymospowers.client.power.nanite.voxel.VoxelLevels.byName(saved.quality == null ? "" : saved.quality);
			quality = level >= 0 ? level : com.jaymospowers.client.power.nanite.voxel.VoxelLevels.NORMAL;
		} catch (IOException | RuntimeException e) {
			NaniteBody.LOG.warn("Couldn't read {}: {}", FILE, e.toString());
		}
	}

	/** Writes the settings as they are now. */
	public static void save() {
		final Saved saved = new Saved();
		saved.enabled = enabled;
		saved.cubeFill = cubeFill;
		saved.shimmer = shimmer;
		saved.glow = glow;
		saved.climbView = climbView;
		saved.swarmView = swarmView;
		saved.labels = labels;
		saved.hints = hints;
		saved.wheelUsed = wheelUsed;
		saved.gestures = gestures;
		saved.detail = detail;
		saved.cubeHands = cubeHands;
		saved.cubeArmor = cubeArmor;
		saved.cubeMannequins = cubeMannequins;
		saved.suitPlates = suitPlates;
		saved.suitLights = suitLights;
		saved.suitSteps = suitSteps;
		saved.looks = looks;
		saved.skyView = skyView;
		saved.threats = threats;
		saved.visorClock = visorClock;
		saved.zoom = zoom;
		saved.quality = com.jaymospowers.client.power.nanite.voxel.VoxelLevels.NAMES[quality];
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(saved));
		} catch (IOException | RuntimeException e) {
			NaniteBody.LOG.warn("Couldn't save {}: {}", FILE, e.toString());
		}
	}

	/** Master switch: draw players as nanite cubes. */
	public static volatile boolean enabled = true;

	/** How much of each pixel-sized slot a cube fills (1.0 = no gaps between cubes). */
	public static volatile float cubeFill = 0.84F;

	/** How far away players switch to fewer, bigger cubes: 0 high (never), 1 normal, 2 low (sooner). */
	public static volatile int quality = 1;

	/** Gentle per-cube breathing and brightness flicker, so the body reads as alive nanotech. */
	public static volatile boolean shimmer = true;

	/** Draw your own first-person arm as cubes too. */
	public static volatile boolean cubeHands = true;

	/** Turn armor into cubes as well (colors come from the armor's own texture). */
	public static volatile boolean cubeArmor = true;

	/** The nanites' cyan light: between the cubes, sweeping bands, flying cubes, sparks and shockwaves. */
	public static volatile boolean glow = true;
	/** Climbing in first person, the view eases back off the wall so you can see your goo crawl. */
	public static volatile boolean climbView = true;
	/** As a scout swarm in first person, the view drops back behind the cloud so you can see what you've become. */
	public static volatile boolean swarmView = true;
	/** Show the form's name for a moment when you change form ("Ball form", "Scout swarm"...). */
	public static volatile boolean labels = true;
	/** The list of what your keys do in the form you're in (top-left corner). */
	public static volatile boolean hints = true;
	/** The power wheel has been opened at least once (until then the hints remind you of its key, even in your own body). */
	public static volatile boolean wheelUsed = false;
	/** The gestures that start powers with the game's own keys, each switched on or off (Gestures bits). */
	public static volatile int gestures = com.jaymospowers.power.nanite.form.Gestures.DEFAULT;

	/** The suit's colors, plates and lights (SuitColors numbers); everyone sees them. */
	public static volatile int suitPlates = 0;
	public static volatile int suitLights = 0;
	public static volatile int suitSteps = 0;
	/** How the suit looks beside its colors (Looks, packed); everyone sees it. */
	public static volatile int looks = 0;

	/** The visor's sky view: up in the air, what's below out in the open, and where a glide or a fall will come down. */
	public static volatile boolean skyView = true;
	/** The visor's threat arrows, pointing to what's after you out of view. Off until you switch it on. */
	public static volatile boolean threats = false;
	/** The visor's clock, and the name of a land you've just come into. */
	public static volatile boolean visorClock = true;
	/** How far the visor zooms in (2, 4 or 8 times: see VisorZoom). */
	public static volatile int zoom = 4;

	/** Switches the threat arrows on or off, and tells the world (it only looks for threats for those who want them). */
	public static void setThreats(final boolean on) {
		threats = on;
		NanoInput.sendThreats();
	}

	/** Picks the suit's colors: kept here, and the world told (so everyone sees them). */
	public static void setSuitColors(final int plates, final int lights) {
		suitPlates = com.jaymospowers.power.nanite.form.SuitColors.valid(plates);
		suitLights = com.jaymospowers.power.nanite.form.SuitColors.valid(lights);
		NanoInput.sendSuitColors();
	}

	/** The footsteps your suit leaves (Andy's nanite mob pick f5), kept here and told to the world with the colors. */
	public static void setSuitSteps(final int steps) {
		suitSteps = com.jaymospowers.power.nanite.form.SuitColors.validSteps(steps);
		NanoInput.sendSuitColors();
	}

	/** Picks one part of how your suit looks (Looks.Part): kept here, and the world told (so everyone sees it). */
	public static void setLook(final com.jaymospowers.power.nanite.form.Looks.Part part, final int value) {
		looks = part.with(looks, value);
		NanoInput.sendLooks();
	}

	public static boolean gesture(final int bit) {
		return (gestures & bit) != 0;
	}

	/** Switches a gesture on or off: kept here, and the world told (it checks the bridge's and the climber's itself). */
	public static void setGesture(final int bit, final boolean on) {
		gestures = on ? gestures | bit : gestures & ~bit;
		com.jaymospowers.power.nanite.form.Gestures.clientGlide = gesture(com.jaymospowers.power.nanite.form.Gestures.GLIDE);
		NanoInput.sendGestures();
	}

	/** The machined look of each cube up close (a bright top edge and shaded sides). */
	public static volatile boolean detail = true;

	/** Draw mannequins (player-shaped display statues) as nanite cubes too. */
	public static volatile boolean cubeMannequins = false;
}
