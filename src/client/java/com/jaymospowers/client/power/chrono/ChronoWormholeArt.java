package com.jaymospowers.client.power.chrono;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.UltimateCinematic;
import com.jaymospowers.client.fx.MagicFxClient;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.power.chrono.ChronoWormhole;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Chrono's wormhole, drawn by code (no painted texture; every shape is the beacon beam's own texture, tinted): the open hole
 * in the world, and the film that plays when you run into it ({@link UltimateFilm#WORMHOLE}) or drag a foe down it
 * ({@link UltimateFilm#DRAG}).
 * <ul>
 * <li><b>The hole:</b> a swirl of arms in the trip's colours turning about a glowing heart, a rim, and bolts that jump in to the
 * middle ({@link #drawHole}).</li>
 * <li><b>The tunnel:</b> the camera rides behind the runner inside a wall of dark light, ribbons streaking past it toward a pale
 * glowing sphere that rings with ripples; lightning trails off the runner back past the camera. Each kind of trip has its own
 * colours ({@link ChronoTunnelLook}).</li>
 * <li><b>The window:</b> a hot-edged hole in the wormhole's wall with the land at the far end in it ({@link ChronoWindow}). It
 * drifts up the wall; the runner leans into it, or is swung into it as the film ends, and it opens over the whole screen.</li>
 * <li><b>The drag's world:</b> after the tunnel, over a flat-colour stand-in for the world from orbit (a blue disc, white
 * swirls turning on it), then the tunnel back, then the live world for the uppercut and slam. The picture of the world is
 * <b>art still to come</b>: put a PNG at {@link #WORLD_ART} and the disc shows it instead (no code change).</li>
 * </ul>
 * Sizes follow the Speed Force portal of Legends Mod Core (LGPL-3.0): its pale energy bloom ({@link #ENERGY_WHITE}), its
 * swirl's size ({@link #SWIRL_SIZE}), the lightning's and energy's sizes and speeds, and the 15-tick life its effects run on
 * ({@link #CYCLE_TICKS}).
 */
public final class ChronoWormholeArt {
	// ---- from Legends Mod Core's speedforce_portal.fx (LGPL-3.0) ----
	/** The bloom colour of its paler energy smoke. */
	static final int ENERGY_WHITE = 0xF1F8FF;
	/** Its swirl's size, its lightning's size range, its energy's size range. */
	static final float SWIRL_SIZE = 8.0F, LIGHTNING_SIZE_MIN = 4.8F, LIGHTNING_SIZE_MAX = 7.2F, ENERGY_SIZE_MIN = 1.5F, ENERGY_SIZE_MAX = 1.9F;
	/** The speeds (blocks a second) of its lightning and its energy, and the life of every effect in it (ticks). */
	static final float LIGHTNING_SPEED = 5.0F, ENERGY_SPEED = 2.0F;
	static final int CYCLE_TICKS = 15;

	// ---- ours ----
	/** The dark of space round the drag's world. */
	static final int SPACE = 0x04060F;
	/** The world from orbit's art: a PNG here replaces the flat stand-in (an art thread's job; nothing is painted by code). */
	static final Identifier WORLD_ART = JaymosPowers.id("textures/fx/world_from_orbit.png");
	/** The stand-in's blue and white. */
	static final int SEA = 0x1F5FBF, CLOUD = 0xFFFFFF;

	/** The hole: how big it is (blocks across the radius: the swirl's size scaled), its arms, their length in steps, how fast they turn. */
	static final float HOLE_RADIUS = SWIRL_SIZE * 0.3F;
	static final int ARMS = 3, ARM_STEPS = 14;
	static final float ARM_TWIST = 0.42F, ARM_SPIN = 0.35F;
	/** The tunnel: the wall's radius, the streak ribbons' radius and count, where it runs from and to (along the run). */
	static final float WALL_RADIUS = 3.6F, RIBBON_RADIUS = 3.4F;
	static final int RIBBONS = 28;
	static final double BACK = -12.0, FAR = 78.0;
	/** The camera rides this far behind the runner and this high (blocks). */
	static final double CAMERA_BACK = 3.3, CAMERA_UP = 1.25;
	/** The drag film's acts, as shares of it: the tunnel out, the world, the tunnel back, then the live world. */
	static final float ACT_WORLD = 0.28F, ACT_BACK = 0.6F, ACT_LIVE = 0.8F;
	/** Stand-in world: the disc's radius and how far it is at the start and end of its act (blocks). */
	static final float DISC_RADIUS = 52.0F;
	static final double DISC_FAR = 130.0, DISC_NEAR = 62.0;
	/** The window: half its width and height, how far across the tunnel and up its middle is, how square its corners are (2 is round), how wide its hot edge spreads (of its size). */
	static final float WINDOW_WIDE = 1.3F, WINDOW_HIGH = 0.81F, WINDOW_SQUARE = 3.4F, WINDOW_EDGE = 0.2F;
	static final double WINDOW_ACROSS = 1.55, WINDOW_UP = 0.15;
	/** Going through it: how near it ends (blocks ahead of the camera) and how big, so it covers the widest view. */
	static final double WINDOW_END = 1.2;
	static final float WINDOW_GROWS = 2.9F;
	/** How far the tunnel slides under a full lean (blocks). */
	static final double LEAN = 1.2;

	private static final float[] RIB_ANGLE = new float[RIBBONS], RIB_WIDTH = new float[RIBBONS], RIB_BASE = new float[RIBBONS],
		RIB_SPEED = new float[RIBBONS], RIB_LENGTH = new float[RIBBONS];
	private static final int STARS = 60;
	private static final float[] STAR_ANGLE = new float[STARS], STAR_Z = new float[STARS];

	static {
		RandomSource random = RandomSource.create(6120L);
		for (int i = 0; i < RIBBONS; i++) {
			RIB_ANGLE[i] = (i + random.nextFloat() * 0.8F) / RIBBONS * Mth.TWO_PI;
			RIB_WIDTH[i] = 0.07F + random.nextFloat() * 0.14F;
			RIB_BASE[i] = random.nextFloat() * (float)(FAR - BACK);
			// the lightning's speed (a second's travel) and the energy's, each a tick's worth
			RIB_SPEED[i] = (ENERGY_SPEED + random.nextFloat() * (LIGHTNING_SPEED - ENERGY_SPEED)) * 0.9F;
			RIB_LENGTH[i] = LIGHTNING_SIZE_MIN + random.nextFloat() * (LIGHTNING_SIZE_MAX - LIGHTNING_SIZE_MIN) + 4.0F;
		}
		for (int i = 0; i < STARS; i++) {
			STAR_ANGLE[i] = random.nextFloat() * Mth.TWO_PI;
			STAR_Z[i] = (float)(BACK + random.nextFloat() * (FAR - BACK));
		}
	}

	/** The film now: its shot, length, the way it runs, the foe being dragged, and whether the world's art is there. */
	private static boolean active;
	private static int shot, length, foeId = -1;
	private static Vec3 dir = new Vec3(0.0, 0.0, 1.0);
	private static boolean artThere;
	/** Which trip the next film is, as the server said, and the look of the one playing. */
	private static int bound;
	private static boolean leads = true;
	private static ChronoTunnelLook look = ChronoTunnelLook.of(ChronoWormhole.FATE_FUTURE);

	private ChronoWormholeArt() {
	}

	static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(ChronoWormholeArt::render);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (active && !minecraft.isPaused()) {
				ChronoWindow.tick(minecraft);
			}
		});
	}

	/** The server says which trip the film about to start is ({@code ChronoWormhole.FATE_*}), and whether you lead it. */
	static void bound(int kind, boolean leading) {
		bound = kind;
		leads = leading;
	}

	/** The trip you're on is over: so is its tunnel, if it still plays. */
	static void landed() {
		if (active && shot == UltimateFilm.WORMHOLE) {
			UltimateCinematic.finish();
		}
	}

	/** A film starts for you ({@code at}: a point ahead on the run for the wormhole, the foe for the drag). */
	public static void begin(LocalPlayer self, int shotKind, int ticks, Vec3 at, int target) {
		shot = shotKind;
		length = Math.max(1, ticks);
		foeId = shotKind == UltimateFilm.DRAG ? target : -1;
		Vec3 way = shotKind == UltimateFilm.WORMHOLE ? at.subtract(self.position()).horizontal() : Vec3.directionFromRotation(0.0F, self.getYRot());
		dir = way.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : way.normalize();
		artThere = Minecraft.getInstance().getResourceManager().getResource(WORLD_ART).isPresent();
		look = ChronoTunnelLook.of(shotKind == UltimateFilm.DRAG ? ChronoWormhole.FATE_DRAG : bound);
		if (shotKind == UltimateFilm.WORMHOLE) {
			ChronoWindow.begin(Minecraft.getInstance(), length, leads);
		}
		active = true;
	}

	/** Your film is over (played out or skipped): the server is told, and the trip lands. */
	public static void end() {
		if (!active) {
			return;
		}
		active = false;
		ChronoWindow.end();
		if (ClientPlayNetworking.canSend(ChronoWormhole.FilmEnd.TYPE)) {
			ClientPlayNetworking.send(new ChronoWormhole.FilmEnd());
		}
	}

	/** Which act of the film {@code t} (0-1) is in: 0 the tunnel, 1 the world, 2 the tunnel back, 3 the live world. */
	private static int act(float t) {
		if (shot != UltimateFilm.DRAG) {
			return 0;
		}
		return t < ACT_WORLD ? 0 : t < ACT_BACK ? 1 : t < ACT_LIVE ? 2 : 3;
	}

	/** The camera this frame ({x, y, z, yaw, pitch, roll}). */
	public static double[] view(LocalPlayer self, float partial, float t) {
		Vec3 base = self.getPosition(partial);
		float time = self.tickCount + partial;
		// (the act as it's drawn: with Reduced motion t is only ever the shot's start or its end)
		if (act(UltimateCinematic.progress(partial)) == 3) {
			// back in the live world: low and close, sweeping round for the uppercut and the slam
			double angle = Math.atan2(dir.z, dir.x) + Math.toRadians(150.0 + 70.0 * (t - ACT_LIVE) / (1.0F - ACT_LIVE));
			Vec3 pos = base.add(Math.cos(angle) * 3.2, 1.3, Math.sin(angle) * 3.2);
			return UltimateCinematic.aimed(pos, base.add(0.0, 1.5, 0.0).add(dir.scale(1.2)), 0.0F);
		}
		Vec3 pos = base.add(0.0, CAMERA_UP, 0.0).subtract(dir.scale(CAMERA_BACK));
		Vec3 look = base.add(0.0, CAMERA_UP - 0.1, 0.0).add(dir.scale(10.0));
		// a slow sway of the horizon (none with Reduced motion)
		float roll = MotionSettings.reduced() ? 0.0F : Mth.sin(time * 0.31F) * 4.0F;
		return UltimateCinematic.aimed(pos, look, roll);
	}

	// ---------------------------------------------------------------- the film

	private static void render(LevelRenderContext context) {
		if (!active || !UltimateCinematic.filming()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float t = Mth.clamp(UltimateCinematic.progress(partial), 0.0F, 1.0F);
		int act = act(t);
		if (act == 3) {
			return;
		}
		float time = (minecraft.level.getGameTime() % 4000L) + partial;
		SubmitNodeCollector collector = context.submitNodeCollector();
		PoseStack poseStack = context.poseStack();
		Frame run = Frame.of(dir);
		// a lean slides the whole tunnel across, so the runner goes the other way in it
		Frame frame = shot == UltimateFilm.WORMHOLE ? run.slid(-ChronoWindow.lean(partial) * LEAN) : run;
		// the camera sits at the origin of this space, a little behind the runner, looking down the run
		// Each trip's darker colours at the mouth, warming to its bright ones. Keep the drag's orbit intact.
		float heat = shot == UltimateFilm.WORMHOLE ? Mth.clamp((t - 0.46F) / 0.34F, 0, 1) : 0;
		// with Reduced motion the wall, its ribbons and its folds hold still
		float flow = MotionSettings.reduced() ? 0.0F : time;
		drawWall(collector, poseStack, frame, flow, act == 1, heat);
		if (act == 1) {
			float u = (t - ACT_WORLD) / (ACT_BACK - ACT_WORLD);
			drawWorld(collector, poseStack, frame, time, u);
		} else {
			float u = shot == UltimateFilm.WORMHOLE ? t : act == 0 ? t / ACT_WORLD * 0.5F : 0.5F + (t - ACT_BACK) / (ACT_LIVE - ACT_BACK) * 0.5F;
			drawRibbons(collector, poseStack, frame, flow, heat);
			if (shot == UltimateFilm.WORMHOLE) {
				drawPassage(collector, poseStack, frame, t, heat);
				drawWindow(collector, poseStack, run, frame, time, t, ChronoWindow.through(partial), heat);
			}
			drawSphere(collector, poseStack, frame, time, u, heat);
		}
		if (shot != UltimateFilm.WORMHOLE || ChronoWindow.through(partial) < 0.4F) {
			drawRunner(collector, poseStack, run, time);
		}
	}

	/** The wall of the tunnel: dark light the world can't be seen through (deep black in space). */
	private static void drawWall(SubmitNodeCollector collector, PoseStack poseStack, Frame frame, float time, boolean space, float heat) {
		int color = 0xFF000000 | (space ? SPACE : mixRgb(look.wallNear(), look.wallFar(), heat));
		Vec3 a = frame.at(0.0, 0.0, BACK), b = frame.at(0.0, 0.0, FAR);
		float v0 = -time * 0.9F, v1 = v0 + (float)(FAR - BACK) * 0.25F;
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false),
			(pose, buffer) -> MagicFxClient.tube(buffer, pose, a, b, WALL_RADIUS, color, v0, v1));
		if (space) {
			// stars on the wall
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false), (pose, buffer) -> {
				for (int i = 0; i < STARS; i++) {
					double z = STAR_Z[i];
					Vec3 p = frame.radial(STAR_ANGLE[i], WALL_RADIUS - 0.2, z);
					MagicFxClient.tube(buffer, pose, p, p.add(frame.dir.scale(0.12)), 0.05F, 0xFFFFFFFF, 0.0F, 1.0F);
				}
			});
		}
	}

	/** Ribbons in the trip's colours streaking toward the camera along the wall. */
	private static void drawRibbons(SubmitNodeCollector collector, PoseStack poseStack, Frame frame, float time, float heat) {
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			float period = (float)(FAR - BACK);
			for (int i = 0; i < RIBBONS; i++) {
				// each runs in from the far end and out past the camera, then comes in again
				double z0 = BACK + Mth.positiveModulo(RIB_BASE[i] - time * RIB_SPEED[i] * 3.0F, period);
				double z1 = Math.min(FAR, z0 + RIB_LENGTH[i]);
				float wNear = RIB_WIDTH[i], wFar = RIB_WIDTH[i] * 0.3F;
				// one in three is the bright colour, and more of the rest go to it on the way
				int rgb = i % 3 == 0 ? look.streakFar() : mixRgb(look.streakNear(), look.streakFar(), heat * (i % 4) * 0.2F);
				int nearColor = 0xA0 << 24 | rgb, farColor = 0x28 << 24 | rgb;
				Vec3 a0 = frame.radial(RIB_ANGLE[i] - wNear, RIBBON_RADIUS, z0), a1 = frame.radial(RIB_ANGLE[i] + wNear, RIBBON_RADIUS, z0);
				Vec3 b0 = frame.radial(RIB_ANGLE[i] - wFar, RIBBON_RADIUS, z1), b1 = frame.radial(RIB_ANGLE[i] + wFar, RIBBON_RADIUS, z1);
				quad(buffer, pose, a0, nearColor, 0.0F, 0.0F, a1, nearColor, 1.0F, 0.0F, b1, farColor, 1.0F, 1.0F, b0, farColor, 0.0F, 1.0F);
			}
		});
	}

	/** Successive off-centre openings pass the camera. Each dark lip curls around a clear sightline. */
	private static void drawPassage(SubmitNodeCollector collector, PoseStack stack, Frame frame, float t, float heat) {
		boolean low = com.jaymospowers.client.LowEndMode.on();
		int folds = low ? 4 : 8, steps = low ? 16 : 32;
		int rim = mixRgb(look.rimNear(), look.rimFar(), heat), shadow = look.shadow();
		// the folds this side of the window draw back from its wall, so nothing crosses the view through it
		double window = ChronoWindow.along(t);
		float side = ChronoWindow.side();
		float clear = ChronoWindow.open(t);
		float travel = MotionSettings.reduced() ? 0.0F : t * (0.6F + 0.4F * t) * 110;
		collector.submitCustomGeometry(stack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			for (int i = 0; i < folds; i++) {
				float z = Mth.positiveModulo(i * 48.0F / folds - travel, 48.0F);
				float twist = (z + travel) * 0.17F;
				float fade = Math.min(1, Math.min(z / 3, (48 - z) / 12)) * Mth.clamp((0.94F - t) * 10, 0, 1);
				int dark = (int)(fade * 218) << 24 | shadow;
				int light = (int)(fade * 175) << 24 | rim;
				Vec3 offset = frame.across(twist, 0.54);
				Vec3 outer = null, inner = null, edge = null;
				for (int j = 0; j <= steps; j++) {
					float a = j * Mth.TWO_PI / steps;
					float radius = 2.28F + 0.38F * Mth.sin(3 * a + twist) + 0.2F * Mth.sin(2 * a - twist);
					if (z < window) {
						radius = Mth.lerp(clear * Mth.clamp(Mth.cos(a) * side * 1.8F, 0.0F, 1.0F), radius, 3.5F);
					}
					Vec3 o = frame.radial(a, 3.55, z);
					Vec3 n = frame.radial(a, radius, z + 1.5).add(offset);
					Vec3 e = frame.radial(a, radius - 0.13, z + 1.55).add(offset);
					if (outer != null) {
						quad(buffer, pose, outer, dark, 0, 0, o, dark, 1, 0, n, dark, 1, 1, inner, dark, 0, 1);
						quad(buffer, pose, inner, light, 0, 0, n, light, 1, 0, e, rim, 1, 1, edge, rim, 0, 1);
					}
					outer = o;
					inner = n;
					edge = e;
				}
			}
		});
	}

	/** The pale glowing sphere at the vanishing point, ringed with ripples. */
	private static void drawSphere(SubmitNodeCollector collector, PoseStack poseStack, Frame frame, float time, float u, float heat) {
		double z = shot == UltimateFilm.WORMHOLE ? Mth.lerp(u, 50.0F, 40.0F) : 36.0;
		float radius = 1.6F;
		Vec3 c = frame.at(0.0, 0.0, z);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false),
			(pose, buffer) -> MagicFxClient.sphere(buffer, pose, c, radius, 0xFF000000 | look.heart(), time * 0.01F, 0.0F));
		MagicFxClient.drawOrb(collector, poseStack, c, radius * 2.2F, look.glow(), time, 0.8F);
		// ripples running out round it
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			for (int k = 0; k < 3; k++) {
				float phase = Mth.positiveModulo(time / CYCLE_TICKS + k / 3.0F, 1.0F);
				float r = radius * (1.4F + phase * 2.4F);
				int color = (int)(0x90 * (1.0F - phase)) << 24 | ENERGY_WHITE;
				ring(buffer, pose, frame, c, r, 0.05F + 0.04F * phase, color);
			}
		});
	}

	/**
	 * The window: the land at the far end (or the trip's own light until it has come) in a square-shouldered oval, a hot edge
	 * bleeding off it into the wall. {@code through} (0-1): it swings out of the wall over the runner and the whole view.
	 */
	private static void drawWindow(SubmitNodeCollector collector, PoseStack poseStack, Frame run, Frame frame, float time, float t, float through, float heat) {
		float open = ChronoWindow.open(t);
		if (open <= 0.0F) {
			return;
		}
		float k = through * through * (3.0F - 2.0F * through);
		Vec3 c = frame.at(ChronoWindow.side() * WINDOW_ACROSS, WINDOW_UP, ChronoWindow.along(t)).lerp(run.at(0.0, 0.0, WINDOW_END), k);
		float size = open * Mth.lerp(k, 1.0F, WINDOW_GROWS);
		int steps = com.jaymospowers.client.LowEndMode.on() ? 24 : 48;
		Identifier picture = ChronoWindow.picture();
		int heart = 0xFF000000 | look.heart(), edge = mixRgb(look.rimNear(), look.rimFar(), heat);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(picture == null ? BeaconRenderer.BEAM_LOCATION : picture, false), (pose, buffer) -> {
			Vec3 last = null;
			float lu = 0.0F, lv = 0.0F;
			for (int i = 0; i <= steps; i++) {
				float a = i * Mth.TWO_PI / steps, r = oval(a);
				float x = Mth.cos(a) * r, y = Mth.sin(a) * r;
				Vec3 p = onWindow(run, c, x, y, size);
				float u = 0.5F + 0.5F * x, v = 0.5F - 0.5F * y;
				if (last != null) {
					int middle = picture == null ? heart : 0xFFFFFFFF, outer = picture == null ? 0xFF000000 | look.glow() : 0xFFFFFFFF;
					quad(buffer, pose, c, middle, 0.5F, 0.5F, c, middle, 0.5F, 0.5F, p, outer, u, v, last, outer, lu, lv);
				}
				last = p;
				lu = u;
				lv = v;
			}
		});
		// a hair nearer than the picture: a white-hot lip, then the glow running out from it
		Vec3 lip = c.subtract(run.dir.scale(0.03));
		float beat = 1.0F + 0.12F * Mth.sin(time * 0.7F);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			for (int i = 0; i < steps; i++) {
				float a0 = i * Mth.TWO_PI / steps, a1 = (i + 1) * Mth.TWO_PI / steps;
				float r0 = oval(a0), r1 = oval(a1);
				float x0 = Mth.cos(a0) * r0, y0 = Mth.sin(a0) * r0, x1 = Mth.cos(a1) * r1, y1 = Mth.sin(a1) * r1;
				float flare0 = 1.0F + WINDOW_EDGE * beat * (1.0F + 0.35F * Mth.sin(a0 * 5.0F + time * 0.4F));
				float flare1 = 1.0F + WINDOW_EDGE * beat * (1.0F + 0.35F * Mth.sin(a1 * 5.0F + time * 0.4F));
				band(buffer, pose, run, lip, size, x0, y0, x1, y1, 0.9F, 0.9F, heart & 0xFFFFFF, 1.0F, 1.0F, 0xF0000000 | heart);
				band(buffer, pose, run, lip, size, x0, y0, x1, y1, 1.0F, 1.0F, 0xF0000000 | heart, 1.05F, 1.05F, 0xE0000000 | edge);
				band(buffer, pose, run, lip, size, x0, y0, x1, y1, 1.05F, 1.05F, 0xE0000000 | edge, flare0, flare1, edge);
			}
		});
	}

	/** How far out the window's edge is at {@code angle}: 1 along its middle lines, more toward its square shoulders. */
	private static float oval(float angle) {
		return (float)Math.pow(Math.pow(Math.abs(Mth.cos(angle)), WINDOW_SQUARE) + Math.pow(Math.abs(Mth.sin(angle)), WINDOW_SQUARE), -1.0 / WINDOW_SQUARE);
	}

	private static Vec3 onWindow(Frame run, Vec3 c, float x, float y, float size) {
		return c.add(run.side.scale(x * WINDOW_WIDE * size)).add(run.up.scale(y * WINDOW_HIGH * size));
	}

	/** A piece of the window's edge, from {@code in} to {@code out} times its size at each end. */
	private static void band(VertexConsumer buffer, PoseStack.Pose pose, Frame run, Vec3 c, float size, float x0, float y0, float x1, float y1, float in0,
		float in1, int inner, float out0, float out1, int outer) {
		quad(buffer, pose, onWindow(run, c, x0, y0, size * in0), inner, 0.0F, 0.0F, onWindow(run, c, x1, y1, size * in1), inner, 1.0F, 0.0F,
			onWindow(run, c, x1, y1, size * out1), outer, 1.0F, 1.0F, onWindow(run, c, x0, y0, size * out0), outer, 0.0F, 1.0F);
	}

	/** Bright lightning trailing off the runner, back past the camera. */
	private static void drawRunner(SubmitNodeCollector collector, PoseStack poseStack, Frame frame, float time) {
		Vec3 back = frame.at(0.0, -0.3, CAMERA_BACK - 0.4);
		int phase = (int)(time / 2.0F);
		// out to the walls round the view, not across it: the way ahead and the window stay clear
		// (and half of them once it's near)
		int step = shot == UltimateFilm.WORMHOLE && ChronoWindow.along(UltimateCinematic.progress(0.0F)) < 20.0 ? 2 : 1;
		for (int i = 0; i < 6; i += step) {
			float angle = Mth.TWO_PI * (i + 0.5F) / 6.0F + 0.3F * Mth.sin(i * 2.1F + phase);
			Vec3 end = frame.radial(angle, 3.0, 0.4 - 0.3 * i);
			MagicFxClient.drawBolt(collector, poseStack, back, end, 0.035F, look.bolt(), 4100 + i * 17, phase, 0.15F + 0.1F * (i % 3));
		}
		if (foeId >= 0) {
			// the foe dragged along beside the runner: a dark shape on a lightning leash (no art for it, only its size)
			Entity foe = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(foeId);
			float w = foe == null ? 0.6F : foe.getBbWidth(), h = foe == null ? 1.8F : foe.getBbHeight();
			Vec3 feet = frame.at(0.9, -1.0 + Math.sin(time * 0.4) * 0.1, CAMERA_BACK + 1.1);
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false),
				(pose, buffer) -> MagicFxClient.tube(buffer, pose, feet, feet.add(0.0, h, 0.0), w * 0.5F, 0xFF10131E, 0.0F, 1.0F));
			MagicFxClient.drawBolt(collector, poseStack, back, feet.add(0.0, h * 0.5, 0.0), 0.1F, look.bolt(), 4200, phase, 0.2F);
		}
	}

	/** The world from orbit's stand-in: a flat blue disc with white swirls turning on it, growing as the camera falls toward it. */
	private static void drawWorld(SubmitNodeCollector collector, PoseStack poseStack, Frame frame, float time, float u) {
		double z = Mth.lerp(u, DISC_FAR, DISC_NEAR);
		Vec3 c = frame.at(0.0, 0.0, z);
		float spin = time * 0.012F;
		if (artThere) {
			// the art thread's picture, turning slowly
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(WORLD_ART, false),
				(pose, buffer) -> fan(buffer, pose, frame, c, DISC_RADIUS, 0xFFFFFFFF, 0xFFFFFFFF, spin, true));
			return;
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false), (pose, buffer) -> {
			fan(buffer, pose, frame, c, DISC_RADIUS, 0xFF000000 | SEA, 0xFF000000 | mixRgb(SEA, 0x050A20, 0.55F), spin, false);
		});
		// white swirls: arms of cloud spiralling out of the middle
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true), (pose, buffer) -> {
			for (int arm = 0; arm < 6; arm++) {
				Vec3 last = null;
				for (int k = 0; k <= 18; k++) {
					float r = DISC_RADIUS * (0.12F + 0.8F * k / 18.0F);
					float angle = spin * 2.0F + arm * Mth.TWO_PI / 6.0F + k * 0.18F;
					Vec3 p = c.add(frame.side.scale(Mth.cos(angle) * r)).add(frame.up.scale(Mth.sin(angle) * r)).subtract(frame.dir.scale(0.4));
					if (last != null) {
						int color = (int)(0xB0 * (1.0F - k / 22.0F)) << 24 | CLOUD;
						MagicFxClient.tube(buffer, pose, last, p, 1.4F * (1.0F - k / 24.0F) + 0.3F, color, 0.0F, 1.0F);
					}
					last = p;
				}
			}
		});
	}

	// ---------------------------------------------------------------- the hole in the world

	/**
	 * A wormhole standing in the world, camera-relative at {@code at}, its swirl turned to face down {@code way}: three arms
	 * in its trip's colours turning about a glowing heart, a rim, and bolts jumping in to the middle. {@code open} (0-1) is how
	 * far it has torn open (or is closing); {@code time} runs the turning.
	 */
	static void drawHole(SubmitNodeCollector collector, PoseStack poseStack, Vec3 at, Vec3 way, float time, float open, ChronoTunnelLook look) {
		if (open <= 0.01F) {
			return;
		}
		Frame frame = Frame.of(way);
		float radius = HOLE_RADIUS * open;
		int rimColour = look.rimNear();
		int arcColour = look.streakFar();
		MagicFxClient.drawOrb(collector, poseStack, at, radius * 0.9F, look.glow(), time, open);
		MagicFxClient.drawOrb(collector, poseStack, at, radius * 0.35F, ENERGY_WHITE, time + 9.0F, open);
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, false), (pose, buffer) -> {
			for (int arm = 0; arm < ARMS; arm++) {
				Vec3 last = null;
				for (int k = 1; k <= ARM_STEPS; k++) {
					float r = radius * k / ARM_STEPS;
					float angle = arm * Mth.TWO_PI / ARMS + k * ARM_TWIST - time * ARM_SPIN;
					Vec3 p = at.add(frame.side.scale(Mth.cos(angle) * r)).add(frame.up.scale(Mth.sin(angle) * r));
					if (last != null) {
						int rgb = (k + arm) % 3 == 0 ? ENERGY_WHITE : (k + arm) % 2 == 0 ? rimColour : arcColour;
						MagicFxClient.tube(buffer, pose, last, p, 0.11F - 0.05F * k / ARM_STEPS, 0xFF000000 | rgb, time * 0.05F, time * 0.05F + 0.4F);
					}
					last = p;
				}
			}
		});
		collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(BeaconRenderer.BEAM_LOCATION, true),
			(pose, buffer) -> ring(buffer, pose, frame, at, radius, 0.14F, 0xB0000000 | rimColour));
		int phase = (int)(time / 2.0F);
		for (int i = 0; i < 3; i++) {
			float angle = (phase * 1.7F + i * 2.1F);
			Vec3 rim = at.add(frame.side.scale(Mth.cos(angle) * radius)).add(frame.up.scale(Mth.sin(angle) * radius));
			MagicFxClient.drawBolt(collector, poseStack, rim, at, 0.09F * open, arcColour, 9000 + i * 31, phase, 0.2F);
		}
	}

	// ---------------------------------------------------------------- shapes

	/** A basis for a run: along it, and the two sides across it. */
	private static final class Frame {
		final Vec3 dir, side, up, slide;

		private Frame(Vec3 dir, Vec3 side, Vec3 up, Vec3 slide) {
			this.dir = dir;
			this.side = side;
			this.up = up;
			this.slide = slide;
		}

		/** The same, its line slid {@code across}. */
		Frame slid(double across) {
			return new Frame(this.dir, this.side, this.up, this.side.scale(across));
		}

		static Frame of(Vec3 way) {
			Vec3 d = way.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : way.normalize();
			Vec3 up = Math.abs(d.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
			Vec3 side = d.cross(up).normalize();
			return new Frame(d, side, side.cross(d).normalize(), Vec3.ZERO);
		}

		/** A point {@code ahead} along the run and {@code across}, {@code high} off its line. */
		Vec3 at(double across, double high, double ahead) {
			return this.slide.add(dir.scale(ahead)).add(side.scale(across)).add(up.scale(high));
		}

		/** A point on a circle of {@code radius} round the run at {@code angle}, {@code ahead} along it. */
		Vec3 radial(float angle, double radius, double ahead) {
			return this.slide.add(dir.scale(ahead)).add(this.across(angle, radius));
		}

		/** The step from the run's line to that circle. */
		Vec3 across(float angle, double radius) {
			return side.scale(Mth.cos(angle) * radius).add(up.scale(Mth.sin(angle) * radius));
		}
	}

	/** A ring of {@code radius} about {@code c}, in the plane across the run, made of short tubes. */
	private static void ring(VertexConsumer buffer, PoseStack.Pose pose, Frame frame, Vec3 c, float radius, float thick, int color) {
		int segments = 28;
		Vec3 last = c.add(frame.side.scale(radius));
		for (int i = 1; i <= segments; i++) {
			float angle = Mth.TWO_PI * i / segments;
			Vec3 p = c.add(frame.side.scale(Mth.cos(angle) * radius)).add(frame.up.scale(Mth.sin(angle) * radius));
			MagicFxClient.tube(buffer, pose, last, p, thick, color, 0.0F, 1.0F);
			last = p;
		}
	}

	/** A disc facing down the run, {@code radius} across, a fan of wedges: {@code inner} at the middle, {@code outer} at the rim; the whole texture over it if {@code mapped}. */
	private static void fan(VertexConsumer buffer, PoseStack.Pose pose, Frame frame, Vec3 c, float radius, int inner, int outer, float spin, boolean mapped) {
		int wedges = 40;
		for (int i = 0; i < wedges; i++) {
			float a0 = Mth.TWO_PI * i / wedges + spin, a1 = Mth.TWO_PI * (i + 1) / wedges + spin;
			Vec3 p0 = c.add(frame.side.scale(Mth.cos(a0) * radius)).add(frame.up.scale(Mth.sin(a0) * radius));
			Vec3 p1 = c.add(frame.side.scale(Mth.cos(a1) * radius)).add(frame.up.scale(Mth.sin(a1) * radius));
			float u0 = mapped ? 0.5F + 0.5F * Mth.cos(a0 - spin) : 0.0F, v0 = mapped ? 0.5F + 0.5F * Mth.sin(a0 - spin) : 0.0F;
			float u1 = mapped ? 0.5F + 0.5F * Mth.cos(a1 - spin) : 0.0F, v1 = mapped ? 0.5F + 0.5F * Mth.sin(a1 - spin) : 1.0F;
			quad(buffer, pose, c, inner, mapped ? 0.5F : 0.5F, 0.5F, c, inner, 0.5F, 0.5F, p1, outer, u1, v1, p0, outer, u0, v0);
		}
	}

	/** Four corners, each with its own colour, drawn both ways round. */
	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ca, float ua, float va, Vec3 b, int cb, float ub, float vb, Vec3 c,
		int cc, float uc, float vc, Vec3 d, int cd, float ud, float vd) {
		vertex(buffer, pose, a, ca, ua, va);
		vertex(buffer, pose, b, cb, ub, vb);
		vertex(buffer, pose, c, cc, uc, vc);
		vertex(buffer, pose, d, cd, ud, vd);
		vertex(buffer, pose, d, cd, ud, vd);
		vertex(buffer, pose, c, cc, uc, vc);
		vertex(buffer, pose, b, cb, ub, vb);
		vertex(buffer, pose, a, ca, ua, va);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, int color, float u, float v) {
		buffer.addVertex(pose, (float)p.x, (float)p.y, (float)p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	private static int mixRgb(int a, int b, float t) {
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF));
		int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return r << 16 | g << 8 | bl;
	}
}
