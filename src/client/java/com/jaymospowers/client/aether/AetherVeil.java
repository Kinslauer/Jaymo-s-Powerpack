package com.jaymospowers.client.aether;

import java.lang.reflect.Method;
import java.util.List;
import com.jaymospowers.aether.cloudsea.CloudSea;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;

/**
 * (0.20.52, Andy: "The aether should NOT be visible so easy from ground level especially, maybe it only reveals once you are
 * past the cloud layer?") In a One Dimension world the Aether's islands are ordinary terrain over the Overworld's sky
 * ({@link com.jaymospowers.compat.Stacked}), so from any hilltop you looked straight up at their undersides. Now, while the
 * camera is under the Overworld's clouds, nothing at or above the Aether's floor is drawn: not its chunks (Sodium's culling,
 * {@code client/mixin/sodium}), not its mobs or anything else in it (the game's frustum, {@code AetherVeilFrustumMixin}).
 * Fly or climb up through the clouds and it is there; sink back under them and it is gone again.
 * <p>
 * It turns on above the clouds' top and off below their bottom, so walking a ridge at cloud height never flickers it, and the
 * change itself happens inside the cloud. Only a stacked world's Overworld level is touched: an ordinary world, or the Aether
 * reached as a dimension of its own, is drawn as before.
 * <p>
 * With the Cloud Sea between the two ({@link CloudSea}) there are two veils. Under the Overworld's clouds neither the Cloud
 * Sea nor the Aether is drawn, so the sky from the ground is the one it always was (the overcast would otherwise sit in
 * front of the sun at a long view distance). Over them the Cloud Sea is there, and the Aether stays hidden until the camera
 * is up through the overcast.
 */
public final class AetherVeil {
	// ---- tuning ----
	/** The Overworld's clouds, in its own heights (vanilla's cloud height, and the 4 blocks they stand). */
	static final double CLOUD_BOTTOM = 192.33, CLOUD_TOP = CLOUD_BOTTOM + 4.0;
	/** How often (ticks) to look again for the Aether band while the stack's layout hasn't reached the client yet. */
	static final int RETRY_TICKS = 40;
	static final String AETHER = "jaymospowers:aether", OVERWORLD = "minecraft:overworld", CLOUD_SEA = "jaymospowers:cloud_sea";

	/** Nothing hidden. */
	public static final double NONE = Double.POSITIVE_INFINITY;
	/** Everything with its bottom at or above this height is hidden this frame ({@link #NONE}: nothing). Read from the cull thread too. */
	private static volatile double ceiling = NONE;
	/** Whether the camera is under the clouds (kept between the clouds' bottom and top, so it only flips when through them). */
	private static boolean below = true;
	/** Whether the camera is under the Cloud Sea's overcast (kept between its bottom and top, like {@link #below}). */
	private static boolean under = true;

	/** The top (exclusive) of the band the player stands in, for the minimap ({@link #mapTop}); MAX_VALUE: the level's own. */
	private static volatile int mapTop = Integer.MAX_VALUE;
	/** The floor of the band the player stands in, for the minimap ({@link #mapBottom}); MIN_VALUE: the level's own. */
	private static volatile int mapBottom = Integer.MIN_VALUE;
	/** Every band's floor in this level, lowest first (empty: not a stacked level). */
	private static int[] floors = new int[0];

	private static ClientLevel layoutOf;
	/** Whether "no layout yet" was logged for this level. */
	private static boolean logged;
	private static int retry;
	/** This level's Aether floor, and its Overworld's cloud heights; floor {@link #NONE} when it has no Aether band. */
	private static double floor = NONE, cloudBottom, cloudTop;
	/** This level's Cloud Sea floor and its overcast's heights; floor {@link #NONE} when no Cloud Sea lies under the Aether. */
	private static double sea = NONE, overcastBottom, overcastTop;

	private static final boolean STACKS = FabricLoader.getInstance().isModLoaded("customchunks");
	private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
	private static boolean reflected;
	private static Method layoutOfLevel, layers, source, minY, shift;

	private AetherVeil() {
	}

	public static void init() {
		if (STACKS) {
			ClientTickEvents.END_CLIENT_TICK.register(AetherVeil::tick);
		}
	}

	/** The height everything at or above is hidden at ({@link #NONE}: nothing is). */
	public static double ceiling() {
		return ceiling;
	}

	/**
	 * (0.21.2, Andy: "the minimap shows the aether instead of the overworld") The highest block the minimap may draw, plus
	 * one: the top of the band the player is in, so Xaero's Minimap (which starts at a column's top block) maps the Overworld
	 * under the Aether's islands, and the Aether once you're up in it ({@code client/mixin/xaero/XaeroMinimapBandMixin}).
	 * Integer.MAX_VALUE outside a stacked world.
	 */
	public static int mapTop() {
		return mapTop;
	}

	/** The lowest block the minimap may draw: the floor of the band the player is in (Integer.MIN_VALUE outside a stack). */
	public static int mapBottom() {
		return mapBottom;
	}

	/** Whether height y is inside the Cloud Sea band (false in a world without one). */
	public static boolean inCloudSea(double y) {
		return sea != NONE && y >= sea && y < floor;
	}

	/** Whether the camera is up through the Cloud Sea's overcast, looking down on it (false in a world without one). */
	public static boolean overOvercast() {
		return sea != NONE && !under;
	}

	/** The top of the Cloud Sea's overcast, in this level's heights ({@link #NONE} in a world without a Cloud Sea). */
	public static double overcastTop() {
		return sea == NONE ? NONE : overcastTop;
	}

