package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.zfighter.FlightClient;
import com.jaymospowers.client.power.zfighter.pod.TraderShips;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.outer.Outer;
import com.jaymospowers.power.zfighter.outer.OuterShips;
import com.jaymospowers.power.zfighter.outer.OuterTrouble;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What a flyer sees of {@link SpaceFlight}. A crossing between worlds the server calls seamless has no loading screen
 * ({@link #takeSeamless}, read by {@code ZFighterSeamlessMixin}): the view dims for a moment and comes back on the far side,
 * with "Leaving Home" (or the world left) going out into deep space and the world's name coming down into it. Out in deep
 * space, for someone with instruments to tell them by ({@link SpaceInstruments}; anyone else has only their eyes), every far world is bracketed in its own colour, named, with
 * how far off it is, and home too, so you can find your way back. Coming down into a world's air, the edges of the view glow with the heat: fire-orange when you're
 * burning, the ki's pale blue when a fighter's ki is holding it off.
 */
public final class SpaceFlightClient {
	// ---- tuning ----
	/** Each far world's colour (rgb), by destination index, as its light in the night sky ({@code SkyPlanets}). */
	static final int[] RGB = {0xE6EBFF, 0xFF7A4A, 0x9FE0FF, 0xFFB050, 0xB070FF, 0x7FA8FF};
	/** Home's colour, marked in deep space: the blue of its air. */
	static final int HOME_RGB = 0x8FC8FF;
	/** The Blue Giant's mark (the Black Reef is not marked: it is found, not seen on a chart). */
	static final int GIANT_RGB = 0x5C9CFF;
	/** Solmere's mark, for those who have it charted. */
	static final int SOLMERE_RGB = 0xFFE9B0;
	/** The bracket round a world: the least half-size (gui pixels) and its arms. */
	static final int MARK = 6, ARM = 3;
	/** How long (ticks) a seamless crossing's word from the server stays good, waiting for the world change. */
	static final int SEAMLESS_WAIT = 200;
	/** The dim at a crossing (ticks back to clear, and how dark it starts), and the place's name after it (ticks, fading in and out). */
	static final int DIM_TICKS = 16, TITLE_TICKS = 80, TITLE_IN = 10, TITLE_OUT = 25;
	static final float DIM_FROM = 0.85F;
	/** Flying off a world under your own power: how dark that is instead, and how long it takes to clear (ticks). */
	static final float LEAVE_FROM = 0.5F;
	static final int LEAVE_TICKS = 10;
	/**
	 * Flying in: from this many blocks off a world's face its air thickens over the view to this much, and on the far side it takes this
	 * long to clear (ticks). It must start nearer than where you come out on leaving (30 blocks off).
	 */
	static final double HAZE_OFF = 26.0;
	static final float HAZE_MOST = 0.92F;
	static final int HAZE_TICKS = 36;
	/** The colour of that air: this much of the world's own, the rest the dark behind it. */
	static final float HAZE_OWN = 0.6F;
	/** The longest (ticks) the view waits covered for the far side to be there. */
	static final int CROSS_WAIT = 60;
	/** How long (ticks) the heat glow hangs after each second of reentry, and how deep it runs in from the edges (share of the height). */
	static final int HEAT_HOLD = 24;
	static final float HEAT_DEPTH = 0.22F;
	static final int BURN_RGB = 0xFF6A1E, SHELL_RGB = 0x8FD8FF;

	private static long clock;
	private static long seamlessUntil = -1L;
	private static long crossedAt = -1L;
	/** What covers the view at this crossing: its colour, how thick, and how long it takes to clear. */
	private static int veilRgb;
	private static float veilFrom = DIM_FROM;
	private static int veilTicks = DIM_TICKS;
	/** The world being left, till the far side is there (null: not crossing). */
	private static net.minecraft.client.multiplayer.@org.jspecify.annotations.Nullable ClientLevel leaving;
	private static float faceYaw, facePitch;
	private static Component title, subtitle;
	private static long heatUntil;
	private static boolean shelled;

	/** The tear and the post are marked for a flyer this near (blocks), in this colour. */
	private static final double SHORE_SEEN = 2600.0;
	private static final int SHORE_RGB = 0xFF8A5A;
	/** The other Overworlds' tears are marked from anywhere on their side. */
	private static final double OTHERS_SEEN = 20000.0;
	/** The Hollow's colour, and the Black Reef's. */
	private static final int HOLLOW_RGB = 0xC8B0FF, REEF_RGB = 0xFF4A3A, DIMMET_RGB = 0x8E8A98;

	private SpaceFlightClient() {
	}

	public static void init() {
		HomeMapClient.init();
		FarMapClient.init();
		FallingWorldClient.init();
		ParthenonSky.init();
		FarShoreSky.init();
		com.jaymospowers.client.power.web.ReefLight.init();
		HollowSky.init();
		DeadWorlds.init();
		ShellSky.init();
		OuterAirClient.init();
		com.jaymospowers.client.power.zfighter.farshore.ShoreBeastRenderer.init();
		com.jaymospowers.client.power.zfighter.wroth.WrothTakenClient.register();
		ClientPlayNetworking.registerGlobalReceiver(SpaceFlight.Seamless.TYPE, (payload, ctx) -> {
			seamlessUntil = clock + SEAMLESS_WAIT;
			crossedAt = clock;
			boolean flown = !Float.isNaN(payload.yaw()), in = flown && payload.from() == SpaceFlight.SPACE;
			veilRgb = in ? haze(rgb(payload.to())) : 0x000000;
			veilFrom = in ? HAZE_MOST : flown ? LEAVE_FROM : DIM_FROM;
			veilTicks = in ? HAZE_TICKS : flown ? LEAVE_TICKS : DIM_TICKS;
			leaving = flown ? ctx.client().level : null;
			faceYaw = payload.yaw();
			facePitch = payload.pitch();
			if (payload.to() == SpaceFlight.SPACE) {
				title = Component.translatable("hud.jaymospowers.space_flight.leaving", place(payload.from()));
				subtitle = Component.translatable("hud.jaymospowers.space_flight.deep_space");
			} else if (payload.from() == SpaceFlight.SPACE) {
				title = place(payload.to());
				subtitle = null;
			} else {
				title = null;
				subtitle = null;
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(SpaceFlight.Heat.TYPE, (payload, ctx) -> {
			heatUntil = clock + HEAT_HOLD;
			shelled = payload.shelled();
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			clock++;
			if (leaving != null) {
				if (minecraft.level != null && minecraft.level != leaving && minecraft.player != null) {
					leaving = null;
					ShoulderCamera.face(faceYaw, facePitch);
				} else if (clock - crossedAt > CROSS_WAIT) {
					leaving = null;
				}
				if (leaving == null) {
					// (it clears from when there's something to see)
					crossedAt = clock;
				}
			}
			// where the Pale Moon is in deep space goes by home's clock
			if (minecraft.level != null) {
				SpaceFlight.clock(minecraft.level.getOverworldClockTime());
			}
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("space_flight"), SpaceFlightClient::draw);
	}

	/** Whether the world change now under way was called seamless by the server (no loading screen); the word is used up. */
	public static boolean takeSeamless() {
		boolean seamless = clock <= seamlessUntil;
		seamlessUntil = -1L;
		return seamless;
	}

	private static Component place(int world) {
		OuterWorld outer = OuterWorld.of(world);
		if (outer != null) {
			return outer.title();
		}
		if (world == SpaceFlight.FALLING) {
			return Component.translatable("space.jaymospowers.falling_world");
		}
		return Component.translatable("space.jaymospowers.dest." + (world < 0 || world >= ZFighterSpace.DESTS.length ? "home" : ZFighterSpace.DESTS[world].key()));
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null || com.jaymospowers.client.power.zfighter.solmere.HomeFlightClient.filming()) {
			// (the scouts' film has its own dark, and no marks on it)
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		heat(graphics, partial);
		if (minecraft.level.dimension() == SpaceFlight.DEEP_SPACE && minecraft.gui.screen() == null && SpaceInstruments.has(minecraft.player)) {
			marks(minecraft, graphics);
		}
		nearing(minecraft, graphics);
		crossing(minecraft, graphics, partial);
	}

	// ---------------------------------------------------------------- the worlds marked in deep space

	private static void marks(Minecraft minecraft, GuiGraphicsExtractor graphics) {
		Camera camera = minecraft.gameRenderer.mainCamera();
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (tan <= 0.0 || width <= 0 || height <= 0) {
			return;
		}
		double aspect = width / (double) height;
		Vec3 eye = camera.position();
		Vec3[] axes = com.jaymospowers.client.power.zfighter.pod.ShipView.axes(vec(camera.leftVector()), vec(camera.upVector()),
			minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		Vec3 forward = vec(camera.forwardVector()), left = axes[0], up = axes[1];
		LocalPlayer player = minecraft.player;
		Projection view = new Projection(eye, forward, left, up, tan, aspect, width, height);
		boolean podded = FlightClient.inSpace();
		if (!podded) {
			shore(minecraft, graphics, view);
		}
		galaxies(minecraft, graphics, view);
		traders(minecraft, graphics, view);
		trouble(minecraft, graphics, view);
		if (Hollow.over(eye)) {
			int[] reef = view.place(Hollow.REEF, Hollow.REEF_RADIUS);
			if (reef != null) {
				mark(minecraft, graphics, ZFighterSpace.REEF, REEF_RGB, reef);
			}
			int[] dimmet = Dimmet.charted(minecraft.player) ? view.place(Dimmet.CENTRE, Dimmet.RADIUS) : null;
			if (dimmet != null) {
				mark(minecraft, graphics, ZFighterSpace.DIMMET, DIMMET_RGB, dimmet);
			}
			return;
		}
		if (outer(minecraft, graphics, view)) {
			return;
		}
		OtherSun other = OtherSun.at(eye);
		if (other != null) {
			int[] spot = view.place(other.centre, OtherSun.RADIUS);
			if (spot != null) {
				mark(minecraft, graphics, other.dest(), other.rgb(), spot);
			}
			falling(minecraft, graphics, view);
			return;
		}
		if (FarShore.over(eye)) {
			// (none of ours is anywhere near: theirs)
			for (ShoreWorld world : ShoreWorld.values()) {
				int[] spot = view.place(world.centre(), world.radius());
				if (spot != null) {
					mark(minecraft, graphics, world.dest(), SHORE_RGB, spot);
				}
			}
			falling(minecraft, graphics, view);
			return;
		}
		for (int world = 0; world < Charts.WORLDS; world++) {
			int[] spot = view.place(SpaceFlight.planet(world), SpaceFlight.radius(world));
			if (spot == null) {
				continue;
			}
			mark(minecraft, graphics, world, RGB[world], spot);
		}
		if (Solmere.charted(player)) {
			int[] spot = view.place(Solmere.centre(), Solmere.RADIUS);
			if (spot != null) {
				mark(minecraft, graphics, ZFighterSpace.SOLMERE, SOLMERE_RGB, spot);
			}
		}
		// the Blue Giant: only a pod comes down there (its winds throw a flyer back out)
		Vec3 giant = SpaceFlight.centre(ZFighterSpace.GIANT);
		int[] ring = giant == null ? null : view.place(giant, SpaceFlight.size(ZFighterSpace.GIANT));
		if (ring != null) {
			bracket(graphics, ring[0], ring[1], ring[2], colour(GIANT_RGB, 0.85F));
			graphics.centeredText(minecraft.font, place(ZFighterSpace.GIANT), ring[0], ring[1] + ring[2] + 4, colour(GIANT_RGB, 1.0F));
			graphics.centeredText(minecraft.font, Component.translatable(podded ? "hud.jaymospowers.space_flight.away" : "hud.jaymospowers.space_flight.pod_only",
				ring[3]), ring[0], ring[1] + ring[2] + 14, podded ? colour(GIANT_RGB, 0.85F) : 0xFFFF6A5A);
		}
		falling(minecraft, graphics, view);
		parthenon(minecraft, graphics, view);
		int[] home = view.place(SpaceFlight.homeCentre(), SpaceFlight.homeRadius());
		if (home != null) {
			bracket(graphics, home[0], home[1], home[2], colour(HOME_RGB, 0.85F));
			graphics.centeredText(minecraft.font, place(SpaceFlight.HOME), home[0], home[1] + home[2] + 4, colour(HOME_RGB, 1.0F));
			graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.away", home[3]), home[0], home[1] + home[2] + 14,
				colour(HOME_RGB, 0.85F));
		}
	}

	/** The {@link OuterWorld}s of the galaxy you're in: those you've found by name, the rest only as somewhere nobody has been. True when there's nothing else there. */
	private static boolean outer(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		Galaxy here = Galaxy.at(view.eye());
		for (OuterWorld world : OuterWorld.values()) {
			int[] spot = world.galaxy == here ? view.place(world.centre(), world.radius()) : null;
			if (spot == null) {
				continue;
			}
			boolean known = Outer.knows(minecraft.player, world);
			int rgb = known ? HighSkyClient.mix(world.colours()[1], 0xFFFFFF, 0.3F) : 0x9AA4B8;
			if (known || here.fresh() || spot[3] < UNKNOWN_SEEN) {
				bracket(graphics, spot[0], spot[1], spot[2], colour(rgb, 0.85F));
				graphics.centeredText(minecraft.font, known ? world.title() : Component.translatable("space.jaymospowers.outer.unknown"), spot[0], spot[1] + spot[2] + 4, colour(rgb, 1.0F));
				graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.away", spot[3]), spot[0], spot[1] + spot[2] + 14, colour(rgb, 0.85F));
			}
		}
		return here.fresh();
	}

	/** Among our own worlds, how near one nobody has been to must be to be marked (blocks). */
	private static final int UNKNOWN_SEEN = 4500;

	/** How near the middle of the view another galaxy is named (cosine). Out in the dark between, any on the view is. */
	private static final double NAMED = 0.985;

	private static final int TROUBLE_RGB = 0xFF8A50;
	private static final double TROUBLE_SEEN = 6000.0;

	/** Whatever trouble is out there: what it is and how far. */
	private static void trouble(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		for (OuterTrouble one : OuterTrouble.in(Galaxy.at(view.eye()))) {
			int[] spot = one.state() == OuterTrouble.OVER || one.at().distanceTo(view.eye()) > TROUBLE_SEEN ? null : view.place(one.at(), 12.0);
			if (spot != null) {
				bracket(graphics, spot[0], spot[1], spot[2], colour(TROUBLE_RGB, minecraft.level.getGameTime() / 8 % 3 == 0 ? 0.45F : 0.95F));
				graphics.centeredText(minecraft.font, one.title(), spot[0], spot[1] + spot[2] + 4, colour(TROUBLE_RGB, 1.0F));
				graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.away", spot[3]), spot[0], spot[1] + spot[2] + 14, colour(TROUBLE_RGB, 0.85F));
			}
		}
	}

	/** How near a trader's ship is marked (blocks), and named only near the middle of the view from further than this. */
	private static final double TRADERS_SEEN = 1300.0, TRADERS_NAMED = 300.0;

	/** The traders' ships that are near: whose each is, how far, and whether it's waiting. */
	private static void traders(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		TraderShips.each(minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false), (ship, at) -> {
			Vec3 rel = at.subtract(view.eye());
			double far = rel.length();
			int[] spot = far > TRADERS_SEEN ? null : view.place(at, 9.0);
			if (spot == null) {
				return;
			}
			int rgb = HighSkyClient.mix(ship.people().rgb, 0xFFFFFF, 0.35F);
			bracket(graphics, spot[0], spot[1], spot[2], colour(rgb, 0.85F));
			if (far > TRADERS_NAMED && rel.dot(view.forward()) < NAMED * far) {
				return;
			}
			graphics.centeredText(minecraft.font, ship.title(), spot[0], spot[1] + spot[2] + 4, colour(rgb, 1.0F));
			graphics.centeredText(minecraft.font, Component.translatable("space.jaymospowers.ship." + ship.kind().key(), ship.people().title()), spot[0], spot[1] + spot[2] + 14, colour(rgb, 0.85F));
			graphics.centeredText(minecraft.font, OuterShips.SEEN.waits(ship) ? Component.translatable("hud.jaymospowers.outer_ship.waits")
				: Component.translatable("hud.jaymospowers.space_flight.away", spot[3]), spot[0], spot[1] + spot[2] + 24, colour(rgb, 0.85F));
		});
	}

	/** The other galaxies, each named as you look at it, with how far it is to its edge. */
	private static void galaxies(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		Galaxy here = Galaxy.at(view.eye());
		boolean out = Galaxy.out(view.eye()) > Galaxy.EDGE;
		for (Galaxy one : Galaxy.values()) {
			Vec3 at = one == here ? one.centre() : here.seems(one), rel = at.subtract(view.eye());
			double far = rel.length();
			if (one == here ? !out : !one.seen() || !out && rel.dot(view.forward()) < NAMED * far) {
				continue;
			}
			int[] spot = view.place(at, 1.0);
			if (spot != null) {
				int rgb = HighSkyClient.mix(one.rgb(), 0xFFFFFF, 0.35F);
				graphics.centeredText(minecraft.font, one.title(), spot[0], spot[1] + 14, colour(rgb, 1.0F));
				graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.away", (int) Math.max(0.0, far - Galaxy.EDGE)), spot[0], spot[1] + 24, colour(rgb, 0.85F));
			}
		}
	}

	/** The worlds that aren't ours, falling on those of the galaxy you're in. */
	private static void falling(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		for (Incursion.State state : Incursion.seen()) {
			Vec3 on = SpaceFlight.centre(state.target());
			if (on != null && FarShore.together(view.eye(), on)) {
				falling(minecraft, graphics, view, state);
			}
		}
	}

	private static void falling(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view, Incursion.State falling) {
		Vec3 stranger = Incursion.centre(falling);
		int[] other = stranger == null ? null : view.place(stranger, falling.radius());
		if (other != null) {
			bracket(graphics, other[0], other[1], other[2], colour(FallingWorldClient.RGB, 0.85F));
			graphics.centeredText(minecraft.font, Component.translatable("space.jaymospowers.falling_world"), other[0], other[1] + other[2] + 4,
				colour(FallingWorldClient.RGB, 1.0F));
			graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.incursion.off", Math.round(falling.off()), place(falling.target())),
				other[0], other[1] + other[2] + 14, colour(FallingWorldClient.RGB, 0.85F));
			if (falling.pushed() > 0.0F || falling.cracked() > 0.0F) {
				graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.incursion.fought", (int) (falling.pushed() * 100.0F),
					(int) (falling.cracked() * 100.0F)), other[0], other[1] + other[2] + 24, 0xFFFFD866);
			}
		}
	}

	/** The Parthenon, and the world it's over. */
	private static void parthenon(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		Parthenon.Star star = Parthenon.seen();
		Vec3 centre = Parthenon.centre(star);
		int[] spot = centre == null ? null : view.place(centre, star.radius());
		if (spot != null) {
			bracket(graphics, spot[0], spot[1], spot[2], colour(ParthenonSky.RGB, 0.85F));
			graphics.centeredText(minecraft.font, Component.translatable("space.jaymospowers.parthenon"), spot[0], spot[1] + spot[2] + 4, colour(ParthenonSky.RGB, 1.0F));
			graphics.centeredText(minecraft.font, star.holds() ? Component.translatable("hud.jaymospowers.parthenon.holds", place(star.world()), star.day(), Parthenon.HOLD_DAYS)
				: Component.translatable("hud.jaymospowers.parthenon.coming", place(star.world())), spot[0], spot[1] + spot[2] + 14, colour(ParthenonSky.RGB, 0.85F));
		}
	}

	/** The tear and the Hollow, for a flyer near them (a pod has them on its glass), and the Farwatch's post on the other side. */
	private static void shore(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view) {
		if (Galaxy.at(view.eye()).fresh()) {
			return;
		}
		OtherSun other = OtherSun.at(view.eye());
		if (other != null) {
			shore(minecraft, graphics, view, SpacePlaces.tear(other, true), OtherSun.TEAR, SHORE_RGB, OTHERS_SEEN);
			return;
		}
		if (!FarShore.over(view.eye()) && !Hollow.over(view.eye())) {
			// (theirs are seen from the start: Andy's pick)
			for (OtherSun each : OtherSun.values()) {
				shore(minecraft, graphics, view, SpacePlaces.tear(each, false), OtherSun.TEAR, each.rgb(), OTHERS_SEEN);
			}
		}
		if (FarShore.seenOpen()) {
			shore(minecraft, graphics, view, FarShore.over(view.eye()) ? SpacePlaces.SHORE_TEAR : SpacePlaces.TEAR, FarShore.TEAR, SHORE_RGB);
		}
		if (FarShore.over(view.eye())) {
			shore(minecraft, graphics, view, SpacePlaces.SHORE_WATCH, 14.0, SHORE_RGB);
		} else {
			shore(minecraft, graphics, view, Hollow.over(view.eye()) ? SpacePlaces.HOLLOW_HOME : SpacePlaces.HOLLOW, Hollow.MOUTH, HOLLOW_RGB);
		}
	}

	private static void shore(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view, int place, double radius, int rgb) {
		shore(minecraft, graphics, view, place, radius, rgb, SHORE_SEEN);
	}

	private static void shore(Minecraft minecraft, GuiGraphicsExtractor graphics, Projection view, int place, double radius, int rgb, double seen) {
		Vec3 at = SpacePlaces.ALL.get(place).centre();
		int[] spot = view.eye().distanceTo(at) > seen ? null : view.place(at, radius);
		if (spot != null) {
			bracket(graphics, spot[0], spot[1], spot[2], colour(rgb, 0.85F));
			graphics.centeredText(minecraft.font, Component.translatable("space.jaymospowers.place." + SpacePlaces.ALL.get(place).key()), spot[0], spot[1] + spot[2] + 4, colour(rgb, 1.0F));
			graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.away", spot[3]), spot[0], spot[1] + spot[2] + 14, colour(rgb, 0.85F));
		}
	}

	/** World {@code world}'s bracket at {@code spot} ({@link Projection#place}), its name and how far off it is. */
	private static void mark(Minecraft minecraft, GuiGraphicsExtractor graphics, int world, int rgb, int[] spot) {
		bracket(graphics, spot[0], spot[1], spot[2], colour(rgb, 0.85F));
		graphics.centeredText(minecraft.font, place(world), spot[0], spot[1] + spot[2] + 4, colour(rgb, 1.0F));
		graphics.centeredText(minecraft.font, Component.translatable("hud.jaymospowers.space_flight.away", spot[3]), spot[0], spot[1] + spot[2] + 14,
			colour(rgb, 0.85F));
	}

	/** The view from the camera, for finding where a world is on the screen. */
	private record Projection(Vec3 eye, Vec3 forward, Vec3 left, Vec3 up, double tan, double aspect, int width, int height) {
		/**
		 * Where the world of {@code radius} at {@code centre} is on the screen: x, y, the bracket's half-size (hugging its disc as it
		 * grows) and how many blocks off its face is; null when it's off the screen or behind.
		 */
		int[] place(Vec3 centre, double radius) {
			Vec3 to = centre.subtract(eye);
			double depth = to.dot(forward);
			if (depth < 1.0) {
				return null;
			}
			double nx = -to.dot(left) / depth / (tan * aspect), ny = to.dot(up) / depth / tan;
			if (Math.abs(nx) > 1.0 || Math.abs(ny) > 1.0) {
				return null;
			}
			int x = Math.round((float) (width / 2.0 * (1.0 + nx))), y = Math.round((float) (height / 2.0 * (1.0 - ny)));
			// as big as the world is drawn: nearer than it is, close on it (HighSkyClient.seenTo)
			double seenDepth = depth * HighSkyClient.seenTo(centre, radius, eye).length() / Math.max(1.0E-3, to.length());
			double across = radius / Math.max(1.0, seenDepth) / tan * height / 2.0;
			int half = (int) Mth.clamp(across + 2.0, MARK, height / 3.0);
			int far = (int) Math.max(0.0, to.length() - radius);
			return new int[] {x, y, half, far};
		}
	}

	/** Four corner ticks round (x, y). */
	private static void bracket(GuiGraphicsExtractor graphics, int x, int y, int half, int argb) {
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sy = -1; sy <= 1; sy += 2) {
				int cx = x + sx * half, cy = y + sy * half;
				graphics.fill(Math.min(cx, cx - sx * ARM), cy, Math.max(cx, cx - sx * ARM) + 1, cy + 1, argb);
				graphics.fill(cx, Math.min(cy, cy - sy * ARM), cx + 1, Math.max(cy, cy - sy * ARM) + 1, argb);
			}
		}
	}

	// ---------------------------------------------------------------- a crossing

	/** The colour of the air of world {@code world} (its index, {@link SpaceFlight#HOME} or {@link SpaceFlight#FALLING}). */
	private static int rgb(int world) {
		if (world == SpaceFlight.HOME) {
			return HOME_RGB;
		}
		if (world >= 0 && world < RGB.length) {
			return RGB[world];
		}
		for (OtherSun other : OtherSun.values()) {
			if (other.dest() == world) {
				return other.rgb();
			}
		}
		OuterWorld outer = OuterWorld.of(world);
		return outer != null ? outer.colours()[3] : world == ZFighterSpace.SOLMERE ? SOLMERE_RGB : world == ZFighterSpace.REEF ? REEF_RGB : ShoreWorld.is(world) ? SHORE_RGB : FallingWorldClient.RGB;
	}

	private static int haze(int rgb) {
		return HighSkyClient.mix(HighSkyClient.ZENITH, rgb, HAZE_OWN);
	}

	/** Close on a world in deep space, its air thickening over the view: by the time you're in it that's all there is to see. */
	private static void nearing(Minecraft minecraft, GuiGraphicsExtractor graphics) {
		if (leaving != null || minecraft.level.dimension() != SpaceFlight.DEEP_SPACE || FlightClient.inSpace()) {
			return;
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position(), at = minecraft.player.getPosition(minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		double nearest = HAZE_OFF;
		int world = SpaceFlight.NONE;
		if (OtherSun.at(eye) instanceof OtherSun other) {
			nearest = at.distanceTo(other.centre) - OtherSun.RADIUS;
			world = other.dest();
		} else {
			if (!FarShore.over(eye) && !Hollow.over(eye)) {
				double off = at.distanceTo(SpaceFlight.homeCentre()) - SpaceFlight.homeRadius();
				if (off < nearest) {
					nearest = off;
					world = SpaceFlight.HOME;
				}
			}
			for (int each = 0; each < ZFighterSpace.DESTS.length; each++) {
				// (the giant throws a flyer back out: no way in, so no air to fly into)
				Vec3 centre = each == ZFighterSpace.GIANT || LostWorlds.seen(each) ? null : SpaceFlight.centre(each);
				double off = centre == null ? Double.MAX_VALUE : at.distanceTo(centre) - SpaceFlight.size(each);
				if (off < nearest) {
					nearest = off;
					world = each;
				}
			}
			for (OuterWorld each : OuterWorld.values()) {
				double off = at.distanceTo(each.centre()) - each.radius();
				if (off < nearest) {
					nearest = off;
					world = each.course();
				}
			}
			for (Incursion.State falling : Incursion.seen()) {
				Vec3 centre = Incursion.centre(falling);
				double off = centre == null ? Double.MAX_VALUE : at.distanceTo(centre) - falling.radius();
				if (off < nearest) {
					nearest = off;
					world = SpaceFlight.FALLING;
				}
			}
		}
		if (nearest < HAZE_OFF && world != SpaceFlight.NONE) {
			float in = Mth.clamp((float) (1.0 - nearest / HAZE_OFF), 0.0F, 1.0F);
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), colour(haze(rgb(world)), HAZE_MOST * in * in));
		}
	}

	/** The moment's dim after a crossing (or the air come in through, clearing), and the name of where you are now. */
	private static void crossing(Minecraft minecraft, GuiGraphicsExtractor graphics, float partial) {
		if (crossedAt < 0L) {
			return;
		}
		float since = leaving != null ? 0.0F : clock - crossedAt + partial;
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (since < veilTicks) {
			graphics.fill(0, 0, width, height, colour(veilRgb, veilFrom * (1.0F - since / veilTicks)));
		}
		if (title == null || since >= TITLE_TICKS) {
			return;
		}
		float alpha = Mth.clamp(since / TITLE_IN, 0.0F, 1.0F) * Mth.clamp((TITLE_TICKS - since) / TITLE_OUT, 0.0F, 1.0F);
		if (alpha < 0.05F) {
			return;
		}
		graphics.centeredText(minecraft.font, title, width / 2, height / 2 - 34, colour(0xFFFFFF, alpha));
		if (subtitle != null) {
			graphics.centeredText(minecraft.font, subtitle, width / 2, height / 2 - 22, colour(0xBFD4FF, alpha * 0.85F));
		}
	}

	// ---------------------------------------------------------------- reentry

	/** The edges of the view glowing with the heat of coming down. */
	private static void heat(GuiGraphicsExtractor graphics, float partial) {
		float left = (heatUntil - clock - partial) / HEAT_HOLD;
		if (left <= 0.0F) {
			return;
		}
		float strength = Mth.clamp(left * 1.5F, 0.0F, 1.0F) * (0.8F + 0.2F * Mth.sin((clock + partial) * 0.9F));
		int rgb = shelled ? SHELL_RGB : BURN_RGB;
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int depth = Math.max(8, Math.round(height * HEAT_DEPTH));
		graphics.fillGradient(0, 0, width, depth, colour(rgb, 0.45F * strength), colour(rgb, 0.0F));
		graphics.fillGradient(0, height - depth, width, height, colour(rgb, 0.0F), colour(rgb, 0.7F * strength));
		int steps = 8;
		for (int i = 0; i < steps; i++) {
			int a = depth * i / steps, b = depth * (i + 1) / steps;
			int c = colour(rgb, 0.5F * strength * (1.0F - i / (float) steps));
			graphics.fill(a, 0, b, height, c);
			graphics.fill(width - b, 0, width - a, height, c);
		}
	}

	// ---------------------------------------------------------------- helpers

	private static Vec3 vec(org.joml.Vector3fc v) {
		return new Vec3(v.x(), v.y(), v.z());
	}

	private static int colour(int rgb, float alpha) {
		return Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F) << 24 | rgb & 0xFFFFFF;
	}

	/** Shoulder Surfing's camera keeps its own way of facing: turned with the player as they cross, or the view would swing back. */
	private static final class ShoulderCamera {
		private static final boolean THERE = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("shouldersurfing");

		static void face(float yaw, float pitch) {
			if (!THERE) {
				return;
			}
			try {
				Turn.to(yaw, pitch);
			} catch (LinkageError | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Shoulder Surfing: couldn't turn its camera at a crossing ({})", e.toString());
			}
		}

		/** Kept apart so Shoulder Surfing's classes load only when it's there. */
		private static final class Turn {
			static void to(float yaw, float pitch) {
				var camera = com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing.getInstance().getCamera();
				camera.setYRot(yaw);
				camera.setXRot(pitch);
			}
		}
	}
}
