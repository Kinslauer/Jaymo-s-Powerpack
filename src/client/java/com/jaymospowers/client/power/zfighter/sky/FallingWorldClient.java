package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Endings;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Upfall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.jaymospowers.power.zfighter.pangaea.PangaeaSky;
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
	static final int OVER_TICKS = 240;
	static final double OFF = 0.35;
	/** Broken, how many pieces it comes apart into, their size (of its own), how far each has gone at the end (of its radius). */
	static final int PIECES = 34;
	static final double PIECE_LEAST = 0.08, PIECE_MOST = 0.3, FLUNG = 5.0;
	/** Its pieces are laid this much nearer than one another (blocks, in deep space), nearest first. */
	static final float PIECE_STEP = 0.018F;
	/** The three pictures' middles across, and half of one's width. */
	private static final float LIVING = 1.0F / 8.0F, DEAD = 3.0F / 8.0F, CRACKS = 5.0F / 8.0F, WROTH = 7.0F / 8.0F, HALF_CELL = 1.0F / 8.0F;

	static final Identifier PICTURE = JaymosPowers.id("textures/environment/falling_world.png");

	/** The last one, beaten: as it stood, whether it was broken, and how long ago (ticks); null once it's gone. */
	private static Incursion.@Nullable State over;
	private static boolean broken;
	private static int overFor;

	private FallingWorldClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Incursion.Sync.TYPE, (payload, ctx) -> Incursion.seen(payload.state(), payload.lost()));
		ClientPlayNetworking.registerGlobalReceiver(PangaeaSky.Over.TYPE, (payload, ctx) -> PangaeaSky.seen(payload.world()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PangaeaSky.forget());
		ClientPlayNetworking.registerGlobalReceiver(Endings.Over.TYPE, (payload, ctx) -> {
			over = payload.state();
			broken = payload.broken();
			overFor = 0;
			Upfall.seenOver(payload.state(), payload.broken());
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			Incursion.seen(Incursion.State.QUIET, 0);
			over = null;
			Upfall.unseen();
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null && !minecraft.isPaused()) {
				Incursion.drift();
				Upfall.drift();
				if (over != null && ++overFor >= OVER_TICKS) {
					over = null;
				}
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(FallingWorldClient::render);
	}

	/** Its picture's middle, across. */
	private static float middle(Incursion.State state) {
		return switch (state.what()) {
			case LIVING -> LIVING;
			case DEAD -> DEAD;
			case WROTH -> WROTH;
		};
	}

	/** Pushed away, where it has got to by now. */
	private static Incursion.State off(Incursion.State state) {
		return new Incursion.State(state.target(), state.kind(), state.gap() + OFF * overFor * overFor, state.turn(), state.pushed(), state.cracked());
	}

	/** How strongly its cracks show (0-1). */
	private static float cracks(Incursion.State state) {
		return state.cracked() <= 0.0F ? 0.0F : 0.2F + 0.8F * state.cracked();
	}

	/** The one to be seen in deep space now: falling, or beaten and going; null for none. */
	static Incursion.@Nullable State falling() {
		Incursion.State state = Incursion.seen();
		return state.on() ? state : over == null || broken ? over : off(over);
	}

	/** In deep space: its ball, lit by the sun as the others are, or what's left of it. */
	static void deep(LevelRenderContext context, PoseStack poseStack, Vec3 camera, float shell, int alpha) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		double turn = level.getGameTime() * TURN % (Math.PI * 2.0);
		Incursion.State state = Incursion.seen();
		if (state.on()) {
			whole(context, poseStack, state, camera, shell, alpha, turn);
		} else if (over != null && !broken) {
			whole(context, poseStack, off(over), camera, shell, alpha, turn);
		} else if (over != null) {
			Incursion.State was = over;
			Vec3 centre = Incursion.centre(was);
			if (centre == null) {
				return;
			}
			float mid = middle(was), gone = overFor / (float) OVER_TICKS;
			Vec3[] at = new Vec3[PIECES];
			double[] far = new double[PIECES];
			for (int i = 0; i < PIECES; i++) {
				Piece piece = Piece.of(i);
				at[i] = centre.add(piece.way().scale(was.radius() * (0.45 + piece.pace() * flung(gone))));
				far[i] = at[i].distanceToSqr(camera);
			}
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(PICTURE), (pose, buffer) -> {
				for (int i = 0; i < PIECES; i++) {
					Piece piece = Piece.of(i);
					// each piece a little nearer than those behind it, so none flickers against another
					int behind = 0;
					for (double other : far) {
						behind += other > far[i] ? 1 : 0;
					}
					ball(buffer, pose, at[i], was.radius() * piece.size() * (1.0F - gone), i % 3 == 0 ? CRACKS : mid, camera, shell - PIECE_STEP * behind, alpha, turn * piece.pace() * 40.0 + i);
				}
			});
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
		HighSkyClient.ball(buffer, pose, centre, radius, mid, 0.5F, HALF_CELL * across, 0.5F * across, camera, shell, alpha, true, turn);
	}

	/** How far through its flight a piece is, {@code gone} (0-1) of the time after: quick at first, then slower. */
	private static double flung(float gone) {
		return FLUNG * (1.0 - (1.0 - gone) * (1.0 - gone));
	}

	/** One piece of a broken world: which way it goes, how fast (0-1) and how big it is (of the whole). */
	private record Piece(Vec3 way, double pace, double size) {
		static Piece of(int index) {
			// spread evenly round the ball, then each a little its own
			double y = 1.0 - 2.0 * (index + 0.5) / PIECES, round = index * 2.399963, flat = Math.sqrt(1.0 - y * y);
			double own = (index * 0.618034) % 1.0;
			return new Piece(new Vec3(Math.cos(round) * flat, y, Math.sin(round) * flat), 0.35 + 0.65 * own, Mth.lerp((index * 0.7548777) % 1.0, PIECE_LEAST, PIECE_MOST));
		}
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

	/** In the sky of the world it's falling on. */
	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Incursion.State state = Incursion.seen(), was = over;
		boolean pieces = !state.on() && was != null && broken;
		if (!state.on() && was != null) {
			state = broken ? was : off(was);
		}
		double y = context.levelState().cameraRenderState.pos.y;
		if (!under(level, y, state)) {
			return;
		}
		boolean high = Stacked.realm(level, y) == ZFighterHighSky.HIGH_SKY;
		float distance = high ? HIGH_SKY_DISTANCE : Math.max(LEAST_DISTANCE, minecraft.options.getEffectiveRenderDistance() * 16.0F * DISTANCE_SHARE);
		// (pushed off, it goes straight out from where it hung)
		Vec3 to = Incursion.sky(!Incursion.seen().on() && was != null ? was : state);
		Vec3 side = to.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(to).normalize();
		double half = Math.min(Incursion.halfWidth(state), Math.toRadians(MOST_DEGREES));
		// by that world's own day: paler while its sun is up
		float sun = high ? -1.0F : (float) Math.cos(Math.PI * 2.0 * ((Solar.dayTime(level) - 6000L) / 24000.0));
		int alpha = Math.round(255.0F * Mth.lerp(Mth.clamp(sun * 2.0F + 0.5F, 0.0F, 1.0F), 1.0F, DAY_ALPHA));
		float mid = middle(state);
		RenderType type = alpha >= 255 ? RenderTypes.entityCutout(PICTURE) : RenderTypes.entityTranslucent(PICTURE);
		if (pieces) {
			float gone = overFor / (float) OVER_TICKS;
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), type, (pose, buffer) -> {
				for (int i = 0; i < PIECES; i++) {
					Piece piece = Piece.of(i);
					double out = half * (0.45 + piece.pace() * flung(gone));
					Vec3 at = to.add(side.scale(piece.way().x * Math.tan(Math.min(1.2, out)))).add(up.scale(piece.way().y * Math.tan(Math.min(1.2, out)))).normalize();
					Vec3 across = at.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
					disc(buffer, pose, at, across, across.cross(at).normalize(), half * piece.size() * (1.0F - gone), distance * (1.0F - 0.002F * i), i % 3 == 0 ? CRACKS : mid,
						alpha << 24 | 0xFFFFFF);
				}
			});
			return;
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), type, (pose, buffer) ->
			disc(buffer, pose, to, side, up, half, distance, mid, alpha << 24 | 0xFFFFFF));
		int cracks = Math.round(alpha * cracks(state));
		if (cracks > 0) {
			context.submitNodeCollector().order(1).submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(PICTURE), (pose, buffer) ->
				disc(buffer, pose, to, side, up, half, distance * 0.998F, CRACKS, cracks << 24 | 0xFFFFFF));
		}
	}

	/** Its disc on the sky, curved round the camera so however wide it is it stays the one distance off. */
	private static void disc(VertexConsumer buffer, PoseStack.Pose pose, Vec3 to, Vec3 side, Vec3 up, double half, float distance, float mid, int colour) {
		Vec3[][] at = new Vec3[RINGS + 1][SEGMENTS + 1];
		float[][][] uv = new float[RINGS + 1][SEGMENTS + 1][];
		for (int r = 0; r <= RINGS; r++) {
			double out = half * r / RINGS, reach = Math.sin(out) / Math.max(1.0E-6, Math.sin(half));
			for (int g = 0; g <= SEGMENTS; g++) {
				double round = Math.PI * 2.0 * g / SEGMENTS, c = Math.cos(round), s = Math.sin(round);
				at[r][g] = to.scale(Math.cos(out)).add(side.scale(c * Math.sin(out))).add(up.scale(s * Math.sin(out))).scale(distance);
				uv[r][g] = new float[] {mid + (float) (c * reach) * HALF_CELL * DISC, 0.5F - (float) (s * reach) * 0.5F * DISC};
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
