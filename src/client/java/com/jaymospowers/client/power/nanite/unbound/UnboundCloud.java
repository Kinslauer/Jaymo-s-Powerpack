package com.jaymospowers.client.power.nanite.unbound;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.bloom.Outlines;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.client.power.nanite.seed.SeedLook;
import com.jaymospowers.power.nanite.unbound.Unbound;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Unbound's look (from Nanotech Body's hive swarm): a huge cloud of grey nanite cubes, each on its own path round a
 * glowing core, a fifth of them lit. It gathers out of the scout swarm, streams out behind in a dive, pulls in tight and
 * spins as it draws its spear, thrusts a third of itself down the spear's line, thins out seeping through blocks, scatters
 * for a moment when it's struck, and at the end falls back into the scout swarm. Its core flickers in the last seconds.
 * Split, each of the three is a third of it ({@link UnboundPieceRenderer} draws the other two).
 */
public final class UnboundCloud {
	/** How many cubes the whole of it has (a third: its share, but no fewer than the least), and with low-end mode on. */
	private static final int CUBES = 420, CUBES_LOW = 140, LEAST = 60;
	/** The share lit, and how big a cube is (half: smallest and most added). */
	private static final float LIT = 0.2F, HALF = 0.05F, HALF_MORE = 0.045F;
	/** How far out they go (the whole of it), and the core's size. */
	private static final float OUT = 1.9F, CORE = 0.22F;
	private static final int LEAST_LIGHT = 4;
	private static final float NOT_IN_YOUR_EYE = 0.5F;
	/** Seen from this near (blocks); how long it takes to fall back into the scout swarm, and how long its core flickers before (ticks). */
	private static final double SEEN = 96.0;
	private static final float FALLS = 16.0F, FLICKERS = 100.0F;

	/** How one is now: everything the drawing needs. */
	static final class Look {
		long id;
		/** Seconds; its share of the whole (1, or a third); how high its middle is over where it's drawn. */
		float time;
		float scale = 1.0F;
		float middle;
		int mode;
		/** Ticks in that mode; how far gathered (0 to 1), struck (1 fading to 0), fallen apart (0 to 1), and how bright its core. */
		float age;
		float gathered = 1.0F;
		float hurt;
		float ending;
		float core = 1.0F;
		boolean seeping;
		final Vector3f way = new Vector3f();
		final Vector3f eye = new Vector3f();
		/** The spear's line from the middle to its far end, or null. */
		@Nullable Vector3f spear;
		int light;
		int outline;
	}

	/** One seen on a player: what it was last, when it ended (game time, 0 while it's on), and its spear's way, eased. */
	private static final class Seen {
		Unbound.Live live;
		long ended;
		Vec3 spear = Vec3.ZERO;

		Seen(final Unbound.Live live) {
			this.live = live;
		}
	}

	private static final Map<Integer, Seen> SEEN_ON = new HashMap<>();

	private UnboundCloud() {
	}