	/** Whether a box with this bottom is hidden. */
	public static boolean hides(double bottom) {
		return bottom >= ceiling;
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || level.dimension() != Level.OVERWORLD) {
			set(NONE);
			layoutOf = null;
			mapTop = Integer.MAX_VALUE;
			mapBottom = Integer.MIN_VALUE;
			return;
		}
		if (layoutOf != level || floor == NONE && --retry <= 0) {
			if (layoutOf != level) {
				logged = false;
			}
			layoutOf = level;
			retry = RETRY_TICKS;
			read(level);
			below = true;
			under = true;
		}
		double feet = minecraft.player == null ? Double.NaN : minecraft.player.getY();
		mapTop = Double.isNaN(feet) ? Integer.MAX_VALUE : topAbove(feet);
		mapBottom = Double.isNaN(feet) ? Integer.MIN_VALUE : floorUnder(feet);
		if (floor == NONE) {
			set(NONE);
			return;
		}
		double y = minecraft.gameRenderer.mainCamera().position().y;
		if (y > cloudTop) {
			below = false;
		} else if (y < cloudBottom) {
			below = true;
		}
		if (sea != NONE) {
			if (y > overcastTop) {
				under = false;
			} else if (y < overcastBottom) {
				under = true;
			}
		}
		set(below ? Math.min(floor, sea) : sea != NONE && under ? floor : NONE);
	}

	/** The lowest band floor above height y (the top of y's band), or MAX_VALUE. */
	private static int topAbove(double y) {
		for (int band : floors) {
			if (band > y) {
				return band;
			}
		}
		return Integer.MAX_VALUE;
	}

	/** The highest band floor at or under height y (the floor of y's band), or MIN_VALUE. */
	private static int floorUnder(double y) {
		int under = Integer.MIN_VALUE;
		for (int band : floors) {
			if (band <= y) {
				under = band;
			}
		}
		return under;
	}

	private static void set(double value) {
		if (value != ceiling) {
			ceiling = value;
			// Sodium keeps the chunks it found visible between frames: have it look again with the new ceiling
			if (SODIUM) {
				SodiumVeil.refresh();
			}
		}
	}

	/** This level's Aether floor and its Overworld's cloud heights, from CustomChunks' stack layout (synced to the client). */
	private static void read(LevelHeightAccessor level) {
		floor = NONE;
		sea = NONE;
		floors = new int[0];
		if (!api()) {
			return;
		}
		try {
			Object layout = layoutOfLevel.invoke(null, level);
			if (layout == null) {
				if (!logged) {
					logged = true;
					com.jaymospowers.JaymosPowers.LOGGER.info("Aether veil: no stack layout on the client yet (still looking every {} ticks)", RETRY_TICKS);
				}
				return;
			}
			double aether = NONE, cloudSea = NONE;
			int overworldShift = 0;
			List<?> all = (List<?>) layers.invoke(layout);
			int[] bands = new int[all.size()];
			int n = 0;
			for (Object layer : all) {
				bands[n++] = (Integer) minY.invoke(layer);
				String id = String.valueOf(source.invoke(layer));
				if (AETHER.equals(id)) {
					aether = (Integer) minY.invoke(layer);
				} else if (CLOUD_SEA.equals(id)) {
					cloudSea = (Integer) minY.invoke(layer);
				} else if (OVERWORLD.equals(id)) {
					overworldShift = (Integer) shift.invoke(layer);
				}
			}
			java.util.Arrays.sort(bands);
			floors = bands;
			cloudBottom = CLOUD_BOTTOM + overworldShift;
			cloudTop = CLOUD_TOP + overworldShift;
			// only when the Aether sits over the clouds (a stack in another order is left alone)
			floor = aether > cloudTop ? aether : NONE;
			// the Cloud Sea, when it lies between the two (its floor is 0 in its own heights)
			sea = floor != NONE && cloudSea > cloudTop && cloudSea < aether ? cloudSea : NONE;
			overcastBottom = cloudSea + CloudSea.OVERCAST_BOTTOM;
			overcastTop = cloudSea + CloudSea.OVERCAST_TOP;
			// (0.21.2) Andy still saw the Aether from the ground: say what was read, so latest.log shows why
			com.jaymospowers.JaymosPowers.LOGGER.info("Aether veil: band floors {}, Aether floor {}, Overworld clouds {} to {}, veil {}, Cloud Sea {}",
				java.util.Arrays.toString(bands), aether, cloudBottom, cloudTop, floor == NONE ? "off (the Aether isn't over the clouds)" : "on",
				sea == NONE ? "none" : "from " + sea + ", overcast " + overcastBottom + " to " + overcastTop);
		} catch (ReflectiveOperationException | RuntimeException e) {
			floor = NONE;
			sea = NONE;
			floors = new int[0];
			com.jaymospowers.JaymosPowers.LOGGER.warn("Aether veil: couldn't read the stack layout", e);
		}
	}

	private static boolean api() {
		if (!reflected) {
			reflected = true;
			try {
				Class<?> layout = Class.forName("codx.customchunks.StackLayout");
				Class<?> layer = Class.forName("codx.customchunks.StackLayout$Layer");
				layoutOfLevel = layout.getMethod("of", LevelHeightAccessor.class);
				layers = layout.getMethod("layers");
				source = layer.getMethod("source");
				minY = layer.getMethod("minY");
				shift = layer.getMethod("shift");
			} catch (ReflectiveOperationException | LinkageError e) {
				layoutOfLevel = null;
			}
		}
		return layoutOfLevel != null;
	}
}
