package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.parthenon.Roots;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The {@link Parthenon} as it's seen: a ball of wrecks in deep space among the worlds, tied to the one it has by its roots ({@link
 * #deep}), and in the sky of that world, hanging in one place ({@link #render}), small as it comes in and then wide. Two pictures side
 * by side: the wrecks it's made of, and the fires in its seams, which burn day and night ({@code textures/environment/parthenon.png},
 * {@code tools/gen_parthenon.py}).
 */
public final class ParthenonSky {
	// ---- tuning ----
	/** Its colour where it's marked (rgb). */
	static final int RGB = 0xE0A060;
	/** How strongly it shows by day (0-1; whole at night). */
	private static final float DAY_ALPHA = 0.88F;
	/** How far it turns while you watch (radians a tick): once in about three days. */
	private static final double TURN = Math.PI * 2.0 / 72000.0;
	/** The pictures' middles across, and half of one's width. */
	private static final float WRECKS = 0.25F, FIRES = 0.75F, HALF = 0.25F;
	/** How much of its picture's cell the disc fills. */
	private static final float DISC = 0.94F;
	/** Its roots in deep space: how many, pieces to each, how thick (share of its radius), and their colour in the light and out of it. */
	private static final int ROOTS = 7, PIECES = 10;
	private static final double THICK = 0.07;
	private static final int ROOT_LIT = 0x8A7A68, ROOT_DARK = 0x2A2420;

	/** From the ground: pieces to each root, how thick it is where it meets its blocks and up at the hull (blocks; share of how far off the hull is drawn), the least it looks (share of how far off it is), and how far it bows. */
	private static final int REACHING = 16;
	private static final double FOOT_THICK = 2.4, HULL_THICK = 0.022, LEAST_THICK = 0.004, BOW = 0.16;

	private static final Identifier PICTURE = JaymosPowers.id("textures/environment/parthenon.png");

