package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.FarMap;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.SpaceView;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import com.jaymospowers.power.zfighter.incursion.MoonDrift;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.util.Random;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.20.36, Andy: "see space almost, and planets ... fighting above the planet, still technically within its atmosphere, but
 * barely") The high sky as you see it from inside ({@link ZFighterHighSky}). The game's own sky is shut out behind a dark dome
 * round the camera ({@link #DOME}), and on it: stars by day and night, the sun, the Pale Moon, Rustfall and Glacia hanging close
 * and big, all turning with the day; and below you the planet itself, its curve across the lower part of the view
 * ({@link #PLANET_R}, {@link #PLANET_DOWN}) with its seas, lands and clouds sliding slowly past as you fly, lit by the sun, and
 * the thin blue of its air glowing along the curve of its edge.
 * <p>
 * All drawn camera-centred, so it never comes nearer (a sky, not a place); everything within the dome (the fight, the pod, ki
 * blasts) is drawn in front of it.
 * <p>(Andy, 2026-12-24: "the high atmosphere should be higher, its currently too close to the roof of the aether") The bottom of the
 * high sky is still air, coloured like the Aether's sky: overhead it darkens to space over {@link #AIR_SPAN} blocks of climb and the
 * stars come out, and only from {@link #FADE_FROM} blocks up does the planet take the place of the Aether's islands below
 * ({@link #FADE_OVER}), so you see them coming up as you sink toward them. Textures: {@code textures/environment/high_sky.png}
 * ({@code tools/gen_high_sky.py}).
 * <p>(Lanterns, Andy: "this is what i want the high sky to look like") The higher you climb, the farther below the planet lies and
 * the more of its curve you see ({@link #CURVE_GROWTH}); the sun up here is hard and white, with glare across it. From
 * {@link #ORBIT_ABOVE} blocks up the high sky you are in orbit ({@link #inOrbit}): a Z Fighter's cruise goes {@link #ORBIT_SPEED}
 * times as fast, carrying them far across the world below, and they come down wherever they dive.
 * <p>(Andy, 2026-12-24: "when you get outside of the stmosphere the overworld clips or zfights popping in and out") A world drawn
 * whole (the planet below once it's fully there, every ball in deep space and home's land) is drawn solid, hiding what lies behind
 * it. The game blends everything see-through in any order ({@code entityTranslucent} goes through its order-independent
 * see-through passes), guessing from depth how much of each layer shows, so the stars, the sun, the worlds behind and the clouds
 * on top all bled through home's land in shifting stripes and squares. Only what really is see-through (the air, the clouds, the
 * lights, a world still fading in) is drawn see-through now.
 * <p>Near the top of home's high sky everything on it slides to where deep space has it ({@link SpaceView}), so what you fly up at is
 * still ahead of you once you're out.
 */
public final class HighSkyClient {
	// ---- tuning ----
	/** The dome's radius (blocks), and the colour of space overhead and of the air just over the planet's edge. */
	static final float DOME = 62.0F;
	static final int ZENITH = 0x020309, HORIZON = 0x16336E;
	/** How high over the planet's edge (degrees) the air's blue has gone to black. */
	static final float AIR_DEGREES = 28.0F;
	/**
	 * The planet below, at its own scale (blocks): its radius and how far under you its face is, which set how far below level
	 * its edge lies (about 15 degrees: the curve across the lower part of the view). It is drawn on the sky round the camera
	 * ({@link #PLANET_AT}), so it hides nothing nearer than that: a foe below you is drawn over it.
	 */
	static final float PLANET_R = 1000.0F, PLANET_DOWN = 35.0F, PLANET_AT = 54.0F;
	/** One tile of its surface (blocks at its scale), the cells it is laid in, and how far it slides past for each block you fly. */
	static final float TILE = 240.0F, CELL = 30.0F, SLIDE = 0.5F;
	/** The air at its edge: colour, and how tall the glow stands (blocks at its scale). */
	static final int HAZE = 0x7FB8FF;
	static final float HAZE_HIGH = 9.0F;
	/** Stars: how many, how far, how big. */
	static final int STARS = 420;
	static final float STAR_R = 60.5F, STAR_MIN = 0.07F, STAR_MAX = 0.2F;
	/** The sun and the worlds: how far, and each one's size (blocks across). Behind the planet (farther than it), so they set behind it. */
	static final float BODY_R = 58.0F, SUN_SIZE = 3.2F;
	/**
	 * Per world: right ascension, declination (degrees), size (blocks across) and atlas cell (x, y, in 16-pixel cells). The Pale
	 * Moon's place is not its own: it is the moon, drawn where it is on its month ({@link Solar#elongation}, on the sun's way).
	 */
	static final float[][] WORLDS = {
		{128.0F, 38.0F, 7.0F, 2, 0}, // the Pale Moon, near and big
		{205.0F, 24.0F, 2.6F, 3, 0}, // Rustfall
		{245.0F, 46.0F, 3.4F, 2, 1}, // Glacia
	};
	/** How far up the high sky (blocks above its bottom) is looked for its bottom: its whole height ({@code dimension_type/high_sky.json}). */
	static final float BAND = 384.0F;
	/** Overhead, the air's blue gives way to the black of space over this many blocks above the high sky's bottom. */
	static final float AIR_SPAN = 160.0F;
	/** The planet below comes up this many blocks above the bottom of the high sky, over this many more. */
	static final float FADE_FROM = 112.0F, FADE_OVER = 80.0F;
	/** The climb: over this many blocks above where the planet comes up, it sinks to this many times as far below (more curve). */
	static final float CLIMB_SPAN = 264.0F, CURVE_GROWTH = 1.6F;
	/** Orbit: from this many blocks above the high sky's bottom, a cruise goes this many times as fast. */
	static final float ORBIT_ABOVE = 256.0F;
	public static final double ORBIT_SPEED = 3.0;
	/**
	 * Deep space ({@code SpaceFlight}): no air and no planet underfoot, only black all round, the stars and the sun, and every world
	 * hanging where it is, home among them, growing as you near it, in place of the three lights. Each world's atlas cell (x, y,
	 * in 16-pixel cells), by destination index, then home's; the most of the view one may fill (degrees across, half).
	 */
	static final int[][] FAR_CELLS = {{2, 0}, {3, 0}, {2, 1}, {2, 2}, {3, 2}, {2, 3}};
	static final int[] HOME_CELL = {3, 3};
	/** The worlds beside the six (the Blue Giant, Solmere), by destination index, and each one's atlas cell. */
	static final int[] POD_WORLDS = {ZFighterSpace.GIANT, ZFighterSpace.SOLMERE};
	static final int[][] POD_CELLS = {{1, 2}, {1, 3}};
	/**
	 * In deep space the sky is spread out to this share of the render distance (but never nearer than {@link #DOME}), so the rocks,
	 * wrecks and raiders a pod flies past are drawn in front of it however far off they are, and the fog never reaches it.
	 */
	static final float DEEP_SKY_SHARE = 0.85F;
	static final double FAR_MOST_DEGREES = 80.0;
	/** Each world is drawn curved round the camera in this many cells a side, so even one filling the view stays inside the dome. */
	static final int FAR_GRID = 16;
	/** Home's air round its edge, seen from deep space: how far past its edge it glows (share of its size on the sky). */
	static final float HOME_AIR = 0.06F;
	/**
	 * Nearer worlds are laid nearer the camera, so one in front of another hides it: each has a shell of its own round the camera
	 * ({@link #shells}), by its place in the row from the nearest to the farthest, the first this far out (blocks) and the last just
	 * inside the sun. No two ever share one, so none cuts into or flickers against another, whatever stands near what.
	 */
	static final float FAR_NEAR = 48.0F;
	/** The shells' order in {@link #shells}: the six, those reached by pod, then home, those falling on them, and the Parthenon. */
	static final int HOME_SHELL = FAR_CELLS.length + POD_WORLDS.length, FALLING_SHELL = HOME_SHELL + 1, STAR_SHELL = FALLING_SHELL + FallingWorldClient.AT_ONCE,
		SHELLS = STAR_SHELL + 1;
	/** The sun's glare: how long its spikes reach (blocks on the sky) and how thin they are. */
	static final float GLARE_LONG = 9.0F, GLARE_THIN = 0.12F;
	/**
	 * Deep space's sun (Andy: "Still sun, true phases"): it stands still, out the way of right ascension 0, the way every world's
	 * place is laid ({@code SpaceFlight.planet}), so each world's lit side is the phase it shows from home, and the Pale Moon waxes
	 * and wanes as it goes round. It is far: the same way from everywhere, and drawn this much bigger than from home's sky.
	 */
	/** The sun's size seen from home's orbit (against the high sky's), and the most and least it grows or shrinks with distance. */
	static final float DEEP_SUN_SCALE = 1.5F, SUN_MOST = 4.0F, SUN_LEAST = 0.35F;
	/** A world's night side, seen by starlight (rgb its picture is tinted to), and how wide the soft line from day to night is (the sun's height there, either side). */
	static final int NIGHT_SIDE = 0x161A26;
	/** Close on a world its night side comes up to this out of the dark, as it goes from the first of these to the second (degrees, half its width). */
	static final int NIGHT_NEAR = 0x566078;
	static final float NIGHT_LIFT_FROM = 45.0F, NIGHT_LIFTED = 75.0F;
	static final double TWILIGHT = 0.12;
	/**
	 * Home's city lights on its night side, turning with home under the still sun once a home day: how many, their colour, their
	 * size (share of home's radius), and how far from its top the map's cap keeps them (radians: the cap is the high sky's, none built).
	 */
	static final int CITY_LIGHTS = 220, CITY_RGB = 0xFFC46A;
	static final float CITY_SIZE = 0.018F;
	static final double CITY_CAP = 0.35;
	/** Home's real land ({@link HomeMapClient}) is laid on its ball in this many rings out from the middle of its disc, of this many pieces round. */
	static final int LAND_RINGS = 24, LAND_SEGMENTS = 64;
	/**
	 * Home's clouds from deep space (Dege's picks): how fast the layer drifts round home's north-south line (radians a tick:
	 * once round in two home days), how fast its shapes change, how big they are (the noise's scale on the ball), and how
	 * soft their edges.
	 */
	static final double CLOUD_DRIFT = Math.PI * 2.0 / 48000.0, CLOUD_CHANGE = 0.00025, CLOUD_SCALE = 3.2;
	static final float CLOUD_EDGE = 0.09F;
	/**
	 * Home's sunset band from deep space (Dege's picks): along the line from day to night the land, its clouds and its air
	 * glow take this colour, this strongly at most, across this wide a band (the sun's height there, either side).
	 */
	static final int SUNSET_RGB = 0xFF8A4A;
	static final float SUNSET_MOST = 0.55F;
	static final double SUNSET_WIDE = 0.16;

	/**
	 * (Andy, 2026-12-29: "space travel should stay visible like it is from high altitude") For a flyer with no instruments
	 * ({@link SpaceInstruments}) home near by in deep space is the planet of the high sky still: no wider than it looks from the top of
	 * the high sky ({@link #HIGH_HALF}, radians from its middle to its edge), its land sliding on from where it was, with no clouds or
	 * sunset over it. From {@link #KEEPS_TILL} down to {@link #KEEPS_GONE} (radians, the same) it gives way to the whole ball's real land.
	 */
	static final double HIGH_HALF = Math.asin(PLANET_R / (PLANET_R + PLANET_DOWN * (1.0 + CURVE_GROWTH)));
	static final double KEEPS_TILL = Math.toRadians(55.0), KEEPS_GONE = Math.toRadians(38.0);
	/** The high sky's planet is laid this much nearer than home's own ball. */
	static final float KEPT_NEARER = 0.3F;

	static final Identifier ATLAS = JaymosPowers.id("textures/environment/high_sky.png");
	/** Solmere's picture, read once from the atlas for the star map: its cells row by row (ARGB). */
	private static int @Nullable [] solmere;
	/** A world's picture is this many pixels a side. */
	private static final int PICTURE = 16;

	/** Solmere's colour at ({@code x}, {@code y}) across its disc (each -1 to 1), as in the sky, for the flat pictures of it; 0 where it has none. */
	public static int solmere(float x, float y) {
		if (solmere == null) {
			int[] cells = new int[PICTURE * PICTURE];
			try (InputStream in = Minecraft.getInstance().getResourceManager().open(ATLAS); NativeImage image = NativeImage.read(in)) {
				for (int i = 0; i < cells.length; i++) {
					cells[i] = image.getPixel(POD_CELLS[1][0] * PICTURE + i % PICTURE, POD_CELLS[1][1] * PICTURE + i / PICTURE);
				}
			} catch (IOException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Solmere's picture couldn't be read", e);
			}
			solmere = cells;
		}
		int i = Mth.clamp((int) ((x * 0.5F + 0.5F) * PICTURE), 0, PICTURE - 1), j = Mth.clamp((int) ((y * 0.5F + 0.5F) * PICTURE), 0, PICTURE - 1);
		int colour = solmere[j * PICTURE + i];
		return colour >>> 24 == 0 ? 0 : colour;
	}
	/** The atlas's plain white cell (u, v of its middle). */
	static final float WHITE_U = 4.0F / 64.0F, WHITE_V = 36.0F / 64.0F;
	private static final float[][] STAR_DIRS = new float[STARS][4];
	/** Home's city lights: a place on its face (unit, before it turns) and how bright. */
	private static final double[][] CITY_DIRS = new double[CITY_LIGHTS][4];

	static {
		Random cities = new Random(1234L);
		for (int i = 0; i < CITY_LIGHTS; i++) {
			// in clumps: a few big ones, most small, kept off the poles
			double y = Math.sin((cities.nextDouble() * 2.0 - 1.0) * (Math.PI / 2.0 - CITY_CAP)), a = cities.nextDouble() * Math.PI * 2.0;
			double r = Math.sqrt(Math.max(0.0, 1.0 - y * y));
			CITY_DIRS[i][0] = Math.cos(a) * r;
			CITY_DIRS[i][1] = y;
			CITY_DIRS[i][2] = Math.sin(a) * r;
			float pick = cities.nextFloat();
			CITY_DIRS[i][3] = 0.35 + 0.65 * pick * pick;
		}
		Random random = new Random(42L);
		for (int i = 0; i < STARS; i++) {
			double y = -0.4 + random.nextDouble() * 1.4, a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(Math.max(0.0, 1.0 - y * y));
			STAR_DIRS[i][0] = (float) (Math.cos(a) * r);
			STAR_DIRS[i][1] = (float) y;
			STAR_DIRS[i][2] = (float) (Math.sin(a) * r);
			// a few big bright ones, most faint and small
			float pick = random.nextFloat();
			STAR_DIRS[i][3] = pick * pick;
		}
	}

	private HighSkyClient() {
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(HighSkyClient::render);
	}

	/** How many blocks above the high sky's bottom {@code y} is (looked for down to {@code most}; 0 when not in it). */
	static float above(ClientLevel level, double y, float most) {
		if (Stacked.realm(level, y) != ZFighterHighSky.HIGH_SKY) {
			return 0.0F;
		}
		for (int down = 4; down <= most; down += 4) {
			if (Stacked.realm(level, y - down) != ZFighterHighSky.HIGH_SKY) {
				// (its bottom is at a whole block: from there it's exact, so what goes by it moves smoothly)
				int bottom = Mth.floor(y - down) + 1;
				while (bottom < y && Stacked.realm(level, bottom) != ZFighterHighSky.HIGH_SKY) {
					bottom++;
				}
				return Math.min(most, (float) (y - bottom));
			}
		}
		return most;
	}

	/** How far home's sky has settled into deep space's at the height {@code y} ({@link SpaceView#settled(double)}); 0 anywhere but home's high sky. */
	static double settled(ClientLevel level, double y) {
		return level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? SpaceView.settled(above(level, y, BAND)) : 0.0;
	}

	/** Whether {@code at} is in orbit: high in the high sky. */
	public static boolean inOrbit(ClientLevel level, Vec3 at) {
		if (level.dimension() == SpaceFlight.DEEP_SPACE) {
			return true;
		}
		return above(level, at.y, ORBIT_ABOVE) >= ORBIT_ABOVE;
	}

	private static boolean toldOrbit;

	/** How many times as fast a cruise goes for {@code player} here (in orbit, {@link #ORBIT_SPEED}); says so once on getting there. */
	public static double cruiseBoost(net.minecraft.client.player.LocalPlayer player) {
		boolean orbit = inOrbit((ClientLevel) player.level(), player.position());
		if (orbit && !toldOrbit) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.orbit"));
		}
		toldOrbit = orbit;
		return orbit ? ORBIT_SPEED : 1.0;
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		boolean deep = level.dimension() == SpaceFlight.DEEP_SPACE;
		// (out by the Far Shore, another sky, another sun, and none of our worlds in it; through the Hollow, no sun at all)
		OtherSun other = deep ? OtherSun.at(camera) : null;
		Galaxy fresh = deep && Galaxy.at(camera).fresh() ? Galaxy.at(camera) : null;
		boolean dark = deep && Hollow.over(camera), over = dark || other != null || fresh != null || deep && FarShore.over(camera);
		// how far up the high sky: how dark overhead (air), and how much of the planet below (fade)
		float up = deep ? BAND : above(level, camera.y, BAND);
		float air = deep ? 1.0F : ease(up / AIR_SPAN), fade = deep ? 1.0F : ease((up - FADE_FROM) / FADE_OVER);
		if (air <= 0.0F) {
			return;
		}
		// the higher, the farther below the planet, and the more of its curve shows
		if (!deep) {
			curve(PLANET_DOWN * (1.0F + CURVE_GROWTH * Mth.clamp((up - FADE_FROM) / CLIMB_SPAN, 0.0F, 1.0F)));
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		double turn = Math.PI * 2.0 * ((time - 6000L + partial) / 24000.0);
		float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
		// the sun's way: overhead at noon, under the world at midnight
		float sunX = -s, sunY = c;
		int alpha = Math.round(255.0F * fade), sky = Math.round(255.0F * air);
		double settled = !deep && level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? SpaceView.settled(up) : 0.0;
		double ownX = camera.x * SLIDE + (level.getGameTime() + partial) * 0.05, ownZ = camera.z * SLIDE;
		if (!deep && leftAt != null && cameKept) {
			// (back in from deep space: the land goes on from where it was)
			slipX = cameX - ownX;
			slipZ = cameZ - ownZ;
		}
		double slideX = ownX + slipX, slideZ = ownZ + slipZ;
		RenderType type = RenderTypes.entityTranslucent(ATLAS), solid = RenderTypes.entityCutout(ATLAS);
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		if (deep) {
			// the same sky, only farther out: everything on it keeps its size on the view
			float spread = Math.max(1.0F, DEEP_SKY_SHARE * minecraft.options.getEffectiveRenderDistance() * 16.0F / DOME);
			poseStack.scale(spread, spread, spread);
		}
		float[] shells = deep ? shells(camera) : new float[0];
		boolean bare = deep && !over && minecraft.player != null && !SpaceInstruments.has(minecraft.player);
		homeMost = bare ? HIGH_HALF : Math.toRadians(FAR_MOST_DEGREES);
		// how much of the high sky's planet is still there, and how far its land has slid (on from where it was on the way up)
		Disc near = bare && !WorldsBurst.apart() ? homeDisc(camera, shells[HOME_SHELL] - KEPT_NEARER) : null;
		float kept = near == null ? 0.0F : ease((float) ((near.half() - KEEPS_GONE) / (KEEPS_TILL - KEEPS_GONE)));
		int keptAlpha = Math.round(alpha * kept), ownAlpha = alpha - keptAlpha;
		sunsetShare = 1.0F - kept;
		if (!deep) {
			slidX = slideX;
			slidZ = slideZ;
			leftAt = null;
		} else if (leftAt == null) {
			leftAt = camera.subtract(SpaceFlight.homeCentre());
		}
		Vec3 gone = deep ? camera.subtract(SpaceFlight.homeCentre()).subtract(leftAt).scale(SLIDE) : Vec3.ZERO;
		double keptX = slidX + gone.x, keptZ = slidZ + gone.z;
		cameKept = keptAlpha > 0;
		cameX = keptX;
		cameZ = keptZ;
		// home's turn under deep space's still sun (radians, once a home day)
		long clock = level.getOverworldClockTime();
		double spin = Math.PI * 2.0 * (Math.floorMod(clock, Solar.HOME_DAY) + partial) / Solar.HOME_DAY;
		// how much of each world reached by pod shows (Solmere comes up out of the dark only for someone near, or who has it charted)
		int[] shown = new int[POD_WORLDS.length];
		for (int i = 0; deep && i < POD_WORLDS.length; i++) {
			shown[i] = SpaceFlight.centre(POD_WORLDS[i]) == null ? 0
				: POD_WORLDS[i] != ZFighterSpace.SOLMERE || minecraft.player == null ? alpha : Math.round(alpha * Solmere.seen(minecraft.player, camera));
		}
		context.submitNodeCollector().submitCustomGeometry(poseStack, type, (pose, buffer) -> {
			dome(buffer, pose, sky, alpha, deep ? 1.0F : (float) settled);
			float lit = deep ? GalaxySky.stars(camera) : 1.0F;
			if (deep) {
				GalaxySky.draw(buffer, pose, camera, level.getGameTime() + partial);
			}
			if (dark) {
				HollowSky.galaxies(buffer, pose);
				return;
			}
			if (fresh != null) {
				double way = 2.3 + fresh.ordinal() * 1.3;
				stars(buffer, pose, (float) Math.cos(way), (float) Math.sin(way), lit, lit);
				OuterSky.sun(buffer, pose, fresh, camera, level.getGameTime() + partial);
				return;
			}
			if (other != null) {
				// (each of them has its own way round of the same stars)
				double way = 1.1 + other.ordinal() * 1.7;
				stars(buffer, pose, (float) Math.cos(way), (float) Math.sin(way), lit, lit);
				OtherSky.sun(buffer, pose, other, camera, level.getGameTime() + partial);
				return;
			}
			if (over) {
				stars(buffer, pose, FarShoreSky.TURN_C, FarShoreSky.TURN_S, lit, lit);
				FarShoreSky.sky(buffer, pose, camera, level.getGameTime() + partial);
				return;
			}
			if (deep) {
				// out here nothing turns with home's day: the stars and the sun stand still
				stars(buffer, pose, 1.0F, 0.0F, lit, lit);
				// the sun stands in the middle of deep space, bigger the nearer you are
				Vec3 toSun = SpaceFlight.SUN.subtract(camera);
				sun(buffer, pose, toSun.normalize(), deepSun(toSun.length()), alpha);
				// (the worlds themselves are drawn solid, below; only one still fading in is drawn here)
				for (int i = 0; i < POD_WORLDS.length; i++) {
					if (shown[i] > 0 && shown[i] < 255) {
						pod(buffer, pose, i, camera, shells[FAR_CELLS.length + i], shown[i], level, clock, partial);
					}
				}
				// home's air and city lights over its picture, till its real land comes (then they're drawn after it, below)
				if (!HomeMapClient.ready() && !WorldsBurst.apart()) {
					far(buffer, pose, SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), null, camera, shells[HOME_SHELL], alpha, true, true);
					cities(buffer, pose, seenTo(SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), camera), SpaceFlight.homeRadius(), shells[HOME_SHELL] - 0.6F, spin, alpha);
				}
				return;
			}
			stars(buffer, pose, c, s, air, fade);
			// (under the planet's edge only as the planet comes up: till then the Aether's islands are there)
			Vec3 sunWay = new Vec3(sunX, sunY, 0.0);
			float sunScale = 1.0F;
			if (settled > 0.0) {
				sunWay = SpaceView.between(sunWay, SpaceView.seen(camera.x, camera.z, SpaceFlight.SUN, SpaceFlight.SUN_SEEN), settled);
				sunScale = Mth.lerp((float) settled, 1.0F, deepSun(SpaceFlight.SUN.distanceTo(SpaceFlight.homeCentre())));
			}
			sun(buffer, pose, sunWay, sunScale, overUnder((float) sunWay.y, sky, alpha));
			for (int i = 0; i < WORLDS.length; i++) {
				// each light where its world is now on its orbit, as home sees it (the Pale Moon on its month, on the sun's way)
				float[] world = WORLDS[i].clone();
				world[0] = (float) Solar.skyRa(i, level.getOverworldClockTime());
				if (i == ZFighterSpace.MOON) {
					world[1] = 0.0F;
				}
				// (each a little nearer than the next, so two that pass don't flicker; the Pale Moon goes before them all, and the sun)
				world(buffer, pose, i, world, BODY_R - 0.5F * (WORLDS.length - i), c, s, sky, alpha, camera, settled);
			}
			if (alpha > 0) {
				// (once it's fully there the planet is drawn solid, below)
				if (alpha < 255) {
					planet(buffer, pose, slideX, slideZ, sunY, alpha);
				}
				haze(buffer, pose, sunY, fade);
			}
		});
		if (!deep && alpha >= 255) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, solid, (pose, buffer) -> planet(buffer, pose, slideX, slideZ, sunY, alpha));
		}
		if (dark) {
			HollowSky.reef(context, poseStack, camera, level.getGameTime() + partial);
		} else if (other != null) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, solid, (pose, buffer) -> {
				OtherSky.world(buffer, pose, other, camera, level.getGameTime() + partial);
				OtherSky.left(buffer, pose, other, camera, level.getGameTime() + partial);
			});
			FallingWorldClient.deep(context, poseStack, camera, OtherSky.shells(other, camera), 0, alpha);
		} else if (fresh != null) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, solid, (pose, buffer) -> OuterSky.worlds(buffer, pose, camera, level.getGameTime() + partial));
		} else if (over) {
			// (theirs, and one falling on one of them)
			float[] laid = FarShoreSky.shells(camera);
			context.submitNodeCollector().submitCustomGeometry(poseStack, solid, (pose, buffer) -> FarShoreSky.worlds(buffer, pose, camera, laid, level.getGameTime() + partial));
			FallingWorldClient.deep(context, poseStack, camera, laid, laid.length - FallingWorldClient.AT_ONCE, alpha);
		}
		if (deep && !over) {
			// (those out on the rim)
			context.submitNodeCollector().submitCustomGeometry(poseStack, solid, (pose, buffer) -> OuterSky.worlds(buffer, pose, camera, level.getGameTime() + partial));
			// the worlds with only their painted pictures, solid, so nothing behind them shows through
			context.submitNodeCollector().submitCustomGeometry(poseStack, solid, (pose, buffer) -> {
				for (int world = 0; world < FAR_CELLS.length; world++) {
					if (FarMapClient.ready(world) && !LostWorlds.seen(world)) {
						// (Dege's picks) its real land is drawn after the rest (below)
						continue;
					}
					Vec3 centre = SpaceFlight.planet(world);
					ball(buffer, pose, centre, SpaceFlight.radius(world), FAR_CELLS[LostWorlds.seen(world) ? ZFighterSpace.MAW : world], camera, shells[world], alpha, true, spin(world, centre, Solar.ownClock(level, world, clock), partial));
				}
				for (int i = 0; i < POD_WORLDS.length; i++) {
					if (shown[i] >= 255) {
						pod(buffer, pose, i, camera, shells[FAR_CELLS.length + i], shown[i], level, clock, partial);
					}
				}
				// home's picture holds still (Andy: "only its city lights turn"), so flying up still comes out over where you left;
				// once its real land has come it's drawn after the rest (below), its air and lights over it
				if (!HomeMapClient.ready() && !WorldsBurst.apart()) {
					far(buffer, pose, SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), HOME_CELL, camera, shells[HOME_SHELL], alpha, false, true);
				}
			});
			// the worlds falling on them
			FallingWorldClient.deep(context, poseStack, camera, shells, FALLING_SHELL, alpha);
			ParthenonSky.deep(context, poseStack, camera, shells[STAR_SHELL], alpha);
			// (Dege's picks) the far worlds' real land, each on its own map, turning as its painted picture did
			for (int world : FarMap.WORLDS) {
				if (FarMapClient.ready(world) && !LostWorlds.seen(world)) {
					Vec3 centre = SpaceFlight.planet(world);
					double radius = SpaceFlight.radius(world), turned = spin(world, centre, Solar.ownClock(level, world, clock), partial);
					context.submitNodeCollector().order(1).submitCustomGeometry(poseStack, RenderTypes.entityCutout(FarMapClient.id(world)),
						(pose, buffer) -> farLand(buffer, pose, camera, shells[world], centre, radius, turned, alpha));
				}
			}
		}
		if (deep && !over) {
			WorldsBurst.joining(context, poseStack, camera, shells[HOME_SHELL], partial);
		}
		if (keptAlpha > 0) {
			context.submitNodeCollector().order(2).submitCustomGeometry(poseStack, keptAlpha >= 255 ? solid : type,
				(pose, buffer) -> keptPlanet(buffer, pose, near, keptX, keptZ, sunY, keptAlpha));
		}
		if (deep && !over && HomeMapClient.ready() && !WorldsBurst.apart()) {
			// (Dege's picks) home's real land: the map laid on the ball the way flying up and coming down go, then its air and lights
			if (keptAlpha < 255) {
				context.submitNodeCollector().order(1).submitCustomGeometry(poseStack, RenderTypes.entityCutout(HomeMapClient.sheet()),
					(pose, buffer) -> land(buffer, pose, camera, shells[HOME_SHELL], alpha));
			}
			double drift = level.getGameTime() + partial;
			context.submitNodeCollector().order(2).submitCustomGeometry(poseStack, type, (pose, buffer) -> {
				if (ownAlpha > 0) {
					clouds(buffer, pose, camera, shells[HOME_SHELL] - 0.25F, ownAlpha, drift);
				}
				far(buffer, pose, SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), null, camera, shells[HOME_SHELL], alpha, true, true);
				// (Dege's picks) the lights stand on the real towns, lit when it's night at home
				towns(buffer, pose, seenTo(SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), camera), SpaceFlight.homeRadius(), shells[HOME_SHELL] - 0.6F, ownAlpha, Mth.clamp((0.1F - sunY) / 0.3F, 0.0F, 1.0F));
			});
		}
		poseStack.popPose();
	}

	// ---------------------------------------------------------------- the dome and the stars

	/**
	 * The dark round the camera: black all over in deep space (no air anywhere; {@code settled} 1). In the high sky the part over the planet's
	 * edge is as dark as {@code over} (the sky overhead, coming out of the air's blue as you climb) and the part under it as
	 * {@code under} (the planet's own fade, so the Aether's islands show below till it comes up).
	 */
	private static void dome(VertexConsumer buffer, PoseStack.Pose pose, int over, int under, float settled) {
		int rings = 12, segments = 24;
		for (int r = 0; r < rings; r++) {
			// from straight down to straight up
			double e0 = -Math.PI / 2.0 + Math.PI * r / rings, e1 = -Math.PI / 2.0 + Math.PI * (r + 1) / rings;
			int k0 = domeAlpha(e0, over, under) << 24 | domeColour(e0, settled), k1 = domeAlpha(e1, over, under) << 24 | domeColour(e1, settled);
			for (int g = 0; g < segments; g++) {
				double a0 = Math.PI * 2.0 * g / segments, a1 = Math.PI * 2.0 * (g + 1) / segments;
				quad(buffer, pose,
					at(e0, a0, DOME), k0, WHITE_U, WHITE_V,
					at(e0, a1, DOME), k0, WHITE_U, WHITE_V,
					at(e1, a1, DOME), k1, WHITE_U, WHITE_V,
					at(e1, a0, DOME), k1, WHITE_U, WHITE_V);
			}
		}
	}

	/** How dark the dome is at elevation {@code e}: as the sky overhead above the planet's edge, as the planet under it, blended across the edge. */
	private static int domeAlpha(double e, int over, int under) {
		return overUnder((float) Math.sin(e), over, under);
	}

	/** For something on the sky the way {@code y} (the up of a unit vector): {@code over} above the planet's edge, {@code under} below it, blended across it. */
	private static float overUnder(float y, float over, float under) {
		float t = Mth.clamp((float) ((Math.asin(Mth.clamp(y, -1.0F, 1.0F)) + LIMB_DIP) / Math.toRadians(AIR_DEGREES * 0.5)) + 0.5F, 0.0F, 1.0F);
		return Mth.lerp(t, under, Math.max(over, under));
	}

	private static int overUnder(float y, int over, int under) {
		return Math.round(overUnder(y, (float) over, (float) under));
	}

	/** {@code t} clamped to 0 to 1 and eased in and out. */
	private static float ease(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** The dome's colour at elevation {@code e}: the thin blue of the air along the planet's edge, black higher up, and all black once it's {@code settled} (1) into deep space's. */
	private static int domeColour(double e, float settled) {
		double over = e + LIMB_DIP;
		float dark = over <= 0.0 ? 0.0F : (float) Math.sqrt(Math.min(1.0, over / Math.toRadians(AIR_DEGREES)));
		return mix(HORIZON, ZENITH, Math.max(dark, settled));
	}

	private static float[] at(double elevation, double around, float radius) {
		double r = Math.cos(elevation) * radius;
		return new float[] {(float) (Math.cos(around) * r), (float) (Math.sin(elevation) * radius), (float) (Math.sin(around) * r)};
	}

	/** The stars, turned with the sky (round the north-south line, as the sun goes): as bright as {@code over} overhead, {@code under} below the planet's edge. */
	private static void stars(VertexConsumer buffer, PoseStack.Pose pose, float c, float s, float over, float under) {
		for (float[] star : STAR_DIRS) {
			float x = star[0] * c - star[1] * s, y = star[0] * s + star[1] * c, z = star[2];
			float size = STAR_MIN + (STAR_MAX - STAR_MIN) * star[3];
			int light = Math.round(overUnder(y, 255.0F * over, 255.0F * under) * (0.45F + 0.55F * star[3]));
			if (light <= 0) {
				continue;
			}
			billboard(buffer, pose, x * STAR_R, y * STAR_R, z * STAR_R, size, light << 24 | 0xFFFFFF, WHITE_U, WHITE_V, WHITE_U, WHITE_V);
		}
	}

	// ---------------------------------------------------------------- the sun and the worlds

	/** The sun, out the way {@code dir} (unit), {@code scale} times its size over home. */
	private static void sun(VertexConsumer buffer, PoseStack.Pose pose, Vec3 dir, float scale, int alpha) {
		float u0 = 48.0F / 64.0F, v0 = 16.0F / 64.0F, u1 = 64.0F / 64.0F, v1 = 32.0F / 64.0F;
		float x = (float) dir.x, y = (float) dir.y, z = (float) dir.z, size = SUN_SIZE * scale;
		// no air to soften it: a tight white glare, spikes across it, then the disc
		float far = BODY_R + 1.0F, mid = BODY_R + 0.8F;
		billboard(buffer, pose, x * far, y * far, z * far, size * 3.0F, (alpha / 8) << 24 | 0xFFFFFF, WHITE_U, WHITE_V, WHITE_U, WHITE_V);
		billboard(buffer, pose, x * mid, y * mid, z * mid, size * 1.6F, (alpha / 2) << 24 | 0xFFFFFF, WHITE_U, WHITE_V, WHITE_U, WHITE_V);
		glare(buffer, pose, dir, scale, alpha);
		billboard(buffer, pose, x * BODY_R, y * BODY_R, z * BODY_R, size * 1.15F, alpha << 24 | 0xFFFFFF, u0, v0, u1, v1);
	}

	/** Two thin spikes of glare crossing the sun (out the way {@code dir}): one across the sky's turning plane (z), one along it. */
	private static void glare(VertexConsumer buffer, PoseStack.Pose pose, Vec3 dir, float scale, int alpha) {
		float reach = BODY_R + 0.5F;
		float cx = (float) dir.x * reach, cy = (float) dir.y * reach, cz = (float) dir.z * reach;
		// square to the sun's direction (for a sun on the turning plane: z, and along the plane)
		Vec3 first = Math.abs(dir.z) < 0.9 ? new Vec3(0.0, 0.0, 1.0) : new Vec3(1.0, 0.0, 0.0);
		first = first.subtract(dir.scale(first.dot(dir))).normalize();
		Vec3 second = dir.cross(first);
		float[][] axes = {{(float) first.x, (float) first.y, (float) first.z}, {(float) second.x, (float) second.y, (float) second.z}};
		float longest = GLARE_LONG * scale;
		int k = (alpha * 3 / 4) << 24 | 0xFFFFFF, edge = 0x00FFFFFF;
		for (int i = 0; i < 2; i++) {
			float[] a = axes[i], b = axes[1 - i];
			float lx = a[0] * longest, ly = a[1] * longest, lz = a[2] * longest;
			float tx = b[0] * GLARE_THIN, ty = b[1] * GLARE_THIN, tz = b[2] * GLARE_THIN;
			float[] mid0 = {cx - tx, cy - ty, cz - tz}, mid1 = {cx + tx, cy + ty, cz + tz};
			float[] tipA = {cx + lx, cy + ly, cz + lz}, tipB = {cx - lx, cy - ly, cz - lz};
			// each half fades from the middle out to its tip
			quad(buffer, pose, mid0, k, WHITE_U, WHITE_V, mid1, k, WHITE_U, WHITE_V, tipA, edge, WHITE_U, WHITE_V, tipA, edge, WHITE_U, WHITE_V);
			quad(buffer, pose, mid1, k, WHITE_U, WHITE_V, mid0, k, WHITE_U, WHITE_V, tipB, edge, WHITE_U, WHITE_V, tipB, edge, WHITE_U, WHITE_V);
		}
	}

	/** How big the sun is in deep space {@code off} (blocks) from it, against its size in the high sky. */
	private static float deepSun(double off) {
		return DEEP_SUN_SCALE * Mth.clamp((float) (Solar.HOME_ORBIT * Solar.SCALE / Math.max(1.0, off)), SUN_LEAST, SUN_MOST);
	}

	/** World {@code index} in home's high sky; {@code settled} (0 to 1) of the way to where, how big and how lit deep space has it. */
	private static void world(VertexConsumer buffer, PoseStack.Pose pose, int index, float[] world, float at, float c, float s, int over, int under, Vec3 camera, double settled) {
		double ra = Math.toRadians(world[0]), dec = Math.toRadians(world[1]);
		float x0 = (float) (Math.cos(dec) * Math.sin(ra)), y0 = (float) (Math.cos(dec) * Math.cos(ra)), z0 = (float) Math.sin(dec);
		Vec3 way = new Vec3(x0 * c - y0 * s, x0 * s + y0 * c, z0);
		if (index == ZFighterSpace.MOON && Minecraft.getInstance().level != null) {
			way = MoonDrift.seen(Minecraft.getInstance().level, way.normalize());
		}
		float size = world[2] * 0.5F;
		int light = 0xFFFFFF;
		if (settled > 0.0) {
			Vec3 centre = SpaceFlight.planet(index);
			double radius = SpaceFlight.radius(index);
			Vec3 from = SpaceView.off(SpaceView.facing(camera.x, camera.z, centre, radius));
			way = SpaceView.between(way.normalize(), SpaceView.seen(camera.x, camera.z, centre, radius), settled);
			// (the picture's paint stops short of its corners, as the ball's does)
			size = Mth.lerp((float) settled, size, (float) (2.0 * at * Math.tan(SpaceView.halfWidth(centre, radius, from)) / BALL_RIM));
			// as much of it lit as faces the sun
			float phase = (float) (0.5 + 0.5 * from.subtract(centre).normalize().dot(sunFrom(centre)));
			light = mix(0xFFFFFF, mix(NIGHT_SIDE, 0xFFFFFF, phase), (float) settled);
		}
		int alpha = overUnder((float) way.y, over, under);
		if (alpha <= 0) {
			return;
		}
		float u0 = world[3] * 16.0F / 64.0F, v0 = world[4] * 16.0F / 64.0F;
		billboard(buffer, pose, (float) way.x * at, (float) way.y * at, (float) way.z * at, size, alpha << 24 | light, u0, v0, u0 + 0.25F, v0 + 0.25F);
	}

	/** World {@code i} of {@link #POD_WORLDS} as its ball, {@code alpha} of it showing. The blue giant is a star: it shines, not lit. */
	private static void pod(VertexConsumer buffer, PoseStack.Pose pose, int i, Vec3 camera, float at, int alpha, ClientLevel level, long clock, float partial) {
		Vec3 centre = SpaceFlight.centre(POD_WORLDS[i]);
		if (centre != null) {
			ball(buffer, pose, centre, SpaceFlight.size(POD_WORLDS[i]), LostWorlds.seen(POD_WORLDS[i]) ? FAR_CELLS[ZFighterSpace.MAW] : POD_CELLS[i], camera, at, alpha, POD_WORLDS[i] != ZFighterSpace.GIANT,
				spin(POD_WORLDS[i], centre, Solar.ownClock(level, POD_WORLDS[i], clock), partial));
		}
	}

	/**
	 * Home of {@code radius} hanging at {@code centre} in deep space, as seen from {@code camera}, as its painted picture (till its
	 * real land comes) or only its air: as big on the sky as it looks from there ({@link #seenTo}), so it grows as you near it. Laid on
	 * the sky round the camera in a curved grid ({@link #FAR_GRID}), so however much of the view it fills it stays inside the dome,
	 * with its air glowing round its edge. A {@code lit} world is lit from deep space's sun ({@link SpaceFlight#SUN}): a day half, a
	 * night half by starlight, and a soft line between ({@link #lit}).
	 */
	private static void far(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, double radius, int @Nullable [] cell, Vec3 camera, float at, int alpha,
		boolean air, boolean lit) {
		Disc disc = homeDisc(camera, at);
		Vec3 to = disc.to(), n = disc.n(), side = disc.side(), up = disc.up(), sun = sunFrom(centre);
		double half = disc.half(), reach = Math.tan(half);
		if (air) {
			halo(buffer, pose, n, side, up, half, at - 0.5F, alpha);
		}
		if (cell == null) {
			// (the air alone: the world itself is drawn elsewhere)
			return;
		}
		float u0 = cell[0] * 16.0F / 64.0F, v0 = cell[1] * 16.0F / 64.0F, cellUv = 0.25F;
		// each corner of the grid takes the light of the part of the ball under it, so the line from day to night runs smooth
		int[][] k = new int[FAR_GRID + 1][FAR_GRID + 1];
		for (int i = 0; i <= FAR_GRID; i++) {
			for (int j = 0; j <= FAR_GRID; j++) {
				double a = out(half, 2.0 * i / FAR_GRID - 1.0), b = out(half, 1.0 - 2.0 * j / FAR_GRID);
				float light = lit ? lit(n.add(side.scale(a)).add(up.scale(b)).normalize(), to, radius, sun) : 1.0F;
				k[i][j] = alpha << 24 | mix(NIGHT_SIDE, 0xFFFFFF, light);
			}
		}
		for (int i = 0; i < FAR_GRID; i++) {
			double a0 = out(half, 2.0 * i / FAR_GRID - 1.0), a1 = out(half, 2.0 * (i + 1) / FAR_GRID - 1.0);
			float ua = u0 + (float) (a0 / reach * 0.5 + 0.5) * cellUv, ub = u0 + (float) (a1 / reach * 0.5 + 0.5) * cellUv;
			for (int j = 0; j < FAR_GRID; j++) {
				double b0 = out(half, 1.0 - 2.0 * j / FAR_GRID), b1 = out(half, 1.0 - 2.0 * (j + 1) / FAR_GRID);
				float va = v0 + (float) (0.5 - b0 / reach * 0.5) * cellUv, vb = v0 + (float) (0.5 - b1 / reach * 0.5) * cellUv;
				quad(buffer, pose,
					onPlane(n, side, up, a0, b0, at), k[i][j], ua, va,
					onPlane(n, side, up, a1, b0, at), k[i + 1][j], ub, va,
					onPlane(n, side, up, a1, b1, at), k[i + 1][j + 1], ub, vb,
					onPlane(n, side, up, a0, b1, at), k[i][j + 1], ua, vb);
			}
		}
	}

	/** A painted world's ball is laid in this many rings out from the middle of its disc, of this many pieces round. */
	static final int BALL_RINGS = 12, BALL_SEGMENTS = 32;
	/** Below this many degrees across its middle (half) a ball is a speck, drawn in a few pieces. */
	static final double BALL_SPECK = 1.5;
	/** How far out across its picture (share of the cell's half-width) a painted world's ball reaches at its rim: inside the round of paint, clear of the empty corners. */
	static final float BALL_RIM = 0.8F;

	/**
	 * A world in deep space that has only its painted picture (one of the six before its real land comes, the Blue Giant,
	 * Solmere), drawn as a whole ball as big as it looks from {@code camera} ({@link #seenTo}). The round picture is
	 * its face, laid straight on the half of the ball that faces out along its turn ({@code turn}, radians, {@link Solar#spin}: the
	 * Pale Moon's face toward home), and the other half is the same picture mirrored, so the two meet along the picture's rim
	 * with no seam, and as the ball turns with its day the picture goes round with it. (The picture used to be slid across a flat
	 * disc as you went round, and slid half way its empty corners met in the middle: Solmere showed cut in half, Andy
	 * 2026-12-24.) A {@code lit} world has a day side and a night side under deep space's sun.
	 */
	private static void ball(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, double radius, int[] cell, Vec3 camera, float shell, int alpha, boolean lit,
		double turn) {
		ball(buffer, pose, centre, radius, (cell[0] + 0.5F) * 16.0F / 64.0F, (cell[1] + 0.5F) * 16.0F / 64.0F, 0.125F * BALL_RIM, 0.125F * BALL_RIM, camera, shell, alpha,
			lit, turn);
	}

	/** The same, of any picture: its disc's middle ({@code midU}, {@code midV}) and how far it reaches from there across and up. */
	static void ball(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, double radius, float midU, float midV, float spreadU, float spreadV,
		Vec3 camera, float shell, int alpha, boolean lit, double turn) {
		ball(buffer, pose, centre, radius, midU, midV, spreadU, spreadV, camera, shell, alpha, lit, turn, NIGHT_SIDE);
	}

	/** The same, its night side no darker than {@code night} (rgb its picture is tinted to). */
	static void ball(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, double radius, float midU, float midV, float spreadU, float spreadV,
		Vec3 camera, float shell, int alpha, boolean lit, double turn, int night) {
		Disc disc = disc(centre, radius, camera, shell);
		if (disc.to().length() <= radius) {
			return;
		}
		Vec3 sun = sunFrom(centre);
		int dark = night == NIGHT_SIDE ? night(disc.half()) : night;
		double c = Math.cos(turn), s = Math.sin(turn);
		// a speck needs few pieces
		int rings = disc.half() < Math.toRadians(BALL_SPECK) ? 3 : BALL_RINGS, segments = disc.half() < Math.toRadians(BALL_SPECK) ? 8 : BALL_SEGMENTS;
		float[][][] at = new float[rings + 1][segments + 1][];
		int[][] colour = new int[rings + 1][segments + 1];
		float[][][] uv = new float[rings + 1][segments + 1][];
		for (int r = 0; r <= rings; r++) {
			double out = out(disc.half(), Math.sin(Math.PI / 2.0 * r / rings));
			for (int g = 0; g <= segments; g++) {
				double round = Math.PI * 2.0 * g / segments;
				double a = out * Math.cos(round), b = out * Math.sin(round);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = surface(look, disc.to(), radius);
				double length = normal.length();
				Vec3 facing = length < 1.0E-6 ? disc.n().scale(-1.0) : normal.scale(1.0 / length);
				at[r][g] = onPlane(disc.n(), disc.side(), disc.up(), a, b, disc.at());
				colour[r][g] = alpha << 24 | (lit ? mix(dark, 0xFFFFFF, litFacing(facing, sun)) : 0xFFFFFF);
				// the ball's own way round (turned back by its turn): the picture straight on across its face, x across and up up the
				// picture; the back half the same, mirrored front to back
				double across = facing.x * c - facing.z * s;
				uv[r][g] = new float[] {midU + (float) across * spreadU, midV - (float) facing.y * spreadV};
			}
		}
		for (int r = 0; r < rings; r++) {
			for (int g = 0; g < segments; g++) {
				quad(buffer, pose,
					at[r][g], colour[r][g], uv[r][g][0], uv[r][g][1],
					at[r][g + 1], colour[r][g + 1], uv[r][g + 1][0], uv[r][g + 1][1],
					at[r + 1][g + 1], colour[r + 1][g + 1], uv[r + 1][g + 1][0], uv[r + 1][g + 1][1],
					at[r + 1][g], colour[r + 1][g], uv[r + 1][g][0], uv[r + 1][g][1]);
			}
		}
	}

	/**
	 * How lit (0 night to 1 day) the part of a ball of {@code radius} at {@code to} (from the camera) is that the look
	 * {@code look} (unit) falls on: where the look meets its face, or past its edge, the edge nearest the look.
	 */
	static float lit(Vec3 look, Vec3 to, double radius, Vec3 sun) {
		Vec3 normal = surface(look, to, radius);
		double length = normal.length();
		if (length < 1.0E-6) {
			return 1.0F;
		}
		return litFacing(normal.scale(1.0 / length), sun);
	}

	/** {@code rgb} on the part of home facing {@code facing}, warmed by the sunset where the day meets the night. */
	private static int sunset(int rgb, Vec3 facing, Vec3 sunWay) {
		double sun = facing.dot(sunWay);
		float band = (float) Mth.clamp(1.0 - Math.abs(sun + SUNSET_WIDE * 0.25) / SUNSET_WIDE, 0.0, 1.0);
		return band <= 0.0F ? rgb : mix(rgb, SUNSET_RGB, band * band * SUNSET_MOST * sunsetShare);
	}

	/** The night side of a world {@code half} (radians) wide in the view: starlight, and close on it enough to see what you're coming down on. */
	private static int night(double half) {
		return mix(NIGHT_SIDE, NIGHT_NEAR, ease(((float) Math.toDegrees(half) - NIGHT_LIFT_FROM) / (NIGHT_LIFTED - NIGHT_LIFT_FROM)));
	}

	/** The light on the part of a world in deep space that faces {@code facing} (a unit vector out from its middle). */
	private static float litFacing(Vec3 facing, Vec3 sun) {
		return (float) Mth.clamp((facing.dot(sun) + TWILIGHT) / (2.0 * TWILIGHT), 0.0, 1.0);
	}

	/** The way to the sun from {@code centre} in deep space (a unit vector). */
	static Vec3 sunFrom(Vec3 centre) {
		Vec3 way = FarShore.sun(centre).subtract(centre);
		return way.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : way.normalize();
	}

	/** The way to the sun from home's middle now. */
	static Vec3 homeSun() {
		return sunFrom(SpaceFlight.homeCentre());
	}

	/**
	 * Out from the middle of a world {@code to} away (radius {@code radius}), the way to the part of it seen along {@code look}
	 * (not of length one): where the look meets it, or, past its edge, the part of its edge nearest the look.
	 */
	static Vec3 surface(Vec3 look, Vec3 to, double radius) {
		double along = look.dot(to);
		Vec3 nearest = look.scale(along).subtract(to);
		double miss = nearest.lengthSqr();
		return miss < radius * radius && along > 0.0 ? look.scale(along - Math.sqrt(radius * radius - miss)).subtract(to) : nearest;
	}

	/**
	 * (Andy, 2026-12-24: "the planets should get larger as you approach, the planetary approach effect is spoiled when it looks
	 * barely bigger than the player even as they are supposed to be entering orbit") How far each world looks from deep space:
	 * the worlds are small beside the gulfs between them (Solmere is 80 blocks across its middle), so as you close on one the
	 * last stretch is drawn shortened ({@link SpaceView#seenTo}), and it swells to fill the view as you reach its air. Far off it looks
	 * about as far as it is; it touches you where it really does.
	 */
	static Vec3 seenTo(Vec3 centre, double radius, Vec3 camera) {
		return SpaceView.seenTo(centre, radius, camera);
	}

	/** A world in deep space as seen from the camera: the way to it, how wide it looks, the plane square to the view, and how far out it's laid. */
	record Disc(Vec3 to, double half, Vec3 n, Vec3 side, Vec3 up, float at) {
	}

	/**
	 * How far out each world is laid this frame (blocks, {@link #FAR_NEAR}), in the order of {@link #SHELLS}: the one that would hide
	 * the others nearest. Ordered by how far off it is less its size (the squares of both), which for balls that don't touch is
	 * always the order they hide each other in.
	 */
	private static float[] shells(Vec3 camera) {
		double[] far = new double[SHELLS];
		for (int world = 0; world < FAR_CELLS.length; world++) {
			far[world] = depth(SpaceFlight.planet(world), SpaceFlight.radius(world), camera);
		}
		for (int i = 0; i < POD_WORLDS.length; i++) {
			far[FAR_CELLS.length + i] = depth(SpaceFlight.centre(POD_WORLDS[i]), SpaceFlight.size(POD_WORLDS[i]), camera);
		}
		far[HOME_SHELL] = depth(SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), camera);
		FallingWorldClient.far(camera, far, FALLING_SHELL);
		far[STAR_SHELL] = ParthenonSky.far(camera);
		float[] shells = new float[SHELLS];
		float step = (BODY_R - 0.5F - FAR_NEAR) / (SHELLS - 1);
		for (int i = 0; i < SHELLS; i++) {
			int nearer = 0;
			for (int j = 0; j < SHELLS; j++) {
				if (far[j] < far[i] || far[j] == far[i] && j < i) {
					nearer++;
				}
			}
			shells[i] = FAR_NEAR + step * nearer;
		}
		return shells;
	}

	private static double depth(@Nullable Vec3 centre, double radius, Vec3 camera) {
		return centre == null ? Double.MAX_VALUE : centre.distanceToSqr(camera) - radius * radius;
	}

	/** {@code share} (0 to 1) of the way from a disc's middle to its rim, {@code half} (radians) out, on the plane one block off: even steps on the sky, however wide it is, so no piece of it cuts inward. */
	static double out(double half, double share) {
		return Math.tan(half * share);
	}

	/** The widest home's disc may be this frame (radians, half; {@link #HIGH_HALF}), and how much of its sunset shows. */
	private static double homeMost = Math.toRadians(FAR_MOST_DEGREES);
	private static float sunsetShare = 1.0F;
	/** How far the high sky's land had slid when last seen, and where from home's middle deep space was come out into since (null: not out there). */
	private static double slidX, slidZ;
	private static @Nullable Vec3 leftAt;
	/** Where it had slid to when last seen from deep space, whether it showed there, and how far that is from where the high sky alone would have it. */
	private static double cameX, cameZ, slipX, slipZ;
	private static boolean cameKept;

	/** Home's disc ({@link #disc}), as wide as it may be now. */
	private static Disc homeDisc(Vec3 camera, float at) {
		return disc(SpaceFlight.homeCentre(), SpaceFlight.homeRadius(), camera, at, homeMost);
	}

	static Disc disc(Vec3 centre, double radius, Vec3 camera, float at) {
		return disc(centre, radius, camera, at, Math.toRadians(FAR_MOST_DEGREES));
	}

	private static Disc disc(Vec3 centre, double radius, Vec3 camera, float at, double most) {
		Vec3 to = seenTo(centre, radius, camera);
		double seen = Math.max(to.length(), 1.0E-3);
		double half = Math.min(Math.asin(Math.min(0.999, radius / Math.max(seen, radius))), most);
		// at least a speck, however far
		half = Math.max(half, Math.atan(0.3 / BODY_R));
		Vec3 n = to.scale(1.0 / seen);
		Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 up = side.cross(n).normalize();
		return new Disc(to, half, n, side, up, at);
	}

	/**
	 * Home's real land ({@link HomeMapClient}): its disc as seen, in rings out from the middle (closer together toward the edge,
	 * where the ball curves away), each point placed on the map and lit by the part of the ball under it. The map is the ball's
	 * top seen from above, so the land lies the way flying up and coming down go; a piece of the underside is all deep ocean.
	 */
	private static void land(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float shell, int alpha) {
		double radius = SpaceFlight.homeRadius();
		Disc disc = homeDisc(camera, shell);
		Vec3 sun = homeSun();
		int dark = night(disc.half());
		if (disc.to().length() <= radius) {
			return;
		}
		float[][][] at = new float[LAND_RINGS + 1][LAND_SEGMENTS + 1][];
		int[][] colour = new int[LAND_RINGS + 1][LAND_SEGMENTS + 1];
		float[][][] uv = new float[LAND_RINGS + 1][LAND_SEGMENTS + 1][];
		boolean[][] under = new boolean[LAND_RINGS + 1][LAND_SEGMENTS + 1];
		for (int r = 0; r <= LAND_RINGS; r++) {
			double out = out(disc.half(), Math.sin(Math.PI / 2.0 * r / LAND_RINGS));
			for (int g = 0; g <= LAND_SEGMENTS; g++) {
				double turn = Math.PI * 2.0 * g / LAND_SEGMENTS;
				double a = out * Math.cos(turn), b = out * Math.sin(turn);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = surface(look, disc.to(), radius);
				double length = normal.length();
				Vec3 facing = length < 1.0E-6 ? disc.n().scale(-1.0) : normal.scale(1.0 / length);
				at[r][g] = onPlane(disc.n(), disc.side(), disc.up(), a, b, disc.at());
				colour[r][g] = alpha << 24 | sunset(mix(dark, 0xFFFFFF, litFacing(facing, sun)), facing, sun);
				uv[r][g] = HomeMapClient.uv(facing);
				under[r][g] = facing.y < 0.0;
			}
		}
		float[] deep = {HomeMapClient.DEEP_U, HomeMapClient.DEEP_V};
		for (int r = 0; r < LAND_RINGS; r++) {
			for (int g = 0; g < LAND_SEGMENTS; g++) {
				// a piece that reaches under the ball is all deep ocean, so its corners don't stretch across the map
				boolean sea = under[r][g] || under[r][g + 1] || under[r + 1][g] || under[r + 1][g + 1];
				float[] t0 = sea ? deep : uv[r][g], t1 = sea ? deep : uv[r][g + 1], t2 = sea ? deep : uv[r + 1][g + 1], t3 = sea ? deep : uv[r + 1][g];
				quad(buffer, pose,
					at[r][g], colour[r][g], t0[0], t0[1],
					at[r][g + 1], colour[r][g + 1], t1[0], t1[1],
					at[r + 1][g + 1], colour[r + 1][g + 1], t2[0], t2[1],
					at[r + 1][g], colour[r + 1][g], t3[0], t3[1]);
			}
		}
	}

	/** How far far world {@code world} at {@code centre} has turned (radians, {@link Solar#spin}): 0 for one that doesn't. */
	private static double spin(int world, Vec3 centre, long clock, float partial) {
		Vec3 facing = world == ZFighterSpace.MOON ? SpaceFlight.homeCentre() : world == ZFighterSpace.VERDANT ? SpaceFlight.centre(ZFighterSpace.GIANT) : null;
		Vec3 towards = facing == null ? Vec3.ZERO : facing.subtract(centre);
		double turn = Solar.spin(world, towards.x, towards.z, clock, partial);
		return Double.isNaN(turn) ? 0.0 : turn;
	}

	/**
	 * A far world's real land ({@link FarMapClient}): laid on the same rings as home's, each point placed on its map by the
	 * part of the ball under it, turned back by how far the world has turned ({@code turn}), and lit from deep space's sun.
	 */
	private static void farLand(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float shell, Vec3 centre, double radius, double turn, int alpha) {
		Disc disc = disc(centre, radius, camera, shell);
		if (disc.to().length() <= radius) {
			return;
		}
		Vec3 sun = sunFrom(centre);
		int dark = night(disc.half());
		double c = Math.cos(turn), s = Math.sin(turn);
		float[][][] at = new float[LAND_RINGS + 1][LAND_SEGMENTS + 1][];
		int[][] colour = new int[LAND_RINGS + 1][LAND_SEGMENTS + 1];
		float[][][] uv = new float[LAND_RINGS + 1][LAND_SEGMENTS + 1][];
		for (int r = 0; r <= LAND_RINGS; r++) {
			double out = out(disc.half(), Math.sin(Math.PI / 2.0 * r / LAND_RINGS));
			for (int g = 0; g <= LAND_SEGMENTS; g++) {
				double round = Math.PI * 2.0 * g / LAND_SEGMENTS;
				double a = out * Math.cos(round), b = out * Math.sin(round);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = surface(look, disc.to(), radius);
				double length = normal.length();
				Vec3 facing = length < 1.0E-6 ? disc.n().scale(-1.0) : normal.scale(1.0 / length);
				at[r][g] = onPlane(disc.n(), disc.side(), disc.up(), a, b, disc.at());
				colour[r][g] = alpha << 24 | mix(dark, 0xFFFFFF, litFacing(facing, sun));
				// the ball's own way round: turned back by its turn
				uv[r][g] = FarMapClient.uv(new Vec3(facing.x * c - facing.z * s, facing.y, facing.z * c + facing.x * s));
			}
		}
		for (int r = 0; r < LAND_RINGS; r++) {
			for (int g = 0; g < LAND_SEGMENTS; g++) {
				quad(buffer, pose,
					at[r][g], colour[r][g], uv[r][g][0], uv[r][g][1],
					at[r][g + 1], colour[r][g + 1], uv[r][g + 1][0], uv[r][g + 1][1],
					at[r + 1][g + 1], colour[r + 1][g + 1], uv[r + 1][g + 1][0], uv[r + 1][g + 1][1],
					at[r + 1][g], colour[r + 1][g], uv[r + 1][g][0], uv[r + 1][g][1]);
			}
		}
	}

	/**
	 * Home's city lights: warm points on its night side, on the face toward the camera, turning with home ({@code spin}, radians)
	 * under the still sun. Too small to draw while home is far.
	 */
	/**
	 * The real towns' lights on home's ball ({@link HomeMapClient#towns}): bigger and brighter the bigger the town, shining
	 * when it's {@code night} at home (0 to 1), fainter on the part of the ball the sun lights.
	 */
	private static void towns(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, double radius, float at, int alpha, float night) {
		double distance = to.length();
		if (distance <= radius || night <= 0.0F) {
			return;
		}
		Vec3 sun = homeSun();
		for (float[] town : HomeMapClient.towns()) {
			Vec3 face = new Vec3(town[0], town[1], town[2]);
			Vec3 place = to.add(face.scale(radius));
			double placeDistance = place.length();
			if (face.dot(place) >= 0.0) {
				continue;
			}
			float size = (float) (radius * CITY_SIZE / placeDistance * at * (0.4 + 0.2 * town[3]));
			if (size < 0.02F) {
				continue;
			}
			float glare = 1.0F - 0.7F * litFacing(face, sun);
			Vec3 dir = place.scale(at / placeDistance);
			int light = Math.round(alpha * night * glare * (0.4F + 0.15F * town[3]));
			billboard(buffer, pose, (float) dir.x, (float) dir.y, (float) dir.z, size, light << 24 | CITY_RGB, WHITE_U, WHITE_V, WHITE_U, WHITE_V);
		}
	}

	/**
	 * Home's clouds (Dege's picks): a drifting layer over the land and the underside's ocean, thicker the more it rains or
	 * storms at home ({@link HomeMapClient#cloudCover}). Laid on the same rings as the land, a little nearer, each point as
	 * cloudy as the noise over the part of the ball under it, and lit the same.
	 */
	private static void clouds(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float shell, int alpha, double time) {
		double radius = SpaceFlight.homeRadius();
		Disc disc = homeDisc(camera, shell);
		Vec3 sun = homeSun();
		int dark = night(disc.half());
		if (disc.to().length() <= radius) {
			return;
		}
		float cover = HomeMapClient.cloudCover(), from = 1.0F - cover - CLOUD_EDGE, to = 1.0F - cover + CLOUD_EDGE;
		double turn = time * CLOUD_DRIFT, c = Math.cos(turn), s = Math.sin(turn), change = time * CLOUD_CHANGE;
		float[][][] at = new float[LAND_RINGS + 1][LAND_SEGMENTS + 1][];
		int[][] colour = new int[LAND_RINGS + 1][LAND_SEGMENTS + 1];
		for (int r = 0; r <= LAND_RINGS; r++) {
			double out = out(disc.half(), Math.sin(Math.PI / 2.0 * r / LAND_RINGS));
			for (int g = 0; g <= LAND_SEGMENTS; g++) {
				double round = Math.PI * 2.0 * g / LAND_SEGMENTS;
				double a = out * Math.cos(round), b = out * Math.sin(round);
				Vec3 look = disc.n().add(disc.side().scale(a)).add(disc.up().scale(b)).normalize();
				Vec3 normal = surface(look, disc.to(), radius);
				double length = normal.length();
				Vec3 facing = length < 1.0E-6 ? disc.n().scale(-1.0) : normal.scale(1.0 / length);
				// the layer turned back by its drift, so the clouds move on over the land
				double x = facing.x * c + facing.z * s, z = facing.z * c - facing.x * s;
				float n = cloudNoise(x * CLOUD_SCALE, facing.y * CLOUD_SCALE + change, z * CLOUD_SCALE);
				float thick = Mth.clamp((n - from) / Math.max(to - from, 1.0E-3F), 0.0F, 1.0F);
				thick = thick * thick * (3.0F - 2.0F * thick);
				at[r][g] = onPlane(disc.n(), disc.side(), disc.up(), a, b, disc.at());
				colour[r][g] = Math.round(alpha * 0.9F * thick) << 24 | sunset(mix(dark, 0xFFFFFF, litFacing(facing, sun)), facing, sun);
			}
		}
		for (int r = 0; r < LAND_RINGS; r++) {
			for (int g = 0; g < LAND_SEGMENTS; g++) {
				if ((colour[r][g] | colour[r][g + 1] | colour[r + 1][g] | colour[r + 1][g + 1]) >>> 24 == 0) {
					continue;
				}
				quad(buffer, pose,
					at[r][g], colour[r][g], WHITE_U, WHITE_V,
					at[r][g + 1], colour[r][g + 1], WHITE_U, WHITE_V,
					at[r + 1][g + 1], colour[r + 1][g + 1], WHITE_U, WHITE_V,
					at[r + 1][g], colour[r + 1][g], WHITE_U, WHITE_V);
			}
		}
	}

	/** Smooth noise in three dimensions, about 0 to 1: three layers of value noise, each finer and fainter. */
	static float cloudNoise(double x, double y, double z) {
		float sum = 0.0F, weight = 0.0F, size = 1.0F;
		for (int layer = 0; layer < 3; layer++) {
			sum += size * valueNoise(x, y, z, layer);
			weight += size;
			x *= 2.03;
			y *= 2.03;
			z *= 2.03;
			size *= 0.5F;
		}
		// (layers averaged bunch round the middle: spread back out, so a share of cover is about that share of the ball)
		return Mth.clamp((sum / weight - 0.5F) * 2.4F + 0.5F, 0.0F, 1.0F);
	}

	private static float valueNoise(double x, double y, double z, int seed) {
		int x0 = Mth.floor(x), y0 = Mth.floor(y), z0 = Mth.floor(z);
		float fx = (float) (x - x0), fy = (float) (y - y0), fz = (float) (z - z0);
		fx = fx * fx * (3.0F - 2.0F * fx);
		fy = fy * fy * (3.0F - 2.0F * fy);
		fz = fz * fz * (3.0F - 2.0F * fz);
		float c00 = Mth.lerp(fx, lattice(x0, y0, z0, seed), lattice(x0 + 1, y0, z0, seed));
		float c10 = Mth.lerp(fx, lattice(x0, y0 + 1, z0, seed), lattice(x0 + 1, y0 + 1, z0, seed));
		float c01 = Mth.lerp(fx, lattice(x0, y0, z0 + 1, seed), lattice(x0 + 1, y0, z0 + 1, seed));
		float c11 = Mth.lerp(fx, lattice(x0, y0 + 1, z0 + 1, seed), lattice(x0 + 1, y0 + 1, z0 + 1, seed));
		return Mth.lerp(fz, Mth.lerp(fy, c00, c10), Mth.lerp(fy, c01, c11));
	}

	/** A steady random 0 to 1 for a lattice point. */
	private static float lattice(int x, int y, int z, int seed) {
		int h = x * 374761393 + y * 668265263 + z * 1274126177 + seed * 1442695041;
		h = (h ^ h >>> 13) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 65535.0F;
	}

	private static void cities(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, double radius, float at, double spin, int alpha) {
		double distance = to.length();
		if (distance <= radius) {
			return;
		}
		double c = Math.cos(spin), s = Math.sin(spin);
		Vec3 sun = homeSun();
		for (double[] city : CITY_DIRS) {
			// turned round home's north-south line (up)
			Vec3 face = new Vec3(city[0] * c - city[2] * s, city[1], city[0] * s + city[2] * c);
			Vec3 place = to.add(face.scale(radius));
			double placeDistance = place.length();
			// on the near face only, and in the dark
			double dark = Mth.clamp((-face.dot(sun) - TWILIGHT * 0.5) / TWILIGHT, 0.0, 1.0);
			if (face.dot(place) >= 0.0 || dark <= 0.0) {
				continue;
			}
			float size = (float) (radius * CITY_SIZE / placeDistance * at * (0.6 + 0.4 * city[3]));
			if (size < 0.02F) {
				continue;
			}
			Vec3 dir = place.scale(at / placeDistance);
			int light = Math.round(alpha * (float) (dark * city[3]));
			billboard(buffer, pose, (float) dir.x, (float) dir.y, (float) dir.z, size, light << 24 | CITY_RGB, WHITE_U, WHITE_V, WHITE_U, WHITE_V);
		}
	}

	/** Home's air: a thin pale blue ring just past its edge (angular radius {@code half} round {@code n}), fading outward. */
	private static void halo(VertexConsumer buffer, PoseStack.Pose pose, Vec3 n, Vec3 side, Vec3 up, double half, float at, int alpha) {
		int segments = 48;
		double in = Math.tan(half * 0.97), out = Math.tan(Math.min(half * (1.0 + HOME_AIR * 2.0), Math.toRadians(88.0)));
		int glow = (alpha * 3 / 4) << 24;
		Vec3 sun = homeSun();
		// a little nearer than the world itself, so its inner edge lies over the rim; warmed where the rim crosses home's sunset
		for (int g = 0; g < segments; g++) {
			double t0 = Math.PI * 2.0 * g / segments, t1 = Math.PI * 2.0 * (g + 1) / segments;
			double c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
			int rim0 = sunset(HAZE, side.scale(c0).add(up.scale(s0)), sun), rim1 = sunset(HAZE, side.scale(c1).add(up.scale(s1)), sun);
			quad(buffer, pose,
				onPlane(n, side, up, c0 * in, s0 * in, at), glow | rim0, WHITE_U, WHITE_V,
				onPlane(n, side, up, c1 * in, s1 * in, at), glow | rim1, WHITE_U, WHITE_V,
				onPlane(n, side, up, c1 * out, s1 * out, at), rim1, WHITE_U, WHITE_V,
				onPlane(n, side, up, c0 * out, s0 * out, at), rim0, WHITE_U, WHITE_V);
		}
	}

	/** The point (a, b) on the plane square to {@code n} one block out from the camera, put on the sky {@code at} blocks out. */
	static float[] onPlane(Vec3 n, Vec3 side, Vec3 up, double a, double b, float at) {
		return onSky((float) (n.x + side.x * a + up.x * b), (float) (n.y + side.y * a + up.y * b), (float) (n.z + side.z * a + up.z * b), at);
	}

	// ---------------------------------------------------------------- the planet below

	/**
	 * How far under the camera the planet's face is (blocks at its scale; it grows as you climb), the horizontal reach of its edge as
	 * seen from the camera, its height there, and how far below level it lies (radians). Worked out each frame ({@link #curve}).
	 */
	private static float down = PLANET_DOWN, LIMB_REACH, LIMB_Y, LIMB_DIP;

	static {
		curve(PLANET_DOWN);
	}

	/** The planet lies {@code planetDown} under the camera: where its edge falls. */
	private static void curve(float planetDown) {
		down = planetDown;
		float out = PLANET_R + down;
		float cos = PLANET_R / out;
		LIMB_REACH = PLANET_R * (float) Math.sqrt(1.0 - cos * cos);
		LIMB_Y = -out + PLANET_R * cos;
		LIMB_DIP = (float) Math.atan2(-LIMB_Y, LIMB_REACH);
	}

	/** The point of the planet's face under the camera at (x, z) (the reach clamped to its edge), put on the sky at {@link #planetAt}. */
	private static float[] ground(float x, float z) {
		float reach = (float) Math.sqrt(x * x + z * z);
		if (reach > LIMB_REACH) {
			x *= LIMB_REACH / reach;
			z *= LIMB_REACH / reach;
			reach = LIMB_REACH;
		}
		float y = -(PLANET_R + down) + (float) Math.sqrt(PLANET_R * PLANET_R - reach * reach);
		float[] p = onSky(x, y, z, planetAt);
		return axes == null ? p : new float[] {
			(float) (axes[0].x * p[0] + axes[1].x * p[1] + axes[2].x * p[2]),
			(float) (axes[0].y * p[0] + axes[1].y * p[1] + axes[2].y * p[2]),
			(float) (axes[0].z * p[0] + axes[1].z * p[1] + axes[2].z * p[2])};
	}

	/** Where the high sky's planet is laid (blocks out), and the way its own x, up and z point (null: as the world's). */
	private static float planetAt = PLANET_AT;
	private static Vec3 @Nullable [] axes;

	/**
	 * The high sky's planet laid over home's {@code disc} in deep space: the same ball, seen from as far over it as makes it that wide,
	 * under you whichever way that is.
	 */
	private static void keptPlanet(VertexConsumer buffer, PoseStack.Pose pose, Disc disc, double slideX, double slideZ, float sunY, int alpha) {
		Vec3 up = disc.n().scale(-1.0);
		axes = SpaceView.axes(up);
		planetAt = disc.at();
		curve((float) (PLANET_R * (1.0 / Math.sin(disc.half()) - 1.0)));
		try {
			planet(buffer, pose, slideX, slideZ, sunY, alpha);
		} finally {
			axes = null;
			planetAt = PLANET_AT;
		}
	}

	/** The direction of (x, y, z) from the camera, {@code at} blocks out. */
	private static float[] onSky(float x, float y, float z, float at) {
		float length = (float) Math.sqrt(x * x + y * y + z * z);
		return length < 1.0E-4F ? new float[] {0.0F, -at, 0.0F} : new float[] {x / length * at, y / length * at, z / length * at};
	}

	private static void planet(VertexConsumer buffer, PoseStack.Pose pose, double slideX, double slideZ, float sunY, int alpha) {
		// lit on the day side: dim at night, never black (the moonlight, the cities)
		float light = 0.3F + 0.7F * Mth.clamp(sunY * 1.6F + 0.4F, 0.0F, 1.0F);
		int grey = Math.round(255.0F * light);
		int colour = alpha << 24 | grey << 16 | grey << 8 | grey;
		// the surface is laid in cells of a fixed grid that slides under you: whole cells move the texture, the rest moves the grid
		double cellsX = slideX / CELL, cellsZ = slideZ / CELL;
		int whole = (int) Math.floor(cellsX), wholeZ = (int) Math.floor(cellsZ);
		float fracX = (float) (cellsX - whole) * CELL, fracZ = (float) (cellsZ - wholeZ) * CELL;
		int per = Math.round(TILE / CELL);
		int span = (int) Math.ceil(LIMB_REACH / CELL) + 1;
		float cellUv = 32.0F / 64.0F / per;
		float limb = LIMB_REACH * LIMB_REACH;
		for (int i = -span; i < span; i++) {
			for (int j = -span; j < span; j++) {
				float x0 = i * CELL - fracX, x1 = x0 + CELL, z0 = j * CELL - fracZ, z1 = z0 + CELL;
				// wholly past the edge: nothing of it shows
				float nx = Mth.clamp(0.0F, x0, x1), nz = Mth.clamp(0.0F, z0, z1);
				if (nx * nx + nz * nz >= limb) {
					continue;
				}
				int ti = Math.floorMod(i + whole, per), tj = Math.floorMod(j + wholeZ, per);
				float u0 = ti * cellUv, u1 = u0 + cellUv, v0 = tj * cellUv, v1 = v0 + cellUv;
				float fx = Math.max(Math.abs(x0), Math.abs(x1)), fz = Math.max(Math.abs(z0), Math.abs(z1));
				if (fx * fx + fz * fz <= limb) {
					quad(buffer, pose,
						ground(x0, z0), colour, u0, v0,
						ground(x1, z0), colour, u1, v0,
						ground(x1, z1), colour, u1, v1,
						ground(x0, z1), colour, u0, v1);
					continue;
				}
				// across the edge: only the part of the cell inside it, so no two cells ever lie over each other there (they used to be
				// squashed onto the edge, overlapping, and flickered in and out as they slid past)
				float[][] inside = clipToLimb(new float[][] {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}});
				for (int k = 1; k + 1 < inside.length; k++) {
					float[] a = inside[0], b = inside[k], d = inside[k + 1];
					float ua = u0 + (a[0] - x0) / CELL * cellUv, va = v0 + (a[1] - z0) / CELL * cellUv;
					float ub = u0 + (b[0] - x0) / CELL * cellUv, vb = v0 + (b[1] - z0) / CELL * cellUv;
					float ud = u0 + (d[0] - x0) / CELL * cellUv, vd = v0 + (d[1] - z0) / CELL * cellUv;
					float[] pa = ground(a[0], a[1]), pb = ground(b[0], b[1]), pd = ground(d[0], d[1]);
					quad(buffer, pose, pa, colour, ua, va, pb, colour, ub, vb, pd, colour, ud, vd, pd, colour, ud, vd);
				}
			}
		}
	}

	/** The planet's edge as a many-sided figure, for cutting the cells that cross it ({@link #clipToLimb}). */
	private static final int LIMB_SIDES = 96;

	/**
	 * The part of the flat figure {@code shape} (x, z corners in order, its outline convex, the planet's middle outside it) inside
	 * the planet's edge, the edge taken as a figure of {@link #LIMB_SIDES} sides just inside it: convex too, so it can be drawn as
	 * a fan from its first corner. Only the sides of the edge facing the figure can cut it, so only those are tried.
	 */
	private static float[][] clipToLimb(float[][] shape) {
		java.util.List<float[]> out = new java.util.ArrayList<>(java.util.Arrays.asList(shape));
		float reach = LIMB_REACH * 0.999F;
		double step = Math.PI * 2.0 / LIMB_SIDES, mx = 0.0, mz = 0.0;
		for (float[] corner : shape) {
			mx += corner[0];
			mz += corner[1];
		}
		double middle = Math.atan2(mz, mx), most = 0.0;
		for (float[] corner : shape) {
			most = Math.max(most, Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(corner[1], corner[0]) - middle))));
		}
		most = Math.toRadians(most) + step;
		int first = Mth.floor((middle - most) / step), last = Mth.ceil((middle + most) / step);
		for (int each = first; each <= last && !out.isEmpty(); each++) {
			int side = Math.floorMod(each, LIMB_SIDES);
			double t0 = step * side, t1 = step * (side + 1);
			float ax = (float) Math.cos(t0) * reach, az = (float) Math.sin(t0) * reach;
			float bx = (float) Math.cos(t1) * reach, bz = (float) Math.sin(t1) * reach;
			java.util.List<float[]> in = out;
			out = new java.util.ArrayList<>();
			for (int k = 0; k < in.size(); k++) {
				float[] p = in.get(k), q = in.get((k + 1) % in.size());
				// inside is to the left of a to b (the figure runs round anticlockwise)
				float sp = (bx - ax) * (p[1] - az) - (bz - az) * (p[0] - ax), sq = (bx - ax) * (q[1] - az) - (bz - az) * (q[0] - ax);
				if (sp >= 0.0F) {
					out.add(p);
				}
				if (sp >= 0.0F != sq >= 0.0F) {
					float t = sp / (sp - sq);
					out.add(new float[] {p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t});
				}
			}
		}
		return out.toArray(new float[0][]);
	}

	/** The air along the planet's edge: a thin blue glow standing up from the curve, brighter on the day side. */
	private static void haze(VertexConsumer buffer, PoseStack.Pose pose, float sunY, float fade) {
		int segments = 48;
		float day = 0.45F + 0.55F * Mth.clamp(sunY + 0.5F, 0.0F, 1.0F);
		int inner = Math.round(200.0F * fade * day) << 24 | HAZE, outer = HAZE;
		float in = LIMB_REACH * 0.985F, out = LIMB_REACH * 1.01F;
		for (int g = 0; g < segments; g++) {
			double a0 = Math.PI * 2.0 * g / segments, a1 = Math.PI * 2.0 * (g + 1) / segments;
			float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
			// just nearer than the planet, so it lies over its edge
			float at = PLANET_AT - 0.5F;
			quad(buffer, pose,
				onSky(c0 * in, LIMB_Y, s0 * in, at), inner, WHITE_U, WHITE_V,
				onSky(c1 * in, LIMB_Y, s1 * in, at), inner, WHITE_U, WHITE_V,
				onSky(c1 * out, LIMB_Y + HAZE_HIGH, s1 * out, at), outer, WHITE_U, WHITE_V,
				onSky(c0 * out, LIMB_Y + HAZE_HIGH, s0 * out, at), outer, WHITE_U, WHITE_V);
		}
	}

	// ---------------------------------------------------------------- drawing

	/** A square {@code size} across at (x, y, z), turned to face the camera (at the origin). */
	static void billboard(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float size, int colour, float u0, float v0,
		float u1, float v1) {
		Vec3 n = new Vec3(x, y, z).normalize();
		Vec3 side = Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : n.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 up = side.cross(n).normalize();
		float h = size * 0.5F;
		float sx = (float) side.x * h, sy = (float) side.y * h, sz = (float) side.z * h;
		float ux = (float) up.x * h, uy = (float) up.y * h, uz = (float) up.z * h;
		quad(buffer, pose,
			new float[] {x - sx + ux, y - sy + uy, z - sz + uz}, colour, u0, v0,
			new float[] {x + sx + ux, y + sy + uy, z + sz + uz}, colour, u1, v0,
			new float[] {x + sx - ux, y + sy - uy, z + sz - uz}, colour, u1, v1,
			new float[] {x - sx - ux, y - sy - uy, z - sz - uz}, colour, u0, v1);
	}

	/**
	 * One quad, turned to face the camera (at the middle of all of this). Drawn once: the game shows such quads from either side but
	 * lights the two sides differently, so one drawn both ways round flickers bright and dark against itself. What's see-through is
	 * made as thick as the two layers it used to be.
	 */
	static void quad(VertexConsumer buffer, PoseStack.Pose pose, float[] p0, int k0, float u0, float v0, float[] p1, int k1, float u1, float v1,
		float[] p2, int k2, float u2, float v2, float[] p3, int k3, float u3, float v3) {
		if (faces(p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2])) {
			vertex(buffer, pose, p0, k0, u0, v0);
			vertex(buffer, pose, p1, k1, u1, v1);
			vertex(buffer, pose, p2, k2, u2, v2);
			vertex(buffer, pose, p3, k3, u3, v3);
		} else {
			vertex(buffer, pose, p3, k3, u3, v3);
			vertex(buffer, pose, p2, k2, u2, v2);
			vertex(buffer, pose, p1, k1, u1, v1);
			vertex(buffer, pose, p0, k0, u0, v0);
		}
	}

	/** Whether the quad of these four corners, in this order, shows its front to the camera (at the middle of all of this). */
	static boolean faces(double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3) {
		double ax = x2 - x0, ay = y2 - y0, az = z2 - z0, bx = x3 - x1, by = y3 - y1, bz = z3 - z1;
		return (ay * bz - az * by) * (x0 + x2) + (az * bx - ax * bz) * (y0 + y2) + (ax * by - ay * bx) * (z0 + z2) <= 0.0;
	}

	/** {@code argb} as thick as two layers of it. */
	private static int twice(int argb) {
		int alpha = argb >>> 24, clear = 255 - alpha;
		return 255 - clear * clear / 255 << 24 | argb & 0xFFFFFF;
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float[] p, int colour, float u, float v) {
		buffer.addVertex(pose, p[0], p[1], p[2]).setColor(twice(colour)).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	static int mix(int from, int to, float t) {
		int r = (int) Mth.lerp(t, from >> 16 & 0xFF, to >> 16 & 0xFF);
		int g = (int) Mth.lerp(t, from >> 8 & 0xFF, to >> 8 & 0xFF);
		int b = (int) Mth.lerp(t, from & 0xFF, to & 0xFF);
		return r << 16 | g << 8 | b;
	}
}
