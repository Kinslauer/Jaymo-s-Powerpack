package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.incursion.Endings;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.MoonDrift;
import com.jaymospowers.power.zfighter.incursion.Upfall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.power.zfighter.pangaea.PangaeaSky;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The world an {@link Incursion} brings, as it's seen: a ball in deep space among the rest ({@link #deep}), and in the sky of
 * the world it is falling on ({@link #render}), hanging in one place and as wide as it would really look from there
 * ({@link Incursion#halfWidth}), so it goes from a second moon to most of the sky. It climbs as it comes. Drawn round the
 * camera at the edge of what is loaded, as the Verdant World's giant is ({@code VerdantSkyClient}), so the land hides it.
 * Three pictures, side by side: a living world with its lights, a dead one, and the cracks that spread over either as it's
 * broken ({@code textures/environment/falling_world.png}, {@code tools/gen_falling_world.py}). Beaten, it falls back into the
 * dark or comes apart ({@link #over}).
 */
public final class FallingWorldClient {
	// ---- tuning ----
	/** Its colour where it's marked (rgb). */
	static final int RGB = 0xFF5A44;
	/** The most of the sky it may take (degrees, half its width). */
	static final double MOST_DEGREES = 78.0;
	/** How strongly it shows by day (0-1; whole at night). */
	static final float DAY_ALPHA = 0.8F;
	/** Drawn this share of the loaded distance away, and never nearer than this many blocks; in the high sky, between its planet and its dome. */
	static final float DISTANCE_SHARE = 0.85F, LEAST_DISTANCE = 96.0F, HIGH_SKY_DISTANCE = 56.0F;
	/** Its ball in the sky: rings out from the middle, pieces round. */
	static final int RINGS = 10, SEGMENTS = 32;
	/** How much of its picture's cell the disc fills (the rest is clear). */
	static final float DISC = 0.94F;
	/** How far it turns while you watch (radians a tick): once in about two days. */
	static final double TURN = Math.PI * 2.0 / 48000.0;
	/** Beaten, how long it's still seen (ticks), and pushed away, how fast it picks up (blocks a tick, each tick). */
	static final int OVER_TICKS = 320;
	static final double OFF = 0.35;
	/** Broken, it comes apart over the land as if it were this far off (blocks). */
	private static final double AWAY = 1000.0;
	/** The five pictures' middles across, and half of one's width. */
	private static final float LIVING = 1.0F / 10.0F, DEAD = 3.0F / 10.0F, CRACKS = 5.0F / 10.0F, WROTH = 7.0F / 10.0F, STRIPPED = 9.0F / 10.0F, HALF_CELL = 1.0F / 10.0F;

	/** Its night side in deep space (rgb its picture is tinted to): it burns, so it's never lost in the dark. */
	static final int NIGHT = 0x9A8C88;

	static final Identifier PICTURE = JaymosPowers.id("textures/environment/falling_world.png");

	/** One to be seen: as it stands, or as it stood if it's been beaten, how long ago that was (ticks; -1 while it falls), and whether it was broken. */
	record Seen(Incursion.State state, int overFor, boolean broken) {
		private boolean falls() {
			return this.overFor < 0;
		}

		/** Where it is now: pushed away, that's further off. */
		private Incursion.State now() {
			return this.falls() || this.broken ? this.state : new Incursion.State(this.state.target(), this.state.kind(),
				this.state.gap() + OFF * this.overFor * this.overFor, this.state.turn(), this.state.pushed(), this.state.cracked());
		}
	}

	/** Those that were beaten and aren't gone yet, the last of them first. */
	private static List<Seen> over = List.of();
	/** The most of them seen in deep space at once, each on a shell of its own ({@link HighSkyClient}): two falling, and one that's just been beaten. */
	static final int AT_ONCE = 3;

	private FallingWorldClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Incursion.Sync.TYPE, (payload, ctx) -> {
			Incursion.seen(payload.states(), payload.lost(), payload.out());
			SpaceFlight.joined(payload.joined());
		});
		ClientPlayNetworking.registerGlobalReceiver(PangaeaSky.Over.TYPE, (payload, ctx) -> PangaeaSky.seen(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PangaeaSky.forget());
		ClientPlayNetworking.registerGlobalReceiver(Endings.Over.TYPE, (payload, ctx) -> {
			over = Stream.concat(Stream.of(new Seen(payload.state(), 0, payload.broken())), over.stream()).toList();
			if (payload.broken()) {
				struck(payload.state());
			}
			Upfall.seenOver(payload.state(), payload.broken());
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			Incursion.seen(List.of(), 0, 0);
			SpaceFlight.joined(false);
			over = List.of();
			Upfall.unseen();
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null && !minecraft.isPaused()) {
				WorldsBurst.tick();
				Incursion.drift();
				MoonDrift.tick(minecraft.level);
				Upfall.drift();
				if (!over.isEmpty()) {
					over = over.stream().map(s -> new Seen(s.state(), s.overFor() + 1, s.broken())).filter(s -> s.overFor() < OVER_TICKS).toList();
				}
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(FallingWorldClient::render);
		WorldsBurst.init();
	}

	/** The world this {@code kind} of falling world is, to be drawn as blocks ({@link WorldsBurst}). */
	static WorldsBurst.World picture(Incursion.Kind kind, Vec3 centre, double radius) {
		float across = DISC * HighSkyClient.BALL_RIM;
		return new WorldsBurst.World(centre, radius, PICTURE, middle(new Incursion.State(0, kind.ordinal(), 0.0, 0.0, 0.0F, 0.0F)), 0.5F, HALF_CELL * across, 0.5F * across, false);
	}

	/** It landed ({@code true}), or was broken on its way. */
	private static boolean landed(Incursion.State state) {
		return state.gap() <= 1.0;
	}

	/** The light of it, for whoever can see it: all white as it lands, less if it was broken far off. */
	private static void struck(Incursion.State state) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		boolean space = minecraft.level.dimension() == SpaceFlight.DEEP_SPACE;
		if (space || under(minecraft.level, minecraft.player.getEyeY(), state)) {
			WorldsBurst.flash(landed(state) ? 1.0F : 0.45F);
		}
	}

	/** Its picture's middle, across. */
	private static float middle(Incursion.State state) {
		return switch (state.what()) {
			case LIVING -> LIVING;
			case DEAD -> DEAD;
			case WROTH -> WROTH;
			case STRIPPED -> STRIPPED;
		};
	}

	/** Where its picture starts across {@link #PICTURE}, in cells from the left (seen small, beside another world's light: {@link SkyPlanets}). */
	static int cell(Incursion.State state) {
		return Math.round((middle(state) - HALF_CELL) / (2.0F * HALF_CELL));
	}

	/** How strongly its cracks show (0-1). */
	private static float cracks(Incursion.State state) {
		return state.cracked() <= 0.0F ? 0.0F : 0.2F + 0.8F * state.cracked();
	}

	/** Those to be seen in deep space now, falling or beaten and going; {@link #AT_ONCE} at most. */
	static List<Seen> falling() {
		List<Incursion.State> falling = Incursion.seen();
		if (falling.isEmpty() && over.isEmpty()) {
			return List.of();
		}
		List<Seen> all = new ArrayList<>();
		falling.forEach(state -> all.add(new Seen(state, -1, false)));
		// (told it's over before it's told what's falling: never both of the same)
		over.stream().filter(s -> falling.stream().noneMatch(f -> f.target() == s.state().target())).forEach(all::add);
		return all.size() > AT_ONCE ? all.subList(0, AT_ONCE) : all;
	}

	/** How far off each of {@link #falling} is from {@code camera}, as the shells are ordered (less its size, the squares of both), in {@code far} from {@code first} on. */
	static void far(Vec3 camera, double[] far, int first) {
		List<Seen> all = falling();
		for (int i = 0; i < AT_ONCE; i++) {
			Incursion.State state = i < all.size() ? all.get(i).now() : Incursion.State.QUIET;
			Vec3 centre = Incursion.centre(state);
			far[first + i] = centre == null ? Double.MAX_VALUE : centre.distanceToSqr(camera) - state.radius() * state.radius();
		}
	}

	/** In deep space: their balls, lit by the sun as the others are, or what's left of them, on {@code shells} from {@code first} on. Only those in the same galaxy. */
	static void deep(LevelRenderContext context, PoseStack poseStack, Vec3 camera, float[] shells, int first, int alpha) {
		List<Seen> all = falling();
		for (int i = 0; i < all.size(); i++) {
			Vec3 on = SpaceFlight.centre(all.get(i).state().target());
			if (on != null && FarShore.together(camera, on)) {
				deep(context, poseStack, all.get(i), camera, shells[first + i], alpha);
			}
		}
	}

	private static void deep(LevelRenderContext context, PoseStack poseStack, Seen seen, Vec3 camera, float shell, int alpha) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double turn = level.getGameTime() * TURN % (Math.PI * 2.0);
		if (seen.falls() || !seen.broken()) {
			whole(context, poseStack, seen.now(), camera, shell, alpha, turn);
		} else {
			Incursion.State was = seen.state();
			Vec3 centre = Incursion.centre(was);
			if (centre == null) {
				return;
			}
			// both of them, if it landed; and the ring of it
			float age = seen.overFor() + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
			Vec3 struck = SpaceFlight.centre(was.target());
			Vec3 toward = struck == null ? new Vec3(0.0, 1.0, 0.0) : struck.subtract(centre);
			WorldsBurst.apart(context, poseStack, picture(was.what(), centre, was.radius()), toward, age, camera, shell);
			WorldsBurst.World other = landed(was) && struck != null && was.target() != SpaceFlight.HOME ? WorldsBurst.world(was.target(), struck, SpaceFlight.size(was.target())) : null;
			if (other != null) {
				WorldsBurst.apart(context, poseStack, other, toward.scale(-1.0), age, camera, shell);
			}
			WorldsBurst.ring(context, poseStack, landed(was) ? centre.add(toward.scale(0.5)) : centre, was.radius(), toward, age, camera, shell);
		}
	}

	private static void whole(LevelRenderContext context, PoseStack poseStack, Incursion.State state, Vec3 camera, float shell, int alpha, double turn) {
		Vec3 centre = Incursion.centre(state);
		if (centre == null) {
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(PICTURE), (pose, buffer) ->
			ball(buffer, pose, centre, state.radius(), middle(state), camera, shell, alpha, turn));
		int cracks = Math.round(alpha * cracks(state));
		if (cracks > 0) {
			context.submitNodeCollector().order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(PICTURE), (pose, buffer) ->
				ball(buffer, pose, centre, state.radius() * 1.004, CRACKS, camera, shell - 0.1F, cracks, turn));
		}
	}

	private static void ball(VertexConsumer buffer, PoseStack.Pose pose, Vec3 centre, double radius, float mid, Vec3 camera, float shell, int alpha, double turn) {
		float across = DISC * HighSkyClient.BALL_RIM;
		HighSkyClient.ball(buffer, pose, centre, radius, mid, 0.5F, HALF_CELL * across, 0.5F * across, camera, shell, alpha, true, turn, NIGHT);
	}

	/** Whether the camera's {@code level} is the world it's falling on, somewhere with a sky. */
	private static boolean under(ClientLevel level, double y, Incursion.State state) {
		if (!state.on()) {
			return false;
		}
		if (state.target() != SpaceFlight.HOME) {
			return state.target() >= 0 && state.target() < ZFighterSpace.DESTS.length && ZFighterSpace.DESTS[state.target()].level() == level.dimension()
				&& !level.dimensionType().hasCeiling();
		}
		if (level.dimension() != Level.OVERWORLD) {
			return false;
		}
		// (a stacked world's bands under the ground have no sky)
		ResourceKey<Level> realm = Stacked.realm(level, y);
		return realm != Level.NETHER && realm != Level.END && !realm.identifier().getPath().equals("the_beneath");
	}

	private static Vec3 camera(LevelRenderContext context) {
		return context.levelState().cameraRenderState.pos;
	}

	/** The one in the sky of {@code level}, falling on it or just beaten; null for none. */
	private static @Nullable Seen above(ClientLevel level, double y) {
		for (Incursion.State state : Incursion.seen()) {
			if (under(level, y, state)) {
				return new Seen(state, -1, false);
			}
		}
		for (Seen seen : over) {
			if (under(level, y, seen.state())) {
				return seen;
			}
		}
		return null;
	}

	/** In the sky of the world it's falling on. */
	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		double y = context.levelState().cameraRenderState.pos.y;
		Seen seen = above(level, y);
		if (seen == null) {
			return;
		}
		Incursion.State state = seen.now();
		boolean high = Stacked.realm(level, y) == ZFighterHighSky.HIGH_SKY;
		float distance = high ? HIGH_SKY_DISTANCE : Math.max(LEAST_DISTANCE, minecraft.options.getEffectiveRenderDistance() * 16.0F * DISTANCE_SHARE);
		// (pushed off, it goes straight out from where it hung)
		// (near the top of home's high sky it's on its way to where deep space has it: SpaceView)
		double settled = high ? HighSkyClient.settled(level, y) : 0.0;
		Vec3 to = Incursion.sky(seen.state(), settled, camera(context));
		Vec3 side = to.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(to).normalize();
		double half = Math.min(Incursion.halfWidth(state, settled, camera(context)), Math.toRadians(MOST_DEGREES));
		// by that world's own day: paler while its sun is up
		float sun = high ? -1.0F : (float) Math.cos(Math.PI * 2.0 * ((Solar.dayTime(level) - 6000L) / 24000.0));
		int alpha = Math.round(255.0F * Mth.lerp(Mth.clamp(sun * 2.0F + 0.5F, 0.0F, 1.0F), 1.0F, DAY_ALPHA));
		float mid = middle(state);
		RenderType type = alpha >= 255 ? RenderTypes.entityCutout(PICTURE) : RenderTypes.entityTranslucent(PICTURE);
		if (!seen.falls() && seen.broken()) {
			// (as far off as makes it as wide as it hung, coming apart over your head)
			double radius = AWAY * Math.sin(half);
			Vec3 centre = camera(context).add(to.scale(AWAY));
			float age = seen.overFor() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			WorldsBurst.apart(context, context.poseStack(), picture(state.what(), centre, radius), to.scale(-1.0), age, camera(context), distance);
			WorldsBurst.ring(context, context.poseStack(), centre, radius, to, age, camera(context), distance);
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), type, (pose, buffer) ->
			disc(buffer, pose, to, side, up, half, distance, mid, alpha << 24 | 0xFFFFFF));
		if (seen.falls()) {
			SkySeam.render(context, context.poseStack(), state, to, side, up, distance);
		}
		int cracks = Math.round(alpha * cracks(state));
		if (cracks > 0) {
			context.submitNodeCollector().order(1).submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(PICTURE), (pose, buffer) ->
				disc(buffer, pose, to, side, up, half, distance * 0.998F, CRACKS, cracks << 24 | 0xFFFFFF));
		}
	}

	/** Its disc on the sky, curved round the camera so however wide it is it stays the one distance off. */
	private static void disc(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, Vec3 side, Vec3 up, double half, float distance, float mid, int colour) {
		disc(buffer, pose, to, side, up, half, distance, mid, HALF_CELL, colour);
	}

	/** The same, of any picture: its cell's middle across ({@code mid}) and half its width ({@code cell}). */
	static void disc(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, Vec3 side, Vec3 up, double half, float distance, float mid, float cell, int colour) {
		Vec3[][] at = new Vec3[RINGS + 1][SEGMENTS + 1];
		float[][][] uv = new float[RINGS + 1][SEGMENTS + 1][];
		for (int r = 0; r <= RINGS; r++) {
			double out = half * r / RINGS, reach = Math.sin(out) / Math.max(1.0E-6, Math.sin(half));
			for (int g = 0; g <= SEGMENTS; g++) {
				double round = Math.PI * 2.0 * g / SEGMENTS, c = Math.cos(round), s = Math.sin(round);
				at[r][g] = to.scale(Math.cos(out)).add(side.scale(c * Math.sin(out))).add(up.scale(s * Math.sin(out))).scale(distance);
				uv[r][g] = new float[] {mid + (float) (c * reach) * cell * DISC, 0.5F - (float) (s * reach) * 0.5F * DISC};
			}
		}
		for (int r = 0; r < RINGS; r++) {
			for (int g = 0; g < SEGMENTS; g++) {
				// turned to face the camera, and drawn once: drawn both ways round it flickers bright and dark against itself
				Vec3 a = at[r][g], b = at[r][g + 1], c = at[r + 1][g + 1], d = at[r + 1][g];
				boolean front = HighSkyClient.faces(a.x, a.y, a.z, b.x, b.y, b.z, c.x, c.y, c.z, d.x, d.y, d.z);
				for (int i = 0; i < 4; i++) {
					int k = front ? i : 3 - i, ring = k < 2 ? r : r + 1, piece = k == 1 || k == 2 ? g + 1 : g;
					vertex(buffer, pose, at[ring][piece], uv[ring][piece], colour);
				}
			}
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float[] uv, int colour) {
		buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(colour).setUv(uv[0], uv[1])
			.setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}
}
