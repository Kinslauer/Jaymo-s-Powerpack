package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Nets;
import com.jaymoskingdoms.ThrownNet;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Animated 3D weighted rope net for every net ability in the pack:
 * <ul>
 * <li><b>In flight</b> ({@link #submitFlying}): used by {@link ThrownNetRenderer} (thrown net item, camp ambushes, guard
 * arrests, orc slavers) and {@code rogues:throw_net} ({@code SpellProjectileNetMixin}). Unfurls from a tight bundle into a
 * spinning, billowing circular woven mesh with iron sinker weights around the rim.</li>
 * <li><b>Draped on a caught target</b> ({@link #submitDraped}): drawn on every entity held by {@link Nets#NETTED_AT} or
 * {@code rogues:net_trap}. Cinches down over the target's bounding box on impact, then sways and strains as they struggle.</li>
 * </ul>
 */
public final class NetRender {
	/** Flying net: grid divisions across each axis (even so center sits on a knot), rim segments, iron weights. */
	private static final int FLY_GRID = 6, FLY_RIM = 16, FLY_WEIGHTS = 8;
	/** Flying net: ticks to unfurl from bundle to full spread, start/full radius, billow depth, spin speed (rad/tick). */
	private static final float UNFURL_TICKS = 8.0F, START_RADIUS = 0.28F, FULL_RADIUS = 1.15F, BILLOW = 0.36F, SPIN_SPEED = 0.36F;
	/** Flying net: strand and rim tube radii (blocks). */
	private static final double FLY_STRAND = 0.016, FLY_RIM_THICK = 0.026, WEIGHT_R = 0.042, WEIGHT_HALF_LEN = 0.045;

	/** Draped net: diagonal strands each way, vertical rings, rim segments, iron weights around the hem. */
	private static final int DRAPE_STRANDS = 10, DRAPE_RINGS = 6, DRAPE_RIM = 16, DRAPE_WEIGHTS = 8;
	/** Draped net: ticks to cinch tight on impact, strand/rim thickness (blocks). */
	private static final float CINCH_TICKS = 7.0F;
	private static final double DRAPE_STRAND = 0.015, DRAPE_RIM_THICK = 0.024;
	/** A heave jerks the draped net out for this many ticks: it bulges, its hem lifts and its strands shake by these. */
	private static final float JERK_TICKS = 6.0F;
	private static final double JERK_BULGE = 0.07, JERK_LIFT = 0.06, JERK_SWAY = 0.05;
	/** A beast in Rogues' spell net thrashes about this often (ticks, give or take half). */
	private static final int THRASH_BEAT = 18;
	/** Tube cross-section sides (4 gives a crisp 3D cord at low vertex cost). */
	private static final int TUBE_SIDES = 4;
	/** Render range for draped nets (blocks). */
	private static final double RANGE_SQ = 64.0 * 64.0;

	/** First-seen tick for entities caught in {@code rogues:net_trap}, so their net gets the same cinch animation. */
	private static final Map<Integer, Long> TRAP_START = new HashMap<>();
	private static boolean spellEngineLoaded;

	private NetRender() {
	}

	public static void register() {
		EntityRenderers.register(ThrownNet.TYPE, ThrownNetRenderer::new);
		LevelRenderEvents.COLLECT_SUBMITS.register(NetRender::renderDrapedAll);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TRAP_START.clear());
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) {
				TRAP_START.clear();
				return;
			}
			if (!TRAP_START.isEmpty() && mc.level.getGameTime() % 20L == 0L) {
				Iterator<Integer> it = TRAP_START.keySet().iterator();
				while (it.hasNext()) {
					Entity e = mc.level.getEntity(it.next());
					if (!(e instanceof LivingEntity living) || !living.isAlive() || !hasSpellNetTrap(living)) {
						it.remove();
					}
				}
			}
		});
		spellEngineLoaded = FabricLoader.getInstance().isModLoaded("spell_engine");
		if (spellEngineLoaded) {
			SpellEngineNets.register();
		}
	}

	private static boolean hasSpellNetTrap(LivingEntity entity) {
		return spellEngineLoaded && SpellEngineNets.hasNetTrap(entity);
	}

	/** Draws the spinning, unfurling, billowing weighted rope net centered at the current PoseStack origin. */
	public static void submitFlying(PoseStack poseStack, SubmitNodeCollector collector, Vec3 velocity, float age, int light) {
		Vec3 fwd = velocity.lengthSqr() > 1.0E-5 ? velocity.normalize() : new Vec3(0.0, 0.0, 1.0);
		Vec3 refUp = Math.abs(fwd.y) < 0.92 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
		Vec3 right0 = fwd.cross(refUp).normalize();
		Vec3 up0 = right0.cross(fwd).normalize();

		float spin = age * SPIN_SPEED;
		double cs = Math.cos(spin), sn = Math.sin(spin);
		Vec3 right = right0.scale(cs).add(up0.scale(sn));
		Vec3 up = up0.scale(cs).subtract(right0.scale(sn));

		float t = Mth.clamp(age / UNFURL_TICKS, 0.0F, 1.0F);
		float spread = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
		double radius = Mth.lerp(spread, START_RADIUS, FULL_RADIUS);
		double billow = BILLOW * (0.35 + 0.65 * spread);

		// Precompute the 7x7 elliptical-disk grid vertices
		int n = FLY_GRID;
		Vec3[][] grid = new Vec3[n + 1][n + 1];
		for (int ix = 0; ix <= n; ix++) {
			double u = -1.0 + 2.0 * ix / n;
			for (int iy = 0; iy <= n; iy++) {
				double v = -1.0 + 2.0 * iy / n;
				double dx = u * Math.sqrt(Math.max(0.0, 1.0 - 0.5 * v * v));
				double dy = v * Math.sqrt(Math.max(0.0, 1.0 - 0.5 * u * u));
				grid[ix][iy] = flyPoint(dx, dy, radius, billow, spread, age, fwd, right, up);
			}
		}

		// Precompute the circular weighted rim
		Vec3[] rim = new Vec3[FLY_RIM];
		for (int i = 0; i < FLY_RIM; i++) {
			double a = i * Math.PI * 2.0 / FLY_RIM;
			rim[i] = flyPoint(Math.cos(a), Math.sin(a), radius, billow, spread, age, fwd, right, up);
		}

		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(ShackleTether.ROPE), (pose, buffer) -> {
			for (int ix = 0; ix <= n; ix++) {
				for (int iy = 0; iy < n; iy++) {
					strand(buffer, pose, grid[ix][iy], grid[ix][iy + 1], FLY_STRAND, light);
				}
			}
			for (int iy = 0; iy <= n; iy++) {
				for (int ix = 0; ix < n; ix++) {
					strand(buffer, pose, grid[ix][iy], grid[ix + 1][iy], FLY_STRAND, light);
				}
			}
			for (int i = 0; i < FLY_RIM; i++) {
				strand(buffer, pose, rim[i], rim[(i + 1) % FLY_RIM], FLY_RIM_THICK, light);
			}
		});

		// Iron sinker weights spaced evenly around the rim
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(ShackleTether.IRON), (pose, buffer) -> {
			int step = FLY_RIM / FLY_WEIGHTS;
			for (int i = 0; i < FLY_WEIGHTS; i++) {
				int idx = (i * step) % FLY_RIM;
				Vec3 p = rim[idx];
				Vec3 next = rim[(idx + 1) % FLY_RIM];
				Vec3 prev = rim[(idx + FLY_RIM - 1) % FLY_RIM];
				Vec3 tan = next.subtract(prev);
				if (tan.lengthSqr() < 1.0E-8) {
					continue;
				}
				tan = tan.normalize().scale(WEIGHT_HALF_LEN);
				strand(buffer, pose, p.subtract(tan), p.add(tan), WEIGHT_R, light);
			}
		});
	}

	private static Vec3 flyPoint(double dx, double dy, double radius, double billow, float spread, float age,
		Vec3 fwd, Vec3 right, Vec3 up) {
		double r2 = Math.min(1.0, dx * dx + dy * dy);
		double angle = Math.atan2(dy, dx);
		// Parabolic dome: weighted rim leads slightly forward while the center trails back in the wind
		double flutter = Math.sin(angle * 3.0 - age * 0.65) * 0.075 * spread * r2;
		double along = (r2 - 0.55) * billow + flutter;
		return right.scale(dx * radius).add(up.scale(dy * radius)).add(fwd.scale(along));
	}

	private static void renderDrapedAll(LevelRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) {
			return;
		}
		float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		CameraRenderState cameraState = context.levelState().cameraRenderState;
		Vec3 camera = cameraState.pos;
		long now = level.getGameTime();

		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isSpectator() || living.isInvisible()) {
				continue;
			}
			if (living.position().distanceToSqr(camera) > RANGE_SQ) {
				continue;
			}
			Long caughtAt = living.getAttached(Nets.NETTED_AT);
			if (caughtAt == null) {
				if (hasSpellNetTrap(living)) {
					caughtAt = TRAP_START.computeIfAbsent(living.getId(), id -> now);
				} else {
					TRAP_START.remove(living.getId());
					continue;
				}
			}
			float age = Math.max(0.0F, (now - caughtAt) + partialTick);
			float jerk = jerk(living, now, partialTick);
			Vec3 base = living.getPosition(partialTick).subtract(camera);
			int light = LightCoordsUtil.getLightCoords(level, BlockPos.containing(living.getX(), living.getY(0.5), living.getZ()));
			boolean firstPersonSelf = living == mc.player && cameraState.isFirstPerson;
			submitDraped(context.poseStack(), context.submitNodeCollector(), base, living.getBbWidth(), living.getBbHeight(), age, light, firstPersonSelf, jerk);
		}
	}

	/**
	 * How hard the net on {@code living} is jerking just now, 0 to 1: it snaps out on a heave ({@link Nets#HEAVED_AT}, a
	 * player's or a netted NPC's thrash) and settles over {@link #JERK_TICKS}. A beast in Rogues' spell net, which the server
	 * doesn't time, thrashes on its own beat.
	 */
	private static float jerk(LivingEntity living, long now, float partialTick) {
		Long heavedAt = living.getAttached(Nets.HEAVED_AT);
		float since;
		if (heavedAt != null) {
			since = (now - heavedAt) + partialTick;
		} else if (!(living instanceof Player) && living.getAttached(Nets.NETTED_AT) == null) {
			long beat = THRASH_BEAT + Math.floorMod(living.getId(), THRASH_BEAT / 2);
			since = Math.floorMod(now + living.getId() * 7L, beat) + partialTick;
		} else {
			return 0.0F;
		}
		return since < 0.0F || since >= JERK_TICKS ? 0.0F : 1.0F - since / JERK_TICKS;
	}

	/** Draws a draped, weighted diamond-weave rope net wrapped around an entity's bounding box. */
	public static void submitDraped(PoseStack poseStack, SubmitNodeCollector collector, Vec3 base,
		float bbWidth, float bbHeight, float age, int light, boolean firstPersonSelf) {
		submitDraped(poseStack, collector, base, bbWidth, bbHeight, age, light, firstPersonSelf, 0.0F);
	}

	/** As above, with the net jerking out by {@code jerk} (0 to 1) from a heave against it. */
	public static void submitDraped(PoseStack poseStack, SubmitNodeCollector collector, Vec3 base,
		float bbWidth, float bbHeight, float age, int light, boolean firstPersonSelf, float jerk) {
		float cinchT = Mth.clamp(age / CINCH_TICKS, 0.0F, 1.0F);
		float cinch = 1.0F - (1.0F - cinchT) * (1.0F - cinchT) * (1.0F - cinchT);
		double baseRadius = Math.max(0.32, bbWidth * 0.56);
		double height = Math.max(0.6, bbHeight);
		double cinchExpand = Mth.lerp(cinch, 1.38F, 1.0F);
		double cinchLift = Mth.lerp(cinch, 0.42F, 0.0F);
		// Subtle struggle/breathing pulse once cinched
		double pulse = 1.0 + 0.022 * Math.sin(age * 0.34) + JERK_BULGE * jerk;

		int topRing = firstPersonSelf ? Math.max(2, DRAPE_RINGS / 2) : DRAPE_RINGS;
		double yBottom = height * 0.06 + cinchLift * 0.35 + JERK_LIFT * jerk;
		double yTop = height * (firstPersonSelf ? 0.56 : 0.88) + cinchLift;

		// Precompute ring points for clockwise (+1) and counter-clockwise (-1) helical diamond strands
		Vec3[][] cw = new Vec3[DRAPE_STRANDS][topRing + 1];
		Vec3[][] ccw = new Vec3[DRAPE_STRANDS][topRing + 1];
		double twistPerRing = (Math.PI * 2.0) / DRAPE_STRANDS * 0.42;

		for (int r = 0; r <= topRing; r++) {
			double frac = r / (double) DRAPE_RINGS;
			double y = Mth.lerp(r / (double) topRing, yBottom, yTop);
			double rad = drapeRadius(baseRadius, frac, cinchExpand, pulse);
			for (int s = 0; s < DRAPE_STRANDS; s++) {
				double baseAngle = s * Math.PI * 2.0 / DRAPE_STRANDS;
				cw[s][r] = drapePoint(base, y, rad, baseAngle + r * twistPerRing, frac, age, jerk);
				ccw[s][r] = drapePoint(base, y, rad, baseAngle - r * twistPerRing, frac, age, jerk);
			}
		}

		// Bottom weighted hem ring and top collar ring
		Vec3[] hem = new Vec3[DRAPE_RIM];
		Vec3[] collar = firstPersonSelf ? null : new Vec3[DRAPE_RIM];
		double hemRad = drapeRadius(baseRadius, 0.0, cinchExpand, pulse);
		double collarRad = drapeRadius(baseRadius, 1.0, cinchExpand, pulse);
		for (int i = 0; i < DRAPE_RIM; i++) {
			double a = i * Math.PI * 2.0 / DRAPE_RIM;
			hem[i] = drapePoint(base, yBottom, hemRad, a, 0.0, age, jerk);
			if (collar != null) {
				collar[i] = drapePoint(base, yTop, collarRad, a, 1.0, age, jerk);
			}
		}

		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(ShackleTether.ROPE), (pose, buffer) -> {
			for (int s = 0; s < DRAPE_STRANDS; s++) {
				for (int r = 0; r < topRing; r++) {
					strand(buffer, pose, cw[s][r], cw[s][r + 1], DRAPE_STRAND, light);
					strand(buffer, pose, ccw[s][r], ccw[s][r + 1], DRAPE_STRAND, light);
				}
			}
			for (int i = 0; i < DRAPE_RIM; i++) {
				strand(buffer, pose, hem[i], hem[(i + 1) % DRAPE_RIM], DRAPE_RIM_THICK, light);
				if (collar != null) {
					strand(buffer, pose, collar[i], collar[(i + 1) % DRAPE_RIM], DRAPE_RIM_THICK * 0.9, light);
				}
			}
		});

		// Hanging iron sinker weights around the bottom hem
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(ShackleTether.IRON), (pose, buffer) -> {
			int step = DRAPE_RIM / DRAPE_WEIGHTS;
			for (int i = 0; i < DRAPE_WEIGHTS; i++) {
				int idx = (i * step) % DRAPE_RIM;
				Vec3 p = hem[idx];
				double bob = Math.sin(age * 0.25 + i * 1.3) * 0.015;
				Vec3 top = p.add(0.0, 0.02 + bob, 0.0);
				Vec3 bot = p.add(0.0, -0.065 + bob, 0.0);
				strand(buffer, pose, top, bot, WEIGHT_R * 0.9, light);
			}
		});
	}

	private static double drapeRadius(double baseRadius, double frac, double cinchExpand, double pulse) {
		// Slightly flared weighted hem at the bottom, cinched snug around the torso, curving in over the shoulders
		double profile = 1.0 + 0.14 * (1.0 - frac) * (1.0 - frac) - 0.18 * frac * frac * frac;
		return baseRadius * profile * cinchExpand * pulse;
	}

	private static Vec3 drapePoint(Vec3 base, double y, double rad, double angle, double frac, float age, float jerk) {
		double sway = (1.0 - frac) * (0.025 * Math.sin(age * 0.22 + angle * 2.0) + JERK_SWAY * jerk * Math.sin(age * 1.9 + angle * 3.0));
		return base.add(Math.cos(angle) * (rad + sway), y, Math.sin(angle) * (rad + sway));
	}

	/** A 3D rope segment between {@code a} and {@code b}. */
	private static void strand(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, double radius, int light) {
		Vec3 dir = b.subtract(a);
		double lenSq = dir.lengthSqr();
		if (lenSq < 1.0E-8) {
			return;
		}
		dir = dir.scale(1.0 / Math.sqrt(lenSq));
		Vec3 u = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : dir.cross(new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 v = dir.cross(u).normalize();
		for (int k = 0; k < TUBE_SIDES; k++) {
			double a0 = k * Math.PI * 2.0 / TUBE_SIDES;
			double a1 = (k + 1) * Math.PI * 2.0 / TUBE_SIDES;
			Vec3 n0 = u.scale(Math.cos(a0)).add(v.scale(Math.sin(a0)));
			Vec3 n1 = u.scale(Math.cos(a1)).add(v.scale(Math.sin(a1)));
			float u0 = k / (float) TUBE_SIDES;
			float u1 = (k + 1) / (float) TUBE_SIDES;
			vertex(buffer, pose, a.add(n0.scale(radius)), n0, u0, 0.0F, light);
			vertex(buffer, pose, b.add(n0.scale(radius)), n0, u0, 1.0F, light);
			vertex(buffer, pose, b.add(n1.scale(radius)), n1, u1, 1.0F, light);
			vertex(buffer, pose, a.add(n1.scale(radius)), n1, u1, 0.0F, light);
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 n, float u, float v, int light) {
		buffer.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(0xFFFFFFFF).setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
	}
}
