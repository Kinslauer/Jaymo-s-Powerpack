package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

/**
 * The world an {@link Incursion} brings, as it's seen: a ball in deep space among the rest ({@link #deep}), and in the sky of
 * the world it is falling on ({@link #render}), hanging in one place and as wide as it would really look from there
 * ({@link Incursion#halfWidth}), so it goes from a second moon to most of the sky. It climbs as it comes. Drawn round the
 * camera at the edge of what is loaded, as the Verdant World's giant is ({@code VerdantSkyClient}), so the land hides it.
 * Two pictures, side by side: a living world with its lights, and a dead one ({@code textures/environment/falling_world.png},
 * {@code tools/gen_falling_world.py}).
 */
public final class FallingWorldClient {
	// ---- tuning ----
	/** Its colour where it's marked (rgb). */
	static final int RGB = 0xFF5A44;
	/** How high it hangs when it first shows and as it touches (degrees above the horizon). */
	static final float LOW = 24.0F, HIGH = 68.0F;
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

	static final Identifier PICTURE = JaymosPowers.id("textures/environment/falling_world.png");

	private FallingWorldClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Incursion.Sync.TYPE, (payload, ctx) -> Incursion.seen(payload.state()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> Incursion.seen(Incursion.State.QUIET));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null && !minecraft.isPaused()) {
				Incursion.drift();
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(FallingWorldClient::render);
	}

	/** Its picture's middle, across. */
	private static float middle(Incursion.State state) {
		return state.what() == Incursion.Kind.DEAD ? 0.75F : 0.25F;
	}

	/** In deep space: its ball, lit by the sun as the others are. */
	static void deep(LevelRenderContext context, PoseStack poseStack, Vec3 camera, int alpha) {
		Incursion.State state = Incursion.seen();
		Vec3 centre = Incursion.centre(state);
		ClientLevel level = Minecraft.getInstance().level;
		if (centre == null || level == null) {
			return;
		}
		double turn = level.getGameTime() * TURN % (Math.PI * 2.0);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(PICTURE), (pose, buffer) ->
			HighSkyClient.ball(buffer, pose, centre, state.radius(), middle(state), 0.5F, 0.25F * DISC * HighSkyClient.BALL_RIM, 0.5F * DISC * HighSkyClient.BALL_RIM,
				camera, alpha, true, turn));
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
		Incursion.State state = Incursion.seen();
		double y = context.levelState().cameraRenderState.pos.y;
		if (!under(level, y, state)) {
			return;
		}
		boolean high = Stacked.realm(level, y) == ZFighterHighSky.HIGH_SKY;
		float distance = high ? HIGH_SKY_DISTANCE : Math.max(LEAST_DISTANCE, minecraft.options.getEffectiveRenderDistance() * 16.0F * DISTANCE_SHARE);
		double e = Math.toRadians(Mth.lerp(state.near() * state.near(), LOW, HIGH)), a = Math.PI * 1.25 + state.turn();
		Vec3 to = new Vec3(Math.cos(e) * Math.cos(a), Math.sin(e), Math.cos(e) * Math.sin(a));
		Vec3 side = to.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(to).normalize();
		double half = Math.min(Incursion.halfWidth(state), Math.toRadians(MOST_DEGREES));
		// by that world's own day: paler while its sun is up
		float sun = high ? -1.0F : (float) Math.cos(Math.PI * 2.0 * ((Solar.dayTime(level) - 6000L) / 24000.0));
		int alpha = Math.round(255.0F * Mth.lerp(Mth.clamp(sun * 2.0F + 0.5F, 0.0F, 1.0F), 1.0F, DAY_ALPHA));
		float mid = middle(state);
		RenderType type = alpha >= 255 ? RenderTypes.entityCutout(PICTURE) : RenderTypes.entityTranslucent(PICTURE);
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), type, (pose, buffer) ->
			disc(buffer, pose, to, side, up, half, distance, mid, alpha << 24 | 0xFFFFFF));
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
				uv[r][g] = new float[] {mid + (float) (c * reach) * 0.25F * DISC, 0.5F - (float) (s * reach) * 0.5F * DISC};
			}
		}
		for (int r = 0; r < RINGS; r++) {
			for (int g = 0; g < SEGMENTS; g++) {
				// drawn both ways round, so it shows whichever way the piece faces
				for (int i = 0; i < 8; i++) {
					int k = i < 4 ? i : 7 - i, ring = k < 2 ? r : r + 1, piece = k == 1 || k == 2 ? g + 1 : g;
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