	/** Every player who's one, once a frame. */
	static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !NanoSettings.enabled) {
			SEEN_ON.clear();
			return;
		}
		final long now = minecraft.level.getGameTime();
		for (AbstractClientPlayer player : minecraft.level.players()) {
			final Unbound.Live live = Unbound.live(player);
			if (live != null) {
				final Seen seen = SEEN_ON.computeIfAbsent(player.getId(), id -> new Seen(live));
				seen.live = live;
				seen.ended = 0L;
			}
		}
		if (SEEN_ON.isEmpty()) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		for (Iterator<Map.Entry<Integer, Seen>> it = SEEN_ON.entrySet().iterator(); it.hasNext();) {
			final Map.Entry<Integer, Seen> entry = it.next();
			final Seen seen = entry.getValue();
			if (!(minecraft.level.getEntity(entry.getKey()) instanceof AbstractClientPlayer player)) {
				it.remove();
				continue;
			}
			if (!Unbound.on(player)) {
				seen.ended = seen.ended == 0L ? now : seen.ended;
				if (now - seen.ended > FALLS) {
					it.remove();
					continue;
				}
			}
			if (player.isSpectator() || player.isInvisible() || player.distanceToSqr(eye) > SEEN * SEEN) {
				continue;
			}
			final Vec3 at = player.getPosition(partial);
			final PoseStack poseStack = context.poseStack();
			poseStack.pushPose();
			poseStack.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
			submit(look(minecraft, player, seen, now, partial, at, eye), poseStack, context.submitNodeCollector());
			poseStack.popPose();
		}
	}

	private static Look look(final Minecraft minecraft, final AbstractClientPlayer player, final Seen seen, final long now, final float partial, final Vec3 at,
		final Vec3 eye) {
		final Unbound.Live live = seen.live;
		final Look look = new Look();
		look.id = player.getId();
		look.time = (player.tickCount + partial) / 20.0F;
		look.scale = live.split() ? 1.0F / 3.0F : 1.0F;
		look.middle = player.getBbHeight() * 0.5F;
		look.mode = live.mode();
		look.age = now - live.since() + partial;
		look.gathered = Math.min(1.0F, (now - live.start() + partial) / Unbound.RISE);
		look.hurt = live.hurt() <= 0L ? 0.0F : Math.max(0.0F, 1.0F - (now - live.hurt() + partial) / 10.0F);
		look.ending = seen.ended == 0L ? 0.0F : Math.min(1.0F, (now - seen.ended + partial) / FALLS);
		look.core = live.end() - now - partial < FLICKERS ? 0.6F + 0.4F * (float) Math.sin(look.time * 12.0F) : 1.0F;
		look.seeping = look.ending <= 0.0F && Unbound.blocked(player, Vec3.ZERO);
		final Vec3 move = live.mode() == Unbound.DIVING ? live.way().scale(Unbound.DIVE_SPEED) : player.getDeltaMovement();
		look.way.set((float) move.x, (float) move.y, (float) move.z);
		look.eye.set((float) (eye.x - at.x), (float) (eye.y - at.y), (float) (eye.z - at.z));
		if (look.ending <= 0.0F && live.mode() >= Unbound.AIMING) {
			// (the line eases after whoever it follows: the world only says where every other tick)
			seen.spear = seen.spear.lengthSqr() < 0.5 || live.mode() != Unbound.AIMING ? live.way() : seen.spear.lerp(live.way(), 0.25).normalize();
			final Vec3 from = at.add(0.0, look.middle, 0.0);
			final Vec3 end = Unbound.spearEnd(player, from, seen.spear).subtract(from);
			look.spear = new Vector3f((float) end.x, (float) end.y, (float) end.z);
		} else {
			seen.spear = Vec3.ZERO;
		}
		look.light = minecraft.getEntityRenderDispatcher().getPackedLightCoords(player, partial);
		return look;
	}

	private record Cube(float x, float y, float z, float half, int color, boolean lit, float pulse) {
	}

	private static float hash(final long a, final long b) {
		long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return (h >>> 40) / (float) (1L << 24);
	}

	private static float ease(final float k) {
		final float c = Math.max(0.0F, Math.min(1.0F, k));
		return c * c * (3.0F - 2.0F * c);
	}

	/** Draws one, the pose at its feet. */
	static void submit(final Look look, final PoseStack poseStack, final SubmitNodeCollector collector) {
		final int count = Math.max(LEAST, Math.round((LowEndMode.on() ? CUBES_LOW : CUBES) * look.scale));
		final List<Cube> cubes = new ArrayList<>(count);
		final float t = look.time;
		final float middle = look.middle;
		final Vector3f spear = look.spear;
		float out = OUT * (0.45F + 0.55F * look.scale);
		float tall = 1.0F;
		float spin = 1.0F;
		final boolean drawing = look.mode == Unbound.AIMING || look.mode == Unbound.LOCKED;
		final float drawn = look.mode == Unbound.LOCKED ? 1.0F : drawing ? ease(look.age / Unbound.AIM) : 0.0F;
		if (drawing) {
			out *= 1.0F - 0.55F * drawn;
			spin = 3.2F;
		} else if (look.seeping) {
			out *= 1.35F;
			tall = 1.4F;
		}
		if (look.gathered < 1.0F) {
			spin = 1.8F;
		}
		out *= 1.0F + 0.6F * look.hurt;
		final float speed = look.way.length();
		final boolean diving = look.mode == Unbound.DIVING && speed > 0.05F;
		// (the spear thrusts out in two ticks and is drawn back in over the rest)
		final float thrust = look.mode == Unbound.STRIKING && spear != null
			? look.age < 2.0F ? look.age / 2.0F : 1.0F - ease((look.age - 2.0F) / (Unbound.STRUCK - 2.0F)) : 0.0F;
		for (int i = 0; i < count; i++) {
			final long id = look.id;
			final float r = out * (0.3F + 0.7F * (float) Math.sqrt(hash(id, i * 13L)));
			final float turn = (0.9F + 1.8F * hash(id, i * 13L + 1)) * (hash(id, i * 13L + 2) < 0.5F ? -1.0F : 1.0F) * spin;
			final float around = (float) (Math.PI * 2.0) * hash(id, i * 13L + 3) + t * turn;
			final float bob = (float) Math.sin(t * (0.8F + 1.4F * hash(id, i * 13L + 4)) + 6.28F * hash(id, i * 13L + 5)) * 1.05F;
			float x = r * (float) (Math.cos(bob) * Math.cos(around));
			float y = r * (float) Math.sin(bob) * tall;
			float z = r * (float) (Math.cos(bob) * Math.sin(around));
			float half = (HALF + HALF_MORE * hash(id, i * 13L + 7)) * (0.7F + 0.3F * look.scale);
			boolean lit = hash(id, i * 13L + 16) < LIT;
			if (diving) {
				// it streams out behind, the farther back, the more
				final float back = hash(id, i * 13L + 8) * 2.4F / speed;
				x -= look.way.x * back;
				y -= look.way.y * back;
				z -= look.way.z * back;
			} else if (thrust > 0.0F && spear != null && hash(id, i * 13L + 8) < 0.34F) {
				// a third of it is the spear, thin toward its point
				final float at = hash(id, i * 13L + 9);
				final float thin = 0.16F * (1.0F - 0.7F * at);
				x = spear.x * at * thrust + x * thin;
				y = spear.y * at * thrust + y * thin;
				z = spear.z * at * thrust + z * thin;
				lit |= hash(id, i * 13L + 10) < 0.5F;
			}
			if (look.gathered < 1.0F) {
				// each cube comes in from farther out, in its own time, lit on the way
				final float come = ease((look.gathered - hash(id, i * 13L + 9) * 0.55F) / 0.45F);
				final float far = 1.0F + (1.0F - come) * 2.5F;
				x *= far;
				y = y * far - (1.0F - come) * middle;
				z *= far;
				half *= come;
				lit |= come < 0.97F && hash(id, i * 13L + 18) < 0.6F;
			}
			if (look.ending > 0.0F) {
				// back down into the scout swarm
				final float k = 1.0F - ease(look.ending);
				x *= k;
				y = y * k - middle * 0.6F * (1.0F - k);
				z *= k;
				half *= 0.4F + 0.6F * k;
			}
			y += middle;
			final float ex = x - look.eye.x, ey = y - look.eye.y, ez = z - look.eye.z;
			if (half < 0.004F || ex * ex + ey * ey + ez * ez < NOT_IN_YOUR_EYE * NOT_IN_YOUR_EYE) {
				continue;
			}
			final int color = SeedLook.GOO[(int) (hash(id, i * 13L + 17) * SeedLook.GOO.length) % SeedLook.GOO.length];
			cubes.add(new Cube(x, y, z, half, color, lit, 0.5F + 0.5F * (float) Math.sin(t * 6.0F + i * 1.7F)));
		}
		final int light = LightCoordsUtil.pack(Math.max(LEAST_LIGHT, LightCoordsUtil.block(look.light)), LightCoordsUtil.sky(look.light));
		final int overlay = look.hurt > 0.0F ? OverlayTexture.pack(0, OverlayTexture.RED_OVERLAY_V) : OverlayTexture.NO_OVERLAY;
		Outlines.submit(collector, poseStack, RenderTypes.entityTranslucent(CloudDraw.WHITE), look.outline, (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				if (!cube.lit()) {
					batch.cube(buffer, cube.x(), cube.y(), cube.z(), cube.half(), cube.color(), light, overlay, true);
				}
			}
		});
		// the core: a cluster of bright cubes, pulsing, swelling as it draws its spear
		final float on = ease((look.gathered - 0.4F) / 0.6F) * (1.0F - look.ending);
		final float beat = (0.75F + 0.25F * (float) Math.sin(t * (drawing ? 26.0F : 5.0F))) * (1.0F + 0.6F * drawn);
		final float coreLight = look.core, scale = look.scale;
		final boolean locked = look.mode == Unbound.LOCKED;
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f p = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (Cube cube : cubes) {
				if (cube.lit()) {
					box(m, p, axis, axes, cube.x(), cube.y(), cube.z(), cube.half() * 0.85F);
					Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.55F + 0.35F * cube.pulse(), 0.5F));
				}
			}
			if (on <= 0.0F) {
				return;
			}
			final float core = CORE * (0.6F + 0.4F * scale);
			for (int j = 0; j < 7; j++) {
				final float a = t * 1.7F + j * 0.9F;
				final float r = j == 0 ? 0.0F : core * 1.4F;
				box(m, p, axis, axes, r * (float) Math.cos(a), middle + r * 0.6F * (float) Math.sin(a * 1.3F), r * (float) Math.sin(a),
					(j == 0 ? core : core * 0.55F) * beat * on);
				Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(coreLight * (j == 0 ? 1.0F : 0.8F), j == 0 ? 0.9F : 0.6F));
			}
			// a soft glow round it
			box(m, p, axis, axes, 0.0F, middle, 0.0F, core * 2.6F * beat * on);
			Glow.box(buffer, p.x, p.y, p.z, axes, Glow.color(0.16F * coreLight, 0.3F));
			if (spear != null) {
				line(buffer, m, spear, middle, locked, drawn, thrust);
			}
		});
	}

	/** The spear's line of light: thin while it follows, bright once it's locked, a beam as it strikes. */
	private static void line(final VertexConsumer buffer, final Matrix4f m, final Vector3f spear, final float middle, final boolean locked, final float drawn,
		final float thrust) {
		final float length = spear.length();
		if (length < 0.05F) {
			return;
		}
		final float wide = thrust > 0.0F ? 0.09F * thrust : locked ? 0.035F : 0.012F + 0.008F * drawn;
		final float bright = thrust > 0.0F ? thrust : locked ? 0.95F : 0.25F + 0.35F * drawn;
		final Vector3f along = new Vector3f(spear).div(length);
		final Vector3f side = Math.abs(along.y) > 0.9F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
		side.cross(along).normalize();
		final Vector3f up = new Vector3f(along).cross(side).normalize();
		final float[] axes = new float[9];
		final Vector3f v = new Vector3f();
		for (int pass = 0; pass < 2; pass++) {
			final float w = pass == 0 ? wide : wide * 2.6F;
			axis(m, v, side, w, axes, 0);
			axis(m, v, up, w, axes, 3);
			axis(m, v, along, length * 0.5F, axes, 6);
			m.transformPosition(spear.x * 0.5F, middle + spear.y * 0.5F, spear.z * 0.5F, v);
			Glow.box(buffer, v.x, v.y, v.z, axes, Glow.color(pass == 0 ? bright : bright * 0.25F, pass == 0 ? 0.8F : 0.3F));
		}
	}

	private static void axis(final Matrix4f m, final Vector3f v, final Vector3f way, final float half, final float[] axes, final int at) {
		m.transformDirection(way.x * half, way.y * half, way.z * half, v);
		axes[at] = v.x;
		axes[at + 1] = v.y;
		axes[at + 2] = v.z;
	}

	private static void box(final Matrix4f m, final Vector3f p, final Vector3f axis, final float[] axes, final float x, final float y, final float z,
		final float half) {
		for (int j = 0; j < 3; j++) {
			m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
			axes[j * 3] = axis.x;
			axes[j * 3 + 1] = axis.y;
			axes[j * 3 + 2] = axis.z;
		}
		m.transformPosition(x, y, z, p);
	}
}
