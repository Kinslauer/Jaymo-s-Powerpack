package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.power.nanite.form.SwarmShotRules;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Swarm shots, as players see them (see SwarmShotRules): a tight ball of amethyst nanites flying out of your hand and curving
 * in on what you aimed at, bursting into a buzzing swarm around it (darting in to sting), then streaming back into you
 * with whatever it picked up. The world says when each step starts; the flight in between is worked out here, the same
 * way the world does it, so it's smooth.
 */
public final class SwarmShotLook {
	private SwarmShotLook() {
	}

	/** How many nanites one swarm is drawn with, and half the size of one (a skin pixel's cube, like the body's). */
	private static final int CUBES = 36;
	private static final float HALF = 0.032F;
	/** Raw nanites: the violets the body shows as it soaks nanites up. */
	private static final int[] COLORS = {0xFFC36FF0, 0xFFD38FFA, 0xFFF2E6FF, 0xFFDB9FFF};
	/** With Flame: embers, the cubes glowing orange and red. */
	private static final int[] EMBERS = {0xFFFF8A2A, 0xFFFFB347, 0xFFFF5A1F, 0xFFFFD27A};
	private static final int FULL_BRIGHT = 15728880;
	/** How long the last bit takes, the swarm sinking into you (ticks). */
	private static final int ABSORB = 5;

	private static final class Shot {
		final int id;
		final int ownerId;
		int targetId;
		byte phase;
		Vec3 point;
		Vec3 pos;
		Vec3 prev;
		Vec3 speed = Vec3.ZERO;
		/** Ticks since this step started, and since it was thrown. */
		int ticks;
		int age;
		/** Where the swarm was when it started heading back (the stream stretches out from there). */
		Vec3 leftFrom;
		/** What its thrower's enchantments give it (see SwarmShotRules.flags): Flame and its Quick Charge. */
		int flags = -1;
		List<ItemStack> carried = List.of();
		final float[] orbit = new float[CUBES];
		final float[] spin = new float[CUBES];
		final float[] tilt = new float[CUBES];
		final float[] start = new float[CUBES];
		final float[] bob = new float[CUBES];
		final float[] ball = new float[CUBES * 3];
		final float[] trail = new float[CUBES];
		final float[] size = new float[CUBES];
		final int[] color = new int[CUBES];
		final int seed;

		Shot(final int id, final int ownerId, final Vec3 at, final Random random) {
			this.id = id;
			this.ownerId = ownerId;
			this.pos = at;
			this.prev = at;
			this.point = at;
			this.leftFrom = at;
			this.seed = random.nextInt();
			for (int i = 0; i < CUBES; i++) {
				this.orbit[i] = 0.75F + random.nextFloat() * 0.7F;
				this.spin[i] = (random.nextBoolean() ? 1.0F : -1.0F) * (7.0F + random.nextFloat() * 8.0F);
				this.tilt[i] = (random.nextFloat() - 0.5F) * 1.2F;
				this.start[i] = random.nextFloat() * Mth.TWO_PI;
				this.bob[i] = 3.0F + random.nextFloat() * 5.0F;
				// a spot in the ball (packed toward the middle)
				final double u = random.nextDouble() * 2.0 - 1.0;
				final double a = random.nextDouble() * Math.PI * 2.0;
				final double r = Math.cbrt(random.nextDouble());
				final double s = Math.sqrt(1.0 - u * u);
				this.ball[i * 3] = (float) (Math.cos(a) * s * r);
				this.ball[i * 3 + 1] = (float) (u * r);
				this.ball[i * 3 + 2] = (float) (Math.sin(a) * s * r);
				this.trail[i] = random.nextFloat();
				this.size[i] = 0.75F + random.nextFloat() * 0.5F;
				this.color[i] = COLORS[random.nextInt(COLORS.length)];
			}
		}
	}

	private static final Map<Integer, Shot> SHOTS = new HashMap<>();
	private static final Random RANDOM = new Random();

	/** One nanite this frame: where (from the camera), half its size, its color, and how much it glows. */
	private record Cube(float x, float y, float z, float half, int color, float glow) {
	}