	private ParthenonSky() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Parthenon.Sync.TYPE, (payload, ctx) -> Parthenon.seen(payload.star()));
		ClientPlayNetworking.registerGlobalReceiver(Roots.Sync.TYPE, (payload, ctx) -> Roots.seen(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			Parthenon.seen(Parthenon.Star.QUIET);
			Roots.seen(Roots.Sync.NONE);
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null && !minecraft.isPaused()) {
				Parthenon.drift();
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(ParthenonSky::render);
	}

	/** How far off it is from {@code camera}, as deep space's shells are ordered (less its size, the squares of both). */
	static double far(Vec3 camera) {
		Parthenon.Star star = Parthenon.seen();
		Vec3 centre = Parthenon.centre(star);
		return centre == null ? Double.MAX_VALUE : centre.distanceToSqr(camera) - star.radius() * star.radius();
	}

	/** In deep space: its ball, lit by the sun as the worlds are but for its fires, and once it has hold its roots, down to the world it's on. */
	static void deep(LevelRenderContext context, PoseStack poseStack, Vec3 camera, float shell, int alpha) {
		ClientLevel level = Minecraft.getInstance().level;
		Parthenon.Star star = Parthenon.seen();
		Vec3 centre = Parthenon.centre(star);
		if (level == null || centre == null) {
			return;
		}
		double turn = level.getGameTime() * TURN % (Math.PI * 2.0), radius = star.radius();
		float across = DISC * HighSkyClient.BALL_RIM;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(PICTURE), (pose, buffer) ->
			HighSkyClient.ball(buffer, pose, centre, radius, WRECKS, 0.5F, HALF * across, 0.5F * across, camera, shell, alpha, true, turn));
		context.submitNodeCollector().order(1).submitCustomGeometry(poseStack, RenderTypes.entityCutout(PICTURE), (pose, buffer) ->
			HighSkyClient.ball(buffer, pose, centre, radius * 1.002, FIRES, 0.5F, HALF * across, 0.5F * across, camera, shell - 0.1F, alpha, false, turn));
		if (star.holds()) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(PICTURE), (pose, buffer) -> roots(buffer, pose, star, centre, camera, shell - 0.15F, alpha));
		}
	}

	/** Its roots, from its face to its world's, bowed out and thinner as they go down. */
	private static void roots(VertexConsumer buffer, PoseStack.Pose pose, Parthenon.Star star, Vec3 centre, Vec3 camera, float shell, int alpha) {
		Vec3 world = SpaceFlight.centre(star.world());
		if (world == null) {
			return;
		}
		double radius = star.radius(), size = SpaceFlight.size(star.world());
		// (where both are seen to be, close on them: HighSkyClient.seenTo)
		Vec3 from = HighSkyClient.seenTo(centre, radius, camera), to = HighSkyClient.seenTo(world, size, camera);
		Vec3 down = to.subtract(from).normalize();
		Vec3 side = Math.abs(down.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : down.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(down).normalize();
		Vec3 sun = HighSkyClient.sunFrom(centre);
		for (int root = 0; root < ROOTS; root++) {
			double a = Math.PI * 2.0 * root / ROOTS + 0.35 * Math.sin(root * 2.4), lean = 0.35 + 0.3 * (root * 5 % ROOTS) / ROOTS;
			Vec3 out = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
			Vec3 top = from.add(out.scale(radius * lean)).add(down.scale(radius * Math.sqrt(1.0 - lean * lean) * 0.97));
			Vec3 foot = to.add(out.scale(size * lean * 0.9)).subtract(down.scale(size * Math.sqrt(1.0 - lean * lean * 0.81) * 0.99));
			int lit = HighSkyClient.mix(ROOT_DARK, ROOT_LIT, (float) Mth.clamp(out.dot(sun) + 0.4, 0.0, 1.0));
			float[] wasA = null, wasB = null;
			for (int i = 0; i <= PIECES; i++) {
				double t = i / (double) PIECES;
				Vec3 at = top.lerp(foot, t).add(out.scale(Math.sin(Math.PI * t) * radius * 0.28));
				double thick = radius * THICK * (1.0 - 0.6 * t) * (0.8 + 0.2 * Math.sin(i * 1.9 + root));
				// (square to the look, so it's as thick seen from anywhere)
				Vec3 across = at.cross(foot.subtract(top));
				across = across.lengthSqr() < 1.0E-6 ? side : across.normalize();
				float[] nowA = sky(at.add(across.scale(thick)), shell), nowB = sky(at.subtract(across.scale(thick)), shell);
				if (wasA != null) {
					int colour = alpha << 24 | (i % 3 == 0 ? HighSkyClient.mix(lit, 0x000000, 0.25F) : lit);
					// (a corner of the picture that's plain white)
					HighSkyClient.quad(buffer, pose, wasA, colour, 0.004F, 0.008F, wasB, colour, 0.004F, 0.008F, nowB, colour, 0.004F, 0.008F, nowA, colour, 0.004F, 0.008F);
				}
				wasA = nowA;
				wasB = nowB;
			}
		}
	}

	private static float[] sky(Vec3 at, float shell) {
		Vec3 on = at.normalize().scale(shell);
		return new float[] {(float) on.x, (float) on.y, (float) on.z};
	}

	/** In the sky of the world it's over. */
	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		Parthenon.Star star = Parthenon.seen();
		if (level == null || !star.on() || ZFighterSpace.DESTS[star.world()].level() != level.dimension() || level.dimensionType().hasCeiling()) {
			return;
		}
		float distance = Math.max(FallingWorldClient.LEAST_DISTANCE, minecraft.options.getEffectiveRenderDistance() * 16.0F * FallingWorldClient.DISTANCE_SHARE);
		Vec3 to = Parthenon.sky(star), side = to.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(to).normalize();
		double half = Parthenon.halfWidth(star);
		// by that world's own day: paler while its sun is up, and its near side dark at night but for its fires
		float sun = Mth.clamp((float) Math.cos(Math.PI * 2.0 * ((Solar.dayTime(level) - 6000L) / 24000.0)) * 2.0F + 0.5F, 0.0F, 1.0F);
		int alpha = Math.round(255.0F * Mth.lerp(sun, 1.0F, DAY_ALPHA)), light = HighSkyClient.mix(0x4A4650, 0xFFFFFF, sun);
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), alpha >= 255 ? RenderTypes.entityCutout(PICTURE) : RenderTypes.entityTranslucent(PICTURE), (pose, buffer) ->
			FallingWorldClient.disc(buffer, pose, to, side, up, half, distance, WRECKS, HALF, alpha << 24 | light));
		context.submitNodeCollector().order(1).submitCustomGeometry(context.poseStack(), RenderTypes.entityTranslucent(PICTURE), (pose, buffer) ->
			FallingWorldClient.disc(buffer, pose, to, side, up, half, distance * 0.998F, FIRES, HALF, alpha << 24 | 0xFFFFFF));
		if (star.holds() && Roots.seen().world() == star.world()) {
			Vec3 camera = context.levelState().cameraRenderState.pos;
			context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(PICTURE), (pose, buffer) -> reaching(buffer, pose, camera, to, side, up, half, distance, sun));
		}
	}

	/** Its roots as they're seen from the ground: from the top of each one's blocks up to the hull. Seen from anywhere, so they show the way to where each stands. */
	private static void reaching(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, Vec3 to, Vec3 side, Vec3 up, double half, float distance, float sun) {
		Roots.Sync roots = Roots.seen();
		for (int root = 0; root < roots.feet().size(); root++) {
			if ((roots.down() >> root & 1) != 0) {
				continue;
			}
			BlockPos foot = roots.feet().get(root);
			Vec3 low = Vec3.atBottomCenterOf(foot).add(0.0, Roots.HIGH, 0.0).subtract(camera);
			double a = Math.PI * 2.0 * root / roots.feet().size() + 0.5, near = low.length(), most = distance * 0.985;
			if (near > most) {
				// (past what's drawn it's shown nearer, the same way off)
				low = low.scale(most / near);
			}
			Vec3 high = to.add(side.scale(Math.cos(a) * Math.tan(half) * 0.55)).add(up.scale(Math.sin(a) * Math.tan(half) * 0.55)).normalize().scale(most);
			float[] wasA = null, wasB = null;
			for (int i = 0; i <= REACHING; i++) {
				double t = i / (double) REACHING;
				Vec3 at = low.lerp(high, t).add(0.0, Math.sin(Math.PI * t) * distance * BOW, 0.0);
				double thick = Math.max(Mth.lerp(t, FOOT_THICK * Math.min(1.0, most / near), distance * HULL_THICK), at.length() * LEAST_THICK);
				Vec3 across = at.cross(high.subtract(low));
				across = (across.lengthSqr() < 1.0E-6 ? side : across.normalize()).scale(thick);
				float[] nowA = {(float) (at.x + across.x), (float) (at.y + across.y), (float) (at.z + across.z)}, nowB = {(float) (at.x - across.x), (float) (at.y - across.y), (float) (at.z - across.z)};
				if (wasA != null) {
					int lit = HighSkyClient.mix(ROOT_DARK, ROOT_LIT, 0.25F + 0.6F * sun), colour = 0xFF000000 | (i % 3 == 0 ? HighSkyClient.mix(lit, 0x000000, 0.25F) : i % 5 == 0 ? RGB : lit);
					HighSkyClient.quad(buffer, pose, wasA, colour, 0.004F, 0.008F, wasB, colour, 0.004F, 0.008F, nowB, colour, 0.004F, 0.008F, nowA, colour, 0.004F, 0.008F);
				}
				wasA = nowA;
				wasB = nowB;
			}
		}
	}
}
