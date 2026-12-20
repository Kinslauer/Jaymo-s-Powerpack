package com.jaymoskingdoms.client.films;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.HandsOff;
import com.jaymoskingdoms.client.MapBand;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.client.music.SceneMusic;
import com.jaymoskingdoms.films.PlaceIntros;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A place's entrance ({@link PlaceIntros}) on your own game: one free-flying camera, in the way of {@link BossIntroClient}
 * (black bars, the HUD cleared, skippable). Andy, 2026-12-02: the movement keys are never dead in it for long. It holds
 * you still for its first second ({@link #HOLD_TICKS}, Andy 2026-12-03: a key already held as it began used to end it at
 * once); after that, walk, and the camera glides back to you and the bars go while its name and music play on. The skip
 * buttons answer from the start, and a skip goes the same way: Andy, 2026-12-20, "right or left click should cancel the
 * location and intro cutscenes, playing the zoom back into pov". A click, held sneak or Powers' skip key glides the camera
 * from wherever it is back into your eyes ({@link #WALK_OUT}) with the bars going and the name written, as walking off
 * does, but the music goes with the film. Only a hit taken (or the Films setting leaving it out) still cuts straight back.
 * <p>
 * Andy, 2026-12-03 (the camera hung high over him in a dark wood and filmed him, not the village): the camera now starts
 * in your eyes, so there's no cut in, and flies free to the place's heart ({@link PlaceIntros.Play#focus}), then pans back
 * over your shoulder and into your eyes, so there's no cut out either.
 * <ul>
 * <li><b>Out in the open</b>: zooms way out from your eyes up to a high, wide establishing vantage scaled to the
 * structure's footprint ({@link #STAND_MIN}–{@link #STAND_MAX} blocks out, well clear of roofs, towers and treetops),
 * sweeps smoothly round the area, then returns toward your shoulder (or straight to your eyes in tight corridors) as
 * the bars go. If you start or end indoors under a roof, the screen dips briefly to black across the solid blocks
 * instead of clipping through walls or ceilings.</li>
 * <li><b>Covered or underground</b> (the structure's ceiling lies buried beneath solid terrain, or in a ceilinged
 * dimension): pulls out into the roomiest open direction around you and pans gently, rather than stalling against a
 * wall.</li>
 * <li>As the bars go, the place's name is written on, letter by letter, low on the third, in the journal's hand
 * (the {@code jaymoskingdoms:hand} font) and the journal's ink, lightened to read on the picture.</li>
 * <li>Its music: the kind's own track from {@code assets/<ns>/place_music.json} (structure id to sound event; a pack can
 * add to it), else the music of the biome it stands in, else the game's own.</li>
 * </ul>
 * The light is the real time of day. Every camera point stays above the ground and treetops (bar where it leaves and
 * comes back to your eyes), out of walls, and inside your view distance. You aren't drawn while the camera is at your head
 * ({@link #hidesSelf}).
 */
public final class PlaceIntroClient {
	// ---- tuning ----
	/** Each bar's height as a share of the screen's; how much of the way they slide a tick; how long before the end they go (ticks). */
	static final float BAR_SHARE = 0.12F, BAR_EASE = 0.2F;
	static final int BARS_OUT = 30;
	/** Where the legs end, as shares of the film: zoom out to the wide vantage, the sweeping drift round the area, back toward your shoulder; the rest is into your eyes (as the bars go). */
	static final double OUT_END = 0.24, DRIFT_END = 0.66;
	/** How soon on the way out the camera has turned from where you looked to the heart (share of that leg). */
	static final double TURN_SHARE = 0.5;
	/** The heart is looked at this far over the ground at it (blocks). */
	static final double HEART_UP = 2.0;
	/** How far from the heart the wide cinematic camera orbits: scaled by the area's half-span plus a buffer, kept between these (blocks). */
	static final double STAND_RADIUS = 0.85, STAND_PLUS = 22.0, STAND_MIN = 28.0, STAND_MAX = 64.0;
	/** How high above the area the wide camera hangs: at least LIFT_MIN, scaling with stand-off distance for a clear high establishing angle. */
	static final double LIFT_SHARE = 0.62, LIFT_PLUS = 10.0, LIFT_MIN = 24.0;
	/** The sweeping drift round the area: from and to these angles off the line back to you (degrees). */
	static final double DRIFT_FROM = 58.0, DRIFT_TO = 16.0;
	/** Over your shoulder: behind, across, over your eyes (blocks); skipped if a wall forces it closer than SHOULDER_MIN. */
	static final double SHOULDER_BACK = 2.6, SHOULDER_SIDE = 1.1, SHOULDER_UP = 0.25, SHOULDER_MIN = 1.8;
	/** A truly underground/ceilinged place: how far into the open room/cavern the camera pulls out (blocks) and lifts. */
	static final double CAVE_OUT = 12.0, CAVE_UP = 4.0, CAVE_DRIFT = 2.5;
	/** The flights: ground samples along the way; clearance over roofs and treetops (blocks); end easing; bow height. */
	static final int SAMPLES = 24, VEIL_SAMPLES = 36;
	static final double FLY_CLEAR = 6.0, EDGE = 0.18, BOW_SHARE = 0.18, BOW_MAX = 12.0, BOW_CAP = 56.0;
	/** Clearance around the camera when checking if a pull-out/in crosses a roof or wall; fade width for the dip to black. */
	static final double CAM_CLEARANCE = 0.35;
	static final float VEIL_EDGE = 0.14F;
	/** You aren't drawn while the camera is this near your eyes (blocks). */
	static final double HIDE_NEAR = 1.2;
	/** A structure whose ceiling lies at least this many blocks beneath the surface terrain counts as underground. */
	static final double COVERED_DEPTH = 6.0;
	/** Kept this far off walls (blocks); camera points stay this far inside the view distance. */
	static final double WALL_MARGIN = 0.35, VIEW_MARGIN = 24.0;
	/**
	 * Andy, 2026-12-07 (a village filmed in a storm's rain: grey nothing, a few leaves and torch flames hanging in it): the
	 * wide shot stands no further from the heart than this share of how far the fog lets you see ({@link #sight}), nor
	 * nearer than FOG_STAND out, however thick it is (blocks).
	 */
	static final double FOG_SHARE = 0.6, FOG_STAND = 10.0;
	/** How long you're held still as it begins (ticks): no step, and walking doesn't end it yet. */
	static final int HOLD_TICKS = 20;
	/** How long sneak is held to skip (ticks). */
	static final int SKIP_HOLD = 12;
	/** Walking off: how long the camera takes to glide back to you (ticks). */
	static final int WALK_OUT = 14;
	/** The name: ticks per letter as it's written, how long it stays once written, how long it fades; its scale on screen. */
	static final int LETTER_TICKS = 2, NAME_HOLD = 50, NAME_FADE = 25;
	static final float NAME_SCALE = 2.2F;
	/** The journal's ink ({@code ScrapScreen.INK}, 0x2B1A0C) lightened to read on the picture, and its shadow. */
	static final int NAME_INK = 0xE6D3B3, NAME_SHADOW = 0x2B1A0C;
	static final FontDescription HAND = new FontDescription.Resource(JaymosKingdoms.id("hand"));
	/** The vanilla HUD hidden while it runs. */
	private static final Identifier[] HIDDEN = {VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR,
		VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
		VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS};

	private static boolean running, covered, handsBefore;
	/** The film was skipped (a click, held sneak, Powers' skip key): it glides back like a walk-off, but its music doesn't play on. */
	private static boolean skippedOut;
	private static String kind = "";
	private static String name = "";
	private static int tick, length, sneak, hurtBefore;
	/** The tick you walked off at (-1: you haven't); the film's music still to play after it ends early (ticks). */
	private static int walkedAt = -1, musicLeft;
	/** Ticks since the name began to be written (-1: not now). */
	private static int nameTick = -1;
	private static @Nullable CameraType viewBefore;
	private static float side = 1.0F, bars, barsO;
	private static AABB box = new AABB(0, 0, 0, 1, 1, 1);
	/** The band of a stacked world you stand in ({@link MapBand}): the ground the flight is planned over (the whole level in an ordinary world). */
	private static MapBand.Band band = new MapBand.Band(-64, 320, 0);
	/** The highest the camera may go this film ({@link MapBand#filmCeiling}): over it the wide drift gives way to the close one. */
	private static double ceiling = Double.POSITIVE_INFINITY;
	/** The line from where you stood to the heart (flat), and across it on the film's side. */
	private static Vec3 axis = new Vec3(0, 0, 1), across = new Vec3(1, 0, 0);
	/** What's filmed (the heart, as near as is loaded), which way you looked as it began, and the point over your shoulder. */
	private static Vec3 heart = Vec3.ZERO, lookedAt = new Vec3(0, 0, 1), shoulder = Vec3.ZERO;
	/** The drift round the heart: how far out, at what height, between which angles (radians off the line back to you). */
	private static double stand, driftY, driftFrom, driftTo;
	/** A covered place's short push toward it, in place of the drift: from and to. */
	private static Vec3 pushFrom = Vec3.ZERO, pushTo = Vec3.ZERO;
	/** The legs out and back (decided as it began). */
	private static @Nullable Flight out, back;
	/** Stretch [from, to] along the out/back flight that passes through a roof or wall (for the dip to black), or null if clear. */
	private static float @Nullable [] outVeil, backVeil;
	/** Current dip-to-black veil (0-1) when crossing a roof or wall between indoors and the wide aerial shot. */
	private static float veil;
	/** The world it began in: another (death, a portal) ends it. */
	private static @Nullable ClientLevel world;
	/** The camera was at your head last frame ({@link #hidesSelf}). */
	private static boolean nearEyes;
	private static @Nullable Identifier music;
	/** The kinds' own tracks, read from the resource packs once. */
	private static @Nullable Map<String, Identifier> ownMusic;
	/** How far (blocks) the fog let the camera see last frame ({@code FilmFogSightMixin}): rain, mist, a storm, smoke close it in. */
	private static float sight = Float.MAX_VALUE;

	private PlaceIntroClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(PlaceIntros.Play.TYPE, (payload, context) -> start(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
		for (Identifier id : HIDDEN) {
			HudElementRegistry.replaceElement(id, old -> (graphics, delta) -> {
				if (!running) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		HudElementRegistry.addLast(JaymosKingdoms.id("place_intro"), (HudElement)PlaceIntroClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			stop(client, false);
			bars = 0.0F;
			barsO = 0.0F;
			veil = 0.0F;
			nameTick = -1;
			ownMusic = null;
		});
	}

	/** Whether the film is on (other films wait for it; the movement keys still answer, after {@link #holding()}). */
	public static boolean locked() {
		return running;
	}

	/** How far the fog lets the camera see this frame (blocks), from {@code FilmFogSightMixin}. */
	public static void sight(float blocks) {
		if (blocks > 0.0F) {
			sight = blocks;
		}
	}

	/**
	 * Whether the mouse is kept from turning you ({@code FilmMouseMixin}): while the film flies, until you walk off. Andy,
	 * 2026-12-11 (the settle-in "jolts the camera violently side to side rather than a smooth glide"): the film turns you
	 * to face the place each tick, and the mouse used to turn you back between ticks, shaking the glide into your eyes.
	 * Also how long the film keeps your clicks ({@link HandsOff}): you have your hands back once you walk off.
	 */
	public static boolean mouseHeld() {
		return running && walkedAt < 0;
	}

	/** Whether the film has just begun and holds you still ({@code ClashInputMixin}): its first second, unless you've walked off. */
	public static boolean holding() {
		return running && walkedAt < 0 && tick < HOLD_TICKS;
	}

	private static void start(Minecraft minecraft, PlaceIntros.Play play) {
		LocalPlayer self = minecraft.player;
		if (running || self == null || minecraft.level == null || minecraft.gui.screen() != null || BossIntroClient.filming() || LoreFilmClient.locked()
			|| com.jaymoskingdoms.client.spirits.ClashCinematic.locked() || minecraft.getCameraEntity() != self
			|| !PlaceIntros.steady(self) || !inBand(minecraft.level, self, play.focus())) {
			if (!(running && kind.equals(play.kind()))) {
				ClientPlayNetworking.send(new PlaceIntros.State(play.kind(), PlaceIntros.State.REFUSED));
			}
			return;
		}
		running = true;
		walkedAt = -1;
		skippedOut = false;
		musicLeft = 0;
		kind = play.kind();
		name = play.name();
		tick = 0;
		// (a group of places near each other is one longer film: PlaceIntros#GROUP_RANGE)
		length = play.length() > 0 ? play.length() : PlaceIntros.FILM_TICKS;
		sneak = 0;
		handsBefore = true;
		hurtBefore = self.hurtTime;
		nameTick = -1;
		viewBefore = minecraft.options.getCameraType();
		side = self.getRandom().nextBoolean() ? 1.0F : -1.0F;
		box = new AABB(play.min().getX(), play.min().getY(), play.min().getZ(), play.max().getX() + 1, play.max().getY() + 1, play.max().getZ() + 1);
		BlockPos middle = BlockPos.containing(box.getCenter());
		band = MapBand.at(minecraft.level, self.getEyeY());
		covered = isCovered(minecraft.level, box, play.focus());
		world = minecraft.level;
		nearEyes = false;
		veil = 0.0F;
		plan(minecraft, self, play.focus());
		music = music(minecraft, kind, middle);
		ClientPlayNetworking.send(new PlaceIntros.State(kind, PlaceIntros.State.BEGAN));
	}

	/** The kind's own track, else its biome's music, else the game's. */
	private static Identifier music(Minecraft minecraft, String kind, BlockPos at) {
		if (ownMusic == null) {
			ownMusic = new HashMap<>();
			for (String namespace : minecraft.getResourceManager().getNamespaces()) {
				for (Resource resource : minecraft.getResourceManager().getResourceStack(Identifier.fromNamespaceAndPath(namespace, "place_music.json"))) {
					try (Reader reader = resource.openAsReader()) {
						JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
						for (Map.Entry<String, com.google.gson.JsonElement> entry : json.entrySet()) {
							Identifier track = Identifier.tryParse(entry.getValue().getAsString());
							if (track != null) {
								ownMusic.put(entry.getKey(), track);
							}
						}
					} catch (Exception e) {
						JaymosKingdoms.LOGGER.warn("bad place_music.json in {}: {}", resource.sourcePackId(), e.toString());
					}
				}
			}
		}
		Identifier own = ownMusic.get(kind);
		if (own != null) {
			return own;
		}
		if (minecraft.level != null) {
			var biome = minecraft.level.environmentAttributes().getValue(EnvironmentAttributes.BACKGROUND_MUSIC, at).defaultMusic();
			if (biome.isPresent()) {
				return biome.get().sound().value().location();
			}
		}
		return Identifier.withDefaultNamespace("music.game");
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		LocalPlayer self = minecraft.player;
		if (running) {
			// (read as they are: HandsOff has them dead to everything else while the film runs)
			boolean hands = HandsOff.raw(minecraft.options.keyAttack) || HandsOff.raw(minecraft.options.keyUse);
			sneak = minecraft.options.keyShift.isDown() ? sneak + 1 : 0;
			// a skip (a fresh click, held sneak, Powers' skip key) glides back into your eyes; a hit taken, or a Films setting
			// that leaves out films you only witness (Andy's accessibility picks, 2026-12-19), cuts straight back
			boolean skipped = hands && !handsBefore || sneak >= SKIP_HOLD || com.jaymoskingdoms.client.MotionPrefs.filmSkipped();
			boolean cut = self != null && self.hurtTime > hurtBefore || !com.jaymoskingdoms.client.MotionPrefs.filmAllows(false);
			handsBefore = hands;
			if (skipped && walkedAt < 0) {
				// (the zoom back into your eyes, as walking off does, the name written as the bars go; the music stops with it)
				walkedAt = tick;
				skippedOut = true;
				if (nameTick < 0) {
					nameTick = 0;
				}
			}
			// (held still for its first second: a key already down as it began doesn't end it)
			boolean walking = tick >= HOLD_TICKS && (minecraft.options.keyUp.isDown() || minecraft.options.keyDown.isDown() || minecraft.options.keyLeft.isDown()
				|| minecraft.options.keyRight.isDown() || minecraft.options.keyJump.isDown());
			if (walking && walkedAt < 0) {
				// (you walk on: the camera comes back to you, the bars go, the name and the music carry on)
				walkedAt = tick;
				if (nameTick < 0) {
					nameTick = 0;
				}
			}
			if (self == null || !self.isAlive() || minecraft.level != world || cut || ++tick >= length || walkedAt >= 0 && tick - walkedAt >= WALK_OUT) {
				if (walkedAt >= 0 && tick < length && !skippedOut) {
					musicLeft = length - BARS_OUT - tick;
				}
				stop(minecraft, true);
			} else if (walkedAt >= 0) {
				hurtBefore = self.hurtTime;
			} else {
				hurtBefore = self.hurtTime;
				if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
					minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				}
				// you face the heart, so the film comes into your eyes looking at it
				Vec3 to = heart.subtract(self.getEyePosition());
				// (last tick's facing too, so the frames between ticks don't swing from an old one)
				float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
				float pitch = Mth.clamp((float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG), -30.0F, 30.0F);
				self.setYRot(yaw);
				self.yRotO = yaw;
				self.setYHeadRot(yaw);
				self.yHeadRotO = yaw;
				self.setXRot(pitch);
				self.xRotO = pitch;
				if (tick == length - BARS_OUT && nameTick < 0) {
					nameTick = 0;
				}
			}
		}
		if (nameTick >= 0) {
			nameTick++;
			if (nameTick > name.replace("\n", "").length() * LETTER_TICKS + NAME_HOLD + NAME_FADE) {
				nameTick = -1;
			}
		}
		boolean up = running && tick < length - BARS_OUT && walkedAt < 0;
		if (musicLeft > 0) {
			musicLeft--;
		}
		SceneMusic.scene("place_intro", running && !skippedOut && tick < length - BARS_OUT || musicLeft > 0, music);
		bars += ((up ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (!up && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	private static void stop(Minecraft minecraft, boolean tell) {
		if (!running) {
			return;
		}
		if (viewBefore != null) {
			minecraft.options.setCameraType(viewBefore);
		}
		running = false;
		viewBefore = null;
		nearEyes = false;
		out = null;
		back = null;
		outVeil = null;
		backVeil = null;
		veil = 0.0F;
		world = null;
		if (tell && minecraft.getConnection() != null) {
			ClientPlayNetworking.send(new PlaceIntros.State(kind, PlaceIntros.State.ENDED));
		}
	}

	private static double smooth(double k) {
		k = Mth.clamp(k, 0.0, 1.0);
		return k * k * (3.0 - 2.0 * k);
	}

	/** Whether the place's heart lies in the band of a stacked world you stand in (always, in an ordinary world): never film another band's place. */
	private static boolean inBand(ClientLevel level, LocalPlayer self, BlockPos focus) {
		MapBand.Band mine = MapBand.at(level, self.getEyeY());
		return focus.getY() >= mine.bottom() && focus.getY() < mine.top();
	}

	/** Whether you aren't drawn this frame ({@code FilmHidesViewerMixin}): the camera is at your head, leaving or coming back. */
	public static boolean hidesSelf(net.minecraft.world.entity.Entity entity) {
		return running && nearEyes && entity == Minecraft.getInstance().player;
	}

	/**
	 * Whether {@code box} is genuinely underground or in a ceilinged dimension (like the Nether): samples the terrain
	 * surface across the structure and only counts it as covered when solid ground lies well above the structure's roof,
	 * never when above-ground building roofs themselves sit inside {@code box}.
	 */
	private static boolean isCovered(ClientLevel level, AABB box, BlockPos focus) {
		if (level.dimensionType().hasCeiling()) {
			return true;
		}
		Vec3 center = box.getCenter();
		double qx = box.getXsize() * 0.25, qz = box.getZsize() * 0.25;
		double[][] samples = {
			{focus.getX() + 0.5, focus.getZ() + 0.5},
			{center.x, center.z},
			{center.x - qx, center.z - qz},
			{center.x + qx, center.z - qz},
			{center.x - qx, center.z + qz},
			{center.x + qx, center.z + qz}
		};
		int sampled = 0, buried = 0;
		for (double[] pt : samples) {
			int x = Mth.floor(pt[0]), z = Mth.floor(pt[1]);
			if (!level.hasChunk(x >> 4, z >> 4)) {
				continue;
			}
			sampled++;
			double ground = MapBand.ground(level, band, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (ground > box.maxY + COVERED_DEPTH) {
				buried++;
			}
		}
		return sampled > 0 && buried * 2 > sampled;
	}

	/**
	 * Plans the flight as the film begins: the heart to film (as near as the loaded world allows), a wide elevated
	 * establishing drift round the whole area, the point over your shoulder (skipped in tight corridors), and the legs
	 * out and back with dip-to-black spans wherever a path must cross an indoor roof or wall.
	 */
	private static void plan(Minecraft minecraft, LocalPlayer self, BlockPos focus) {
		ClientLevel level = minecraft.level;
		Vec3 eyes = self.getEyePosition();
		lookedAt = self.getViewVector(1.0F);
		// how far the camera may go from you and still see the world loaded
		double reach = Math.max(40.0, minecraft.options.getEffectiveRenderDistance() * 16.0 - VIEW_MARGIN);
		Vec3 aim = new Vec3(focus.getX() + 0.5, focus.getY(), focus.getZ() + 0.5);
		Vec3 flat = new Vec3(aim.x - eyes.x, 0.0, aim.z - eyes.z);
		double dist = flat.length();
		axis = dist < 1.0 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : flat.scale(1.0 / dist);
		across = new Vec3(axis.z, 0.0, -axis.x).scale(side);
		// a heart past the loaded world: as far toward it as is loaded, with room to stand off it
		double most = Math.max(4.0, reach * 0.65);
		if (dist > most) {
			dist = most;
		}
		while (dist > 4.0 && !level.hasChunk(Mth.floor(eyes.x + axis.x * dist) >> 4, Mth.floor(eyes.z + axis.z * dist) >> 4)) {
			dist = Math.max(4.0, dist - 8.0);
		}
		double hx = dist < 1.0 ? aim.x : eyes.x + axis.x * dist, hz = dist < 1.0 ? aim.z : eyes.z + axis.z * dist;
		double hy = covered ? aim.y : MapBand.ground(level, band, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(hx), Mth.floor(hz)) + HEART_UP;
		heart = new Vec3(hx, hy, hz);
		Vec3 wantShoulder = eyes.add(axis.scale(-SHOULDER_BACK)).add(across.scale(SHOULDER_SIDE)).add(0.0, SHOULDER_UP, 0.0);
		Vec3 clippedShoulder = clipped(self, eyes, wantShoulder);
		// in a tight corridor where the shoulder clips right against a wall, glide straight into the eyes instead of stalling
		shoulder = clippedShoulder.distanceTo(eyes) >= SHOULDER_MIN ? clippedShoulder : eyes;
		ceiling = MapBand.filmCeiling(level, eyes.y);
		if (covered) {
			// underground or Nether: pull back/up into the roomiest open space rather than pushing into a wall
			closeIn(self, eyes);
			return;
		}
		double radius = Math.max(box.getXsize(), box.getZsize()) * 0.5;
		stand = Mth.clamp(radius * STAND_RADIUS + STAND_PLUS, STAND_MIN, Math.min(STAND_MAX, reach * 0.65));
		double lift = Math.max(LIFT_MIN, stand * LIFT_SHARE + LIFT_PLUS);
		// in rain, mist or a storm's murk, in close enough to see it through the fog: from further it's grey nothing
		double clear = Math.max(FOG_STAND, sight * FOG_SHARE);
		double far = Math.sqrt(stand * stand + lift * lift);
		if (far > clear) {
			stand *= clear / far;
			lift *= clear / far;
		}
		stand = Math.max(stand, FOG_STAND);
		driftFrom = Math.toRadians(DRIFT_FROM);
		driftTo = Math.toRadians(DRIFT_TO);
		// keep every point of the wide arc inside loaded chunks
		double least = Math.min(STAND_MIN, stand);
		while (stand > least && !arcLoaded(level, driftFrom, driftTo)) {
			stand = Math.max(least, stand - 8.0);
		}
		// one high establishing altitude for the whole drift, well clear of roofs, towers, hills and treetops
		double peak = Math.max(heart.y, box.maxY);
		for (int pass = 0; pass < 2; pass++) {
			driftY = Math.max(heart.y + lift, peak + FLY_CLEAR);
			for (int i = 0; i <= 8; i++) {
				Vec3 at = round(driftFrom + (driftTo - driftFrom) * i / 8.0, 0.0);
				driftY = Math.max(driftY, MapBand.ground(level, band, Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z)) + FLY_CLEAR);
				Vec3 midSight = at.lerp(heart, 0.45);
				driftY = Math.max(driftY, MapBand.ground(level, band, Heightmap.Types.MOTION_BLOCKING, Mth.floor(midSight.x), Mth.floor(midSight.z)) + FLY_CLEAR);
			}
			// lifted over roofs and treetops past what the fog allows: in closer round the heart instead (once)
			double up = driftY - heart.y;
			if (pass > 0 || stand * stand + up * up <= clear * clear || stand <= FOG_STAND) {
				break;
			}
			stand = Math.max(FOG_STAND, Math.sqrt(Math.max(0.0, clear * clear - up * up)));
		}
		if (driftY > ceiling) {
			// the wide drift would go over the clouds or out of your band (a stacked world): the close vantage instead
			covered = true;
			closeIn(self, eyes);
			return;
		}
		out = flight(level, eyes, round(driftFrom, driftY));
		back = flight(level, round(driftTo, driftY), shoulder);
		outVeil = veilSpan(level, out);
		backVeil = veilSpan(level, back);
	}

	/** The close film, for a covered place or where the wide drift has no room: out to the roomiest open spot near you, a short push, back. */
	private static void closeIn(LocalPlayer self, Vec3 eyes) {
		Vec3 vantage = clearVantage(self, eyes, axis, across);
		vantage = new Vec3(vantage.x, Math.min(vantage.y, ceiling), vantage.z);
		Vec3 driftEndPt = clipped(self, vantage, vantage.add(across.scale(CAVE_DRIFT)));
		stand = 0.0;
		driftFrom = 0.0;
		driftTo = 0.0;
		driftY = 0.0;
		out = new Flight(eyes, eyes.lerp(vantage, 0.5), vantage, null);
		back = new Flight(driftEndPt, driftEndPt.lerp(shoulder, 0.5), shoulder, null);
		outVeil = null;
		backVeil = null;
		pushFrom = vantage;
		pushTo = driftEndPt;
	}

	/** Whether every sampled chunk along the drift arc is loaded on this client. */
	private static boolean arcLoaded(ClientLevel level, double from, double to) {
		for (int i = 0; i <= 6; i++) {
			Vec3 at = round(from + (to - from) * i / 6.0, 0.0);
			if (!level.hasChunk(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4)) {
				return false;
			}
		}
		return true;
	}

	/** Picks the roomiest open vantage around {@code eyes} for a truly underground or ceilinged place. */
	private static Vec3 clearVantage(LocalPlayer self, Vec3 eyes, Vec3 forward, Vec3 sideDir) {
		Vec3[] dirs = {
			forward.scale(-0.7).add(sideDir.scale(0.5)).add(0.0, 0.45, 0.0),
			forward.scale(-0.7).add(sideDir.scale(-0.5)).add(0.0, 0.45, 0.0),
			forward.scale(0.75).add(sideDir.scale(0.45)).add(0.0, 0.35, 0.0),
			forward.scale(0.75).add(sideDir.scale(-0.45)).add(0.0, 0.35, 0.0),
			new Vec3(0.0, 1.0, 0.0)
		};
		Vec3 best = eyes;
		double bestDist = -1.0;
		for (Vec3 d : dirs) {
			Vec3 norm = d.normalize();
			Vec3 target = eyes.add(norm.x * CAVE_OUT, Math.min(CAVE_UP, norm.y * CAVE_OUT), norm.z * CAVE_OUT);
			Vec3 hit = clipped(self, eyes, target);
			double len = hit.distanceToSqr(eyes);
			if (len > bestDist) {
				bestDist = len;
				best = hit;
			}
		}
		return best;
	}

	/** The point on the drift round the heart at {@code angle} off the line back to you, at height {@code y}. */
	private static Vec3 round(double angle, double y) {
		Vec3 off = axis.scale(-Math.cos(angle)).add(across.scale(Math.sin(angle))).scale(stand);
		return new Vec3(heart.x + off.x, y, heart.z + off.z);
	}

	/** A leg from {@code a} to {@code b} bowed up over the ground and treetops between (the heights read once, now). */
	private static Flight flight(ClientLevel level, Vec3 a, Vec3 b) {
		double[] ground = new double[SAMPLES + 1];
		for (int i = 0; i <= SAMPLES; i++) {
			double t = i / (double)SAMPLES;
			ground[i] = MapBand.ground(level, band, Heightmap.Types.MOTION_BLOCKING, Mth.floor(Mth.lerp(t, a.x, b.x)), Mth.floor(Mth.lerp(t, a.z, b.z))) + FLY_CLEAR;
		}
		// each sample takes the highest of its neighbours, so a tree or tower beside the line counts too
		double[] floor = new double[SAMPLES + 1];
		for (int i = 0; i <= SAMPLES; i++) {
			double high = ground[i];
			for (int j = Math.max(0, i - 2); j <= Math.min(SAMPLES, i + 2); j++) {
				high = Math.max(high, ground[j]);
			}
			floor[i] = high;
		}
		Vec3 mid = a.lerp(b, 0.5);
		double bow = Math.max(mid.y, Math.max(a.y, b.y)) + Math.min(BOW_MAX, a.distanceTo(b) * BOW_SHARE);
		for (int i = 0; i <= SAMPLES; i++) {
			double t = i / (double)SAMPLES;
			if (t < EDGE || t > 1.0 - EDGE) {
				continue;
			}
			// the middle point's height that lifts the curve over this sample
			double u = 1.0 - t;
			bow = Math.max(bow, (floor[i] - u * u * a.y - t * t * b.y) / (2.0 * t * u));
		}
		bow = Math.min(bow, Math.max(a.y, b.y) + BOW_CAP);
		bow = Math.max(Math.min(bow, ceiling), Math.max(a.y, b.y));
		return new Flight(a, new Vec3(mid.x, bow, mid.z), b, floor);
	}

	/** One leg of the flight: a curve through a bowed middle, kept over its ground samples bar near its ends. */
	private record Flight(Vec3 a, Vec3 mid, Vec3 b, double @Nullable [] floor) {
		Vec3 at(double t) {
			double u = 1.0 - t;
			Vec3 p = a.scale(u * u).add(mid.scale(2.0 * u * t)).add(b.scale(t * t));
			if (floor != null) {
				double f = floor.length - 1;
				int i = Mth.clamp((int)(t * f), 0, floor.length - 2);
				double clear = Mth.lerp(t * f - i, floor[i], floor[i + 1]);
				if (p.y < clear) {
					// (let down near the ends, which are at your eyes or already clear)
					p = new Vec3(p.x, p.y + (clear - p.y) * smooth(Math.min(t, u) / EDGE), p.z);
				}
			}
			return p;
		}
	}

	/**
	 * Finds the parameter stretch {@code [first, last]} along {@code flight} where the camera passes through solid blocks
	 * (such as an indoor roof or wall), or null if the whole flight is in open air.
	 */
	private static float @Nullable [] veilSpan(Level level, Flight flight) {
		float first = -1.0F, last = -1.0F;
		for (int i = 1; i < VEIL_SAMPLES; i++) {
			float q = i / (float)VEIL_SAMPLES;
			if (blocked(level, flight.at(q))) {
				if (first < 0.0F) {
					first = q;
				}
				last = q;
			}
		}
		return first < 0.0F ? null : new float[] {first, last};
	}

	/** How black the veil is (0-1) at progress {@code p} along a flight whose blocked stretch is {@code span}. */
	private static float veilAt(float @Nullable [] span, double p) {
		if (span == null) {
			return 0.0F;
		}
		float outside = Math.max(span[0] - (float)p, (float)p - span[1]);
		return Mth.clamp(1.0F - outside / VEIL_EDGE, 0.0F, 1.0F);
	}

	/** Whether a camera at {@code at} would sit inside a solid block or nearer one than {@link #CAM_CLEARANCE}. */
	private static boolean blocked(Level level, Vec3 at) {
		AABB cam = new AABB(at.x - CAM_CLEARANCE, at.y - CAM_CLEARANCE, at.z - CAM_CLEARANCE,
			at.x + CAM_CLEARANCE, at.y + CAM_CLEARANCE, at.z + CAM_CLEARANCE);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(cam.minX, cam.minY, cam.minZ),
			BlockPos.containing(cam.maxX, cam.maxY, cam.maxZ))) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir()) {
				continue;
			}
			AABB local = cam.move(-pos.getX(), -pos.getY(), -pos.getZ());
			for (AABB part : state.getCollisionShape(level, pos).toAabbs()) {
				if (part.intersects(local)) {
					return true;
				}
			}
		}
		return false;
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when the film isn't running. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (!running || self == null || minecraft.getCameraEntity() != self || minecraft.level == null || minecraft.level != world
			|| out == null || back == null) {
			nearEyes = false;
			veil = 0.0F;
			return null;
		}
		double t = tick + partialTicks;
		double outEnd = length * OUT_END, driftEnd = length * DRIFT_END, backEnd = length - BARS_OUT;
		Vec3 eyes = self.getEyePosition(partialTicks);
		Vec3 ahead = Vec3.directionFromRotation(self.getViewXRot(partialTicks), self.getViewYRot(partialTicks));
		Vec3 pos;
		Vec3 look;
		float targetVeil = 0.0F;
		if (t < outEnd) {
			// zoom out from your eyes to the wide elevated vantage, turning from where you looked to the area
			double s = smooth(t / outEnd);
			pos = out.at(s);
			Vec3 first = out.a().add(lookedAt.scale(Math.max(8.0, out.a().distanceTo(heart))));
			look = first.lerp(heart, smooth(s / TURN_SHARE));
			targetVeil = veilAt(outVeil, s);
		} else if (t < driftEnd) {
			// slow wide cinematic sweep round the area
			double s = smooth((t - outEnd) / (driftEnd - outEnd));
			pos = covered ? pushFrom.lerp(pushTo, s) : round(Mth.lerp(s, driftFrom, driftTo), driftY);
			look = heart;
		} else {
			// Andy, 2026-12-11 (the settle-in jolted): back down past your shoulder and into your eyes as one eased glide, no
			// stop at the shoulder; the last stretch is a curve that carries on the way the flight was going and lands softly
			double k = (backEnd - driftEnd) / Math.max(1.0, length - driftEnd);
			double s = smooth(Mth.clamp((t - driftEnd) / Math.max(1.0, length - driftEnd), 0.0, 1.0));
			if (s < k) {
				double q = s / k;
				pos = back.at(q);
				look = heart;
				targetVeil = veilAt(backVeil, q);
			} else {
				double u = (s - k) / Math.max(1.0E-6, 1.0 - k);
				Vec3 span = eyes.subtract(shoulder);
				// the flight's heading as it reaches the shoulder, in this stretch's terms, kept short enough not to overshoot
				Vec3 lead = back.b().subtract(back.mid()).scale(2.0 * (1.0 - k) / Math.max(1.0E-6, k));
				double most = span.length() * 1.5;
				if (lead.length() > most) {
					lead = lead.normalize().scale(most);
				}
				double u2 = u * u, u3 = u2 * u;
				pos = shoulder.scale(2 * u3 - 3 * u2 + 1).add(lead.scale(u3 - 2 * u2 + u)).add(eyes.scale(-2 * u3 + 3 * u2));
				look = heart.lerp(eyes.add(ahead.scale(Math.max(8.0, eyes.distanceTo(heart)))), smooth(u));
			}
		}
		if (walkedAt >= 0) {
			// walking off, or skipped: straight back into your eyes from wherever the camera is, looking where you look
			double s = smooth((tick - walkedAt + partialTicks) / WALK_OUT);
			pos = pos.lerp(eyes, s);
			look = look.lerp(eyes.add(ahead.scale(8.0)), s);
			targetVeil = blocked(minecraft.level, pos) ? 1.0F : 0.0F;
		}
		veil += (targetVeil - veil) * 0.4F;
		if (targetVeil == 0.0F && veil < 0.01F) {
			veil = 0.0F;
		}
		nearEyes = pos.distanceToSqr(eyes) < HIDE_NEAR * HIDE_NEAR;
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? ahead : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z));
		double pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	/** {@code want}, or short of it where a wall stands between it and {@code from}. */
	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double far = back.length();
		return far > WALL_MARGIN ? from.add(back.scale((far - WALL_MARGIN) / far)) : from;
	}

	/** The dip-to-black veil (if crossing a roof), the bars, and the name written on as they go. */
	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (running && veil > 0.01F) {
			int va = Math.round(Mth.clamp(veil, 0.0F, 1.0F) * 255.0F) << 24;
			graphics.fill(0, 0, width, height, va);
		}
		if (shown > 0.0F) {
			if (running) {
				HudZones.hideFor(100);
			}
			int bar = Math.round(height * BAR_SHARE * shown);
			graphics.fill(0, 0, width, bar, 0xFF000000);
			graphics.fill(0, height - bar, width, height, 0xFF000000);
		}
		if (nameTick < 0 || name.isEmpty()) {
			return;
		}
		// a group's film names each place someone sent you to on a line of its own, written one after another (Andy, 2026-12-11)
		String[] lines = name.split("\n");
		int total = name.replace("\n", "").length();
		int letters = Math.min(total, nameTick / LETTER_TICKS + 1);
		int fadeFrom = total * LETTER_TICKS + NAME_HOLD;
		float alpha = nameTick < fadeFrom ? 1.0F : 1.0F - (nameTick - fadeFrom) / (float)NAME_FADE;
		if (alpha <= 0.02F) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		Style hand = Style.EMPTY.withFont(HAND);
		int a = Math.round(alpha * 255.0F) << 24;
		float lineStep = (font.lineHeight + 3) * NAME_SCALE;
		// low on the left third, where each whole name will end up starting; more lines climb up from there
		float top = height * (2.0F / 3.0F) + height * 0.06F - (lines.length - 1) * lineStep;
		for (int i = 0; i < lines.length && letters > 0; i++) {
			String line = lines[i];
			int part = Math.min(line.length(), letters);
			letters -= line.length();
			Component whole = Component.literal(line).withStyle(hand);
			Component written = Component.literal(line.substring(0, part)).withStyle(hand);
			float x = width / 3.0F - font.width(whole) * NAME_SCALE * 0.5F;
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, top + i * lineStep);
			graphics.pose().scale(NAME_SCALE, NAME_SCALE);
			graphics.text(font, written, 1, 1, a | NAME_SHADOW, false);
			graphics.text(font, written, 0, 0, a | NAME_INK, false);
			graphics.pose().popMatrix();
		}
	}
}