	/** The world says a swarm started something new (or was just thrown). */
	public static void receive(final NanoPayloads.SwarmFx fx) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		Shot shot = SHOTS.get(fx.swarm());
		if (shot == null) {
			if (fx.phase() == SwarmShotRules.GONE) {
				return;
			}
			shot = new Shot(fx.swarm(), fx.ownerId(), fx.at(), RANDOM);
			SHOTS.put(fx.swarm(), shot);
			if (fx.phase() == SwarmShotRules.FLY && minecraft.level.getEntity(fx.ownerId()) instanceof Player owner) {
				// out of the hand the way they look (as the world throws it)
				shot.speed = owner.getViewVector(1.0F).scale(SwarmShotRules.flySpeed(SwarmShotRules.quick(fx.flags()))).add(0.0, 0.12, 0.0);
			}
		}
		if (fx.flags() != shot.flags) {
			shot.flags = fx.flags();
			if (SwarmShotRules.flame(shot.flags)) {
				for (int i = 0; i < CUBES; i++) {
					shot.color[i] = EMBERS[Math.floorMod(shot.seed + i * 7, EMBERS.length)];
				}
			}
		}
		shot.targetId = fx.targetId();
		shot.point = fx.point();
		if (fx.phase() != shot.phase) {
			if (fx.phase() == SwarmShotRules.BACK) {
				shot.leftFrom = fx.at();
				shot.speed = Vec3.ZERO;
			}
			shot.phase = fx.phase();
			shot.ticks = 0;
		}
		// where the world has it now (a step is always sent from where it is, so this hardly moves it)
		shot.prev = shot.pos;
		shot.pos = fx.at();
		shot.carried = fx.carried();
	}

	private static @Nullable Entity target(final ClientLevel level, final Shot shot) {
		if (shot.targetId < 0) {
			return null;
		}
		final Entity entity = level.getEntity(shot.targetId);
		return entity != null && entity.isAlive() ? entity : null;
	}

	/** Every tick: each swarm flies on the way the world flies it. */
	public static void tick(final Minecraft minecraft) {
		final ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			if (level == null) {
				SHOTS.clear();
			}
			return;
		}
		final Iterator<Shot> it = SHOTS.values().iterator();
		while (it.hasNext()) {
			final Shot shot = it.next();
			shot.ticks++;
			shot.age++;
			shot.prev = shot.pos;
			switch (shot.phase) {
				case SwarmShotRules.FLY -> {
					final Entity target = target(level, shot);
					final Vec3 goal = target != null ? SwarmShotRules.middle(target) : shot.point;
					if (shot.pos.distanceTo(goal) > SwarmShotRules.ARRIVE) {
						shot.speed = SwarmShotRules.steer(shot.pos, shot.speed, goal, SwarmShotRules.flySpeed(SwarmShotRules.quick(Math.max(0, shot.flags))));
						shot.pos = shot.pos.add(shot.speed);
					} else {
						shot.pos = goal;
					}
				}
				case SwarmShotRules.STING -> {
					final Entity target = target(level, shot);
					if (target != null) {
						shot.pos = SwarmShotRules.middle(target);
					}
				}
				case SwarmShotRules.BACK -> {
					if (level.getEntity(shot.ownerId) instanceof Player owner) {
						final Vec3 home = SwarmShotRules.home(owner);
						if (shot.pos.distanceTo(home) > SwarmShotRules.HOME * 0.6) {
							shot.speed = SwarmShotRules.steer(shot.pos, shot.speed, home, SwarmShotRules.BACK_SPEED);
							shot.pos = shot.pos.add(shot.speed);
						} else {
							shot.pos = home;
						}
					}
				}
				default -> {
				}
			}
			// gone (sunk into whoever threw it), or never heard from again
			if (shot.phase == SwarmShotRules.GONE && shot.ticks > ABSORB || shot.age > 400) {
				it.remove();
			}
		}
	}

	private static float smooth(final float x) {
		final float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Draws every swarm (the world's own pass, so they show from anywhere, in first person too). */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null || SHOTS.isEmpty()) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final List<Cube> cubes = new ArrayList<>();
		for (Shot shot : SHOTS.values()) {
			place(level, shot, partial, eye, cubes);
		}
		if (cubes.isEmpty()) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				batch.cubeToward(buffer, cube.x(), cube.y(), cube.z(), cube.half(), cube.color(), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, true);
			}
		});
		if (NanoSettings.glow) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final Matrix4f m = pose.pose();
				final Vector3f center = new Vector3f();
				final Vector3f axis = new Vector3f();
				final float[] axes = new float[9];
				for (Cube cube : cubes) {
					m.transformPosition(cube.x(), cube.y(), cube.z(), center);
					final float half = cube.half() * 2.2F;
					for (int j = 0; j < 3; j++) {
						m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
						axes[j * 3] = axis.x;
						axes[j * 3 + 1] = axis.y;
						axes[j * 3 + 2] = axis.z;
					}
					Glow.box(buffer, center.x, center.y, center.z, axes, Glow.color(0.22F * cube.glow(), 0.45F));
				}
			});
		}
		// what a swarm is bringing back, tumbling along in it
		for (Shot shot : SHOTS.values()) {
			if (shot.phase == SwarmShotRules.BACK && !shot.carried.isEmpty()) {
				final Vec3 at = shot.prev.lerp(shot.pos, partial);
				GrabStrand.drawDrops(context, level, eye, at.subtract(0.0, 0.2, 0.0), shot.carried, shot.seed, shot.age + partial, 0.55F);
			}
		}
	}

	/** Where each of one swarm's nanites is this frame (relative to the camera), with its size, color and glow. */
	private static void place(final ClientLevel level, final Shot shot, final float partial, final Vec3 eye, final List<Cube> out) {
		final Vec3 c = shot.prev.lerp(shot.pos, partial);
		final float t = (shot.age + partial) / 20.0F;
		final float k = shot.ticks + partial;
		final Entity target = target(level, shot);
		// how wide and tall the cloud is round its target (or a spot)
		final float width = target != null ? Math.max(0.35F, target.getBbWidth() * 0.5F + 0.2F) : 0.45F;
		final float height = target != null ? Math.max(0.3F, target.getBbHeight() * 0.5F) : 0.35F;
		final boolean mob = target instanceof LivingEntity;
		final Vec3 heading = shot.speed.lengthSqr() > 1.0E-4 ? shot.speed.normalize() : Vec3.ZERO;
		final Player owner = level.getEntity(shot.ownerId) instanceof Player p ? p : null;
		final Vec3 toward = owner != null ? SwarmShotRules.home(owner) : c;
		for (int i = 0; i < CUBES; i++) {
			double x;
			double y;
			double z;
			float scale = shot.size[i];
			final float bx = shot.ball[i * 3] * 0.17F;
			final float by = shot.ball[i * 3 + 1] * 0.17F;
			final float bz = shot.ball[i * 3 + 2] * 0.17F;
			// the ball turns as it flies
			final float turn = t * 9.0F;
			final float rx = bx * Mth.cos(turn) - bz * Mth.sin(turn);
			final float rz = bx * Mth.sin(turn) + bz * Mth.cos(turn);
			switch (shot.phase) {
				case SwarmShotRules.FLY -> {
					// a tight ball, a few stragglers trailing behind
					final double behind = shot.trail[i] > 0.7F ? (shot.trail[i] - 0.7F) * 2.2F : 0.0;
					x = c.x + rx - heading.x * behind;
					y = c.y + by - heading.y * behind;
					z = c.z + rz - heading.z * behind;
					if (shot.ticks < 2) {
						scale *= 0.4F + 0.3F * k; // (coming out of the hand)
					}
				}
				case SwarmShotRules.STING -> {
					// bursting out round it, then buzzing in loops; every now and then one darts in to sting
					final float burst = smooth(k / 3.0F);
					final float angle = shot.start[i] + shot.spin[i] * t;
					final float dart = mob ? (float) Math.pow(Math.max(0.0F, Mth.sin(t * 11.0F + shot.start[i] * 3.0F)), 10.0) : 0.0F;
					final float r = width * shot.orbit[i] * (1.0F - 0.55F * dart);
					final float up = Mth.sin(t * shot.bob[i] + shot.start[i]) * height * 0.95F;
					final float ox = Mth.cos(angle) * r;
					final float oz = Mth.sin(angle) * r;
					final double sx = c.x + ox;
					final double sy = c.y + up + ox * shot.tilt[i] * 0.4F;
					final double sz = c.z + oz;
					x = c.x + rx + (sx - c.x - rx) * burst;
					y = c.y + by + (sy - c.y - by) * burst;
					z = c.z + rz + (sz - c.z - rz) * burst;
					// (a swarm that stings slowly thins out at the very end, as it gathers to go)
					if (shot.ticks > SwarmShotRules.STING_TICKS) {
						scale *= Math.max(0.6F, 1.0F - (k - SwarmShotRules.STING_TICKS) * 0.05F);
					}
				}
				case SwarmShotRules.BACK -> {
					// a loose stream, stretched out behind as it goes, wobbling
					final float gather = smooth(k / 4.0F);
					final double behind = shot.trail[i] * 1.1;
					final float wobble = Mth.sin(t * shot.bob[i] * 1.7F + shot.start[i]) * 0.12F;
					final double ex = c.x + rx * 1.6F - heading.x * behind + wobble;
					final double ey = c.y + by * 1.6F - heading.y * behind + Mth.cos(t * shot.bob[i] + shot.start[i]) * 0.1F;
					final double ez = c.z + rz * 1.6F - heading.z * behind - wobble;
					// (from wherever it was buzzing, as it pulls together)
					final float angle = shot.start[i] + shot.spin[i] * t;
					final double fx = shot.leftFrom.x + Mth.cos(angle) * width * shot.orbit[i];
					final double fy = shot.leftFrom.y + Mth.sin(t * shot.bob[i] + shot.start[i]) * height;
					final double fz = shot.leftFrom.z + Mth.sin(angle) * width * shot.orbit[i];
					x = fx + (ex - fx) * gather;
					y = fy + (ey - fy) * gather;
					z = fz + (ez - fz) * gather;
				}
				default -> {
					// sinking into whoever threw it
					final float sink = smooth(k / ABSORB);
					x = c.x + rx + (toward.x - c.x - rx) * sink;
					y = c.y + by + (toward.y - c.y - by) * sink;
					z = c.z + rz + (toward.z - c.z - rz) * sink;
					scale *= 1.0F - sink;
				}
			}
			final double cx = x - eye.x;
			final double cy = y - eye.y;
			final double cz = z - eye.z;
			// (right in front of the camera they shrink away: coming back into you, they never fill the view)
			final float near = Mth.clamp((float) (Math.sqrt(cx * cx + cy * cy + cz * cz) - 0.35) / 1.1F, 0.0F, 1.0F);
			final float half = HALF * scale * near;
			if (half < 1.0E-4F) {
				continue;
			}
			out.add(new Cube((float) cx, (float) cy, (float) cz, half, shot.color[i], near));
		}
	}

	/** How many swarms this player's game is drawing (the tests, and the wheel: a player's own swarms that are out). */
	public static int out(final int ownerId) {
		int count = 0;
		for (Shot shot : SHOTS.values()) {
			if (shot.ownerId == ownerId && shot.phase != SwarmShotRules.GONE) {
				count++;
			}
		}
		return count;
	}

	/** For the tests: what each swarm drawn is doing. */
	public static String describe() {
		if (SHOTS.isEmpty()) {
			return "none drawn";
		}
		final StringBuilder out = new StringBuilder();
		for (Shot shot : SHOTS.values()) {
			out.append(out.length() == 0 ? "" : "; ").append(String.format(java.util.Locale.ROOT, "#%d phase %d t%d at %.1f %.1f %.1f carrying %d", shot.id,
				shot.phase, shot.ticks, shot.pos.x, shot.pos.y, shot.pos.z, shot.carried.size()));
		}
		return out.toString();
	}

	/** Gone with the world. */
	public static void clear() {
		SHOTS.clear();
	}
}
