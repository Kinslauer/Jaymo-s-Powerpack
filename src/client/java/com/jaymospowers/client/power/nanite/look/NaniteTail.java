package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.NanoArms;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.SuitColors;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The legs form's look (Andy 2026-12-11, round 3: "the legs should become a swarm visible just like the named ability"):
 * where your legs were, a buzzing ball of the swarm's cubes, churning like the scout swarm, from the hips to the ground and
 * a little wider than you, streaming out behind as you move; its cubes your legs' own colours, leggings and boots worn mixed
 * in (see LegPalette), now and then one catching the amethyst light. (The class keeps the name of the tail it was first.)
 * <p>
 * Every change flows (Andy's picks c1 to c6, about half a second, never holding you up): your two legs burst into the
 * swarm's cubes and gather back, the body then settling as cubes into seamless skin; up onto the six legs, six streams of
 * cubes pull out of the swarm to where the legs will stand (and draw back in); into any other form it draws up into the body
 * as the body comes apart. A chain on springs still hangs from the hips underneath (it once drew the tail).
 * <p>
 * Drawn out in the world's own pass (not as a layer of the body), so it shows whoever draws your body (MCA's look included),
 * and in first person under you when you look down.
 */
public final class NaniteTail {
	private NaniteTail() {
	}

	/** How long a change takes (seconds): Andy's pick c3, about as long as the swarm takes. */
	public static final float CHANGE = 0.5F;
	/** Links in the chain, and its length below the hips (blocks, at your size): the tip just clears the ground. */
	private static final int LINKS = 8;
	private static final float LENGTH = 0.64F;
	/** One body pixel, in blocks (the player model is drawn at 0.9375). */
	private static final float PX = 0.9375F / 16.0F;
	/** The hips' half-width and half-depth (pixels): where the tail starts. */
	private static final float HIP_X = 4.0F, HIP_Z = 2.1F;
	/** How high over the ground the tip keeps (blocks, at your size). */
	private static final float HOVER = 0.07F;
	/**
	 * The springs: how hard each link is pulled to hang where it should, and how fast its swing (against the link above)
	 * dies away; and how far back the tail leans for each block a second you move (at most {@code TRAIL_MAX}).
	 */
	private static final float PULL = 140.0F, DAMP = 10.0F, TRAIL = 0.13F, TRAIL_MAX = 0.85F;

	private static final class Tail {
		NanoForm last;
		/** How much of the tail shows (0 none, 1 whole), and how far the six legs are out (0 none, 1 standing on them). */
		float amt, rise;
		/** The tail is changing to or from your two legs (else it grows from, or draws up into, the hips). */
		boolean morph;
		/** The six legs are drawing in to leave your two legs. */
		boolean riseToLegs;
		float time = Float.NaN;
		final double[] p = new double[LINKS * 3];
		final double[] v = new double[LINKS * 3];
		boolean laid;
		double tipX, tipY, tipZ;
		/** Anchors this frame (world): hips, and the body's facing and right. */
		double ax, ay, az, fx, fz, rx, rz;
		double ground;
		float scale = 1.0F;
		/** How the hips are moving (blocks a second, eased), and where they were last frame. */
		double vax, vay, vaz, lastAx = Double.NaN, lastAy, lastAz;
	}

	private static final Map<Integer, Tail> TAILS = new HashMap<>();
	/** Players whose body should close over as cubes into skin now (two legs back): read by PlayerFrame. */
	private static final Set<Integer> FUSE = new HashSet<>();

	/** Whether this player's own two legs are not drawn right now (the tail, the six legs or a change between them stands in). */
	public static boolean hidesLegs(final Player player) {
		if (!NanoSettings.enabled) {
			return false;
		}
		if (NanoArms.legs(player)) {
			return true;
		}
		final Tail tail = TAILS.get(player.getId());
		return tail != null && (tail.amt > 0.001F || tail.rise > 0.001F);
	}

	/** Up on the six legs (or rising or drawing them in), rather than on the tail. */
	/** Are this player's legs nanites now (the legs form's tail, or up on the six legs)? */
	public static boolean active(final int id) {
		return TAILS.containsKey(id);
	}

	public static boolean risen(final Player player) {
		final Tail tail = TAILS.get(player.getId());
		return NanoAttachments.get(player).form() == NanoForm.RISEN || tail != null && tail.rise > tail.amt;
	}

	/** (PlayerFrame) whether this player's body was just given its two legs back, so it settles as cubes into skin. */
	public static boolean takeFuse(final int id) {
		return FUSE.remove(id);
	}

	/** Gone with the world. */
	public static void clear() {
		TAILS.clear();
		FUSE.clear();
	}

	/** Forms drawn with your own two legs. */
	private static boolean twoLegs(final NanoForm form) {
		return form == NanoForm.HUMAN || form == NanoForm.THRUST || form == NanoForm.GRAPPLE;
	}

	/** A colour kept in two floats (each half exact), as the drawing lists carry it. */
	private static float hi(final int color) {
		return (float) (color >>> 16);
	}

	private static float lo(final int color) {
		return (float) (color & 0xFFFF);
	}

	private static int color(final float hi, final float lo) {
		return (int) hi << 16 | (int) lo;
	}

	private static float seconds(final Minecraft minecraft, final float partial) {
		return minecraft.level == null ? 0.0F : (float) (((minecraft.level.getGameTime() % 2000000L) + partial) / 20.0);
	}

	private static float smooth(final float x) {
		final float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** Every frame, in the world's pass: move every tail on, and draw them. */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			TAILS.clear();
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final float now = seconds(minecraft, partial);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final List<float[]> solids = new ArrayList<>();
		final List<float[]> glows = new ArrayList<>();
		final Set<Integer> seen = new HashSet<>();
		for (AbstractClientPlayer player : minecraft.level.players()) {
			if (player.distanceToSqr(eye) > 80.0 * 80.0) {
				continue;
			}
			seen.add(player.getId());
			step(player, partial, now, eye, solids, glows);
		}
		TAILS.keySet().removeIf(id -> !seen.contains(id));
		if (solids.isEmpty() && glows.isEmpty()) {
			return;
		}
		final com.mojang.blaze3d.vertex.PoseStack poseStack = context.poseStack();
		if (!solids.isEmpty()) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE),
				(pose, buffer) -> {
					final float[] a = new float[9];
					for (float[] c : solids) {
						System.arraycopy(c, 3, a, 0, 9);
						NanoCubes.box(buffer, pose, c[0], c[1], c[2], a, color(c[12], c[13]), (int) c[14]);
					}
				});
		}
		if (!glows.isEmpty() && NanoSettings.glow) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final org.joml.Matrix4f m = pose.pose();
				final org.joml.Vector3f c = new org.joml.Vector3f(), d = new org.joml.Vector3f();
				final float[] a = new float[9];
				for (float[] g : glows) {
					m.transformPosition(g[0], g[1], g[2], c);
					for (int j = 0; j < 3; j++) {
						m.transformDirection(g[3 + j * 3], g[4 + j * 3], g[5 + j * 3], d);
						a[j * 3] = d.x;
						a[j * 3 + 1] = d.y;
						a[j * 3 + 2] = d.z;
					}
					Glow.box(buffer, c.x, c.y, c.z, a, color(g[12], g[13]));
				}
			});
		}
	}

	private static void step(final AbstractClientPlayer player, final float partial, final float now, final Vec3 eye, final List<float[]> solids,
		final List<float[]> glows) {
		final NanoForm form = NanoAttachments.get(player).form();
		final boolean legs = NanoSettings.enabled && NanoArms.legs(player);
		final float amtTarget = legs && form == NanoForm.LEGS ? 1.0F : 0.0F;
		final float riseTarget = legs && form == NanoForm.RISEN ? 1.0F : 0.0F;
		Tail tail = TAILS.get(player.getId());
		if (tail == null) {
			if (amtTarget == 0.0F && riseTarget == 0.0F) {
				return;
			}
			// first seen already in the form (just come into view): no change to show
			tail = new Tail();
			tail.last = form;
			tail.amt = amtTarget;
			tail.rise = riseTarget;
			TAILS.put(player.getId(), tail);
		}
		final float dt = Float.isNaN(tail.time) ? 0.0F : Mth.clamp(now - tail.time, 0.0F, 0.1F);
		tail.time = now;
		if (form != tail.last) {
			if (form == NanoForm.LEGS) {
				// out of your two legs the cubes fly into the tail; out of anything else it grows from the hips
				tail.morph = twoLegs(tail.last);
			} else if (tail.last == NanoForm.LEGS) {
				tail.morph = twoLegs(form);
			}
			tail.riseToLegs = tail.last == NanoForm.RISEN && twoLegs(form);
			tail.last = form;
		}
		final float rate = dt / CHANGE;
		final float amtBefore = tail.amt, riseBefore = tail.rise;
		tail.amt = amtTarget > tail.amt ? Math.min(amtTarget, tail.amt + rate) : Math.max(amtTarget, tail.amt - rate);
		tail.rise = riseTarget > tail.rise ? Math.min(riseTarget, tail.rise + rate) : Math.max(riseTarget, tail.rise - rate);
		if (amtBefore > 0.0F && tail.amt <= 0.0F && tail.morph || riseBefore > 0.0F && tail.rise <= 0.0F && tail.riseToLegs) {
			// your two legs are back: the body settles as cubes into seamless skin (Andy's note on c1)
			FUSE.add(player.getId());
			tail.morph = false;
			tail.riseToLegs = false;
		}
		anchor(player, partial, tail);
		hipsMoved(tail, dt);
		simulate(player, tail, dt, now);
		final boolean hidden = player.isInvisible() || player.isSpectator() || player.isSleeping();
		if (!hidden) {
			final int light = Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(player, partial);
			final float energy = Math.max(0.35F, com.jaymospowers.client.power.nanite.NanoLook.energy(player));
			cubes(player, tail, now, eye, light, energy, solids, glows);
		}
		if (tail.amt <= 0.0F && tail.rise <= 0.0F && amtTarget == 0.0F && riseTarget == 0.0F) {
			TAILS.remove(player.getId());
		}
	}

	/** Where the tail hangs from this frame: the hips (lower and further back crouching; behind you, lying along, swimming or flying). */
	private static void anchor(final Player player, final float partial, final Tail tail) {
		final Vec3 at = player.getPosition(partial);
		final float scale = player.getScale();
		final float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		tail.scale = scale;
		tail.fx = -Mth.sin(yaw);
		tail.fz = Mth.cos(yaw);
		tail.rx = -Mth.cos(yaw);
		tail.rz = -Mth.sin(yaw);
		double up = 12.0F * PX * scale, back = 0.0;
		if (lying(player)) {
			up = 0.35 * scale;
			back = 0.3 * scale;
		} else if (player.isCrouching()) {
			up = 0.58 * scale;
			back = 4.0F * PX * scale;
		}
		tail.ax = at.x - tail.fx * back;
		tail.ay = at.y + up;
		tail.az = at.z - tail.fz * back;
		tail.ground = ground(player, tail.ax, tail.ay, tail.az);
	}

	/** How the hips moved since last frame (eased, so a stop or a turn swings the tail rather than snapping it). */
	private static void hipsMoved(final Tail tail, final float dt) {
		if (dt <= 0.0F) {
			return;
		}
		if (!Double.isNaN(tail.lastAx)) {
			final double k = 1.0 - Math.exp(-dt * 10.0);
			final double vx = (tail.ax - tail.lastAx) / dt, vy = (tail.ay - tail.lastAy) / dt, vz = (tail.az - tail.lastAz) / dt;
			final boolean jumped = vx * vx + vy * vy + vz * vz > 40.0 * 40.0;
			tail.vax = jumped ? 0.0 : tail.vax + (vx - tail.vax) * k;
			tail.vay = jumped ? 0.0 : tail.vay + (vy - tail.vay) * k;
			tail.vaz = jumped ? 0.0 : tail.vaz + (vz - tail.vaz) * k;
		}
		tail.lastAx = tail.ax;
		tail.lastAy = tail.ay;
		tail.lastAz = tail.az;
	}

	private static boolean lying(final Player player) {
		return player.isVisuallySwimming() || player.isFallFlying() || player.isAutoSpinAttack();
	}

	/** The top of whatever is under the hips, up to three blocks down (far below, when there's nothing). */
	private static double ground(final Player player, final double x, final double y, final double z) {
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
		for (int i = 0; i < 4; i++) {
			final BlockState state = player.level().getBlockState(pos);
			final VoxelShape shape = state.getCollisionShape(player.level(), pos);
			if (!shape.isEmpty()) {
				final double top = pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
				if (top <= y + 0.01) {
					return top;
				}
			}
			pos.move(0, -1, 0);
		}
		return y - 100.0;
	}

	/** Which way link {@code i} hangs from the one above it: down and a little back, curling more toward the tip, swaying. */
	private static void restWay(final Player player, final Tail tail, final int i, final float now, final double[] out) {
		final float k = (float) i / LINKS;
		final float sway = 0.16F * k * Mth.sin(now * 1.9F + i * 0.7F + player.getId());
		double x, y, z;
		if (lying(player)) {
			x = -tail.fx;
			y = -0.12;
			z = -tail.fz;
		} else {
			final double back = 0.1 + 0.5 * Math.pow(k, 1.5);
			x = -tail.fx * back;
			y = -1.0;
			z = -tail.fz * back;
		}
		x += tail.rx * sway;
		z += tail.rz * sway;
		// leaning back against the way you're going, the further down the more
		final double flat = Math.sqrt(tail.vax * tail.vax + tail.vaz * tail.vaz);
		if (flat > 0.05) {
			final double lean = Math.min(TRAIL_MAX, flat * TRAIL) * (0.5 + 0.5 * k) / flat;
			x -= tail.vax * lean;
			z -= tail.vaz * lean;
		}
		final double len = Math.sqrt(x * x + y * y + z * z);
		out[0] = x / len;
		out[1] = y / len;
		out[2] = z / len;
	}

	/** The chain on its springs: hung from the hips, pulled to hang, swinging and trailing as you move, kept off the ground. */
	private static void simulate(final Player player, final Tail tail, final float dt, final float now) {
		final double seg = LENGTH * tail.scale / (LINKS - 1);
		final double[] p = tail.p, v = tail.v, way = new double[3];
		final double floor = tail.ground + HOVER * tail.scale;
		final double jump = Math.abs(p[0] - tail.ax) + Math.abs(p[1] - tail.ay) + Math.abs(p[2] - tail.az);
		if (!tail.laid || jump > 2.5) {
			// lay it out hanging as it should (first seen, or moved far at once)
			p[0] = tail.ax;
			p[1] = tail.ay;
			p[2] = tail.az;
			for (int i = 1; i < LINKS; i++) {
				restWay(player, tail, i, now, way);
				for (int j = 0; j < 3; j++) {
					p[i * 3 + j] = p[(i - 1) * 3 + j] + way[j] * seg;
					v[i * 3 + j] = 0.0;
				}
				p[i * 3 + 1] = Math.max(p[i * 3 + 1], floor);
			}
			tail.laid = true;
		}
		final double tipX = p[(LINKS - 1) * 3], tipY = p[(LINKS - 1) * 3 + 1], tipZ = p[(LINKS - 1) * 3 + 2];
		final int steps = Math.max(1, Mth.ceil(dt * 120.0F));
		final double h = dt / steps;
		for (int s = 0; s < steps; s++) {
			p[0] = tail.ax;
			p[1] = tail.ay;
			p[2] = tail.az;
			final double fade = Math.exp(-DAMP * h);
			v[0] = tail.vax;
			v[1] = tail.vay;
			v[2] = tail.vaz;
			for (int i = 1; i < LINKS; i++) {
				restWay(player, tail, i, now, way);
				for (int j = 0; j < 3; j++) {
					final int o = i * 3 + j;
					final double want = p[(i - 1) * 3 + j] + way[j] * seg;
					// (the swing dies away against the link above, so walking along carries the tail with you)
					final double above = v[(i - 1) * 3 + j];
					v[o] = above + (v[o] - above) * fade + (want - p[o]) * PULL * h;
					p[o] += v[o] * h;
				}
			}
			for (int i = 1; i < LINKS; i++) {
				final int o = i * 3, q = (i - 1) * 3;
				double dx = p[o] - p[q], dy = p[o + 1] - p[q + 1], dz = p[o + 2] - p[q + 2];
				final double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (len > 1.0E-6) {
					p[o] = p[q] + dx / len * seg;
					p[o + 1] = p[q + 1] + dy / len * seg;
					p[o + 2] = p[q + 2] + dz / len * seg;
				}
				if (p[o + 1] < floor) {
					p[o + 1] = floor;
					v[o + 1] = Math.max(0.0, v[o + 1]);
				}
			}
		}
		if (dt > 0.0F) {
			tail.tipX = (p[(LINKS - 1) * 3] - tipX) / dt;
			tail.tipY = (p[(LINKS - 1) * 3 + 1] - tipY) / dt;
			tail.tipZ = (p[(LINKS - 1) * 3 + 2] - tipZ) / dt;
		}
	}

	/** A point {@code s} of the way down the chain (0 the hips, 1 the tip), and the way the chain runs there (unit). */
	private static void along(final Tail tail, final float s, final double[] at, final double[] dir) {
		final float f = Mth.clamp(s, 0.0F, 1.0F) * (LINKS - 1);
		final int i = Math.min(LINKS - 2, (int) f);
		final float k = f - i;
		final double[] p = tail.p;
		double dx = 0.0, dy = 0.0, dz = 0.0;
		for (int j = 0; j < 3; j++) {
			at[j] = p[i * 3 + j] + (p[(i + 1) * 3 + j] - p[i * 3 + j]) * k;
		}
		dx = p[(i + 1) * 3] - p[i * 3];
		dy = p[(i + 1) * 3 + 1] - p[i * 3 + 1];
		dz = p[(i + 1) * 3 + 2] - p[i * 3 + 2];
		final double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0E-6) {
			dir[0] = 0.0;
			dir[1] = -1.0;
			dir[2] = 0.0;
		} else {
			dir[0] = dx / len;
			dir[1] = dy / len;
			dir[2] = dz / len;
		}
	}


	/**
	 * The legs form (Andy, 2026-12-11, round 3): where your legs were, a buzzing ball of swarm cubes churning just like the
	 * scout swarm (each cube on its own tilted loop round the middle, some one way, some the other, tumbling, now and then
	 * catching the amethyst light), about the size of your legs, from the hips to the ground and a little wider than you. As
	 * you move it streams out behind you, each cube trailing by its own little delay. Its cubes are your legs' colours, by
	 * how far down they sit (see LegPalette). Out of two legs the cubes burst out of them into the ball (and gather back).
	 */
	private static void cubes(final Player player, final Tail tail, final float now, final Vec3 eye, final int light, final float energy,
		final List<float[]> solids, final List<float[]> glows) {
		final float px = PX * tail.scale;
		final float shown = tail.morph ? 1.0F : smooth(tail.amt);
		final float morphing = tail.morph ? tail.amt : 1.0F;
		final float glowK = tail.morph ? tail.amt * tail.amt : 1.0F;
		if (tail.amt > 0.001F && shown > 0.001F) {
			final Paint paint = paint(player);
			final CubeStream.Sink sink = sink(eye, light, solids, glows);
			final double height = 12.0F * px;
			final double cx = tail.ax, cy = tail.ay - height * 0.5, cz = tail.az;
			final float wide = BALL_WIDE * px, deep = BALL_DEEP * px, tall = (float) height * 0.5F;
			final float breathe = 1.0F + 0.08F * Mth.sin(now * 1.1F);
			final int seed = player.getId() * 977;
			final float[] axes = new float[9];
			final org.joml.Quaternionf turn = new org.joml.Quaternionf();
			final org.joml.Vector3f a = new org.joml.Vector3f(), b = new org.joml.Vector3f(), axis = new org.joml.Vector3f(), v = new org.joml.Vector3f();
			for (int i = 0; i < BALL_CUBES; i++) {
				final int h = NanoCubes.hash(seed, i, 11, 5);
				// a random tilt for the loop, and two arms across it
				direction(h, 0, axis);
				a.set(axis.y, -axis.x, 0.0F);
				if (a.lengthSquared() < 1.0E-4F) {
					a.set(1.0F, 0.0F, 0.0F);
				}
				a.normalize();
				axis.cross(a, b).normalize();
				// more cubes toward the middle than the edge, so it reads as one cloud
				final float r = 0.12F + 0.88F * (float) Math.pow(rnd(h, 1), 0.7);
				final float squash = 0.55F + 0.45F * rnd(h, 2);
				final float speed = (1.4F + 3.2F * rnd(h, 3)) * ((h & 16) != 0 ? 1.0F : -1.0F);
				final float angle = rnd(h, 4) * Mth.TWO_PI + speed * now;
				final float cos = Mth.cos(angle) * breathe, sin = Mth.sin(angle) * breathe * squash;
				// across (your right), up, and front to back, each scaled to the ball's size
				final float ox = (a.x * cos + b.x * sin) * r, oy = (a.y * cos + b.y * sin) * r, oz = (a.z * cos + b.z * sin) * r;
				double x = cx + (tail.rx * ox * wide + tail.fx * oz * deep) * shown;
				double y = cy + oy * tall * shown + (1.0F - shown) * tall;
				double z = cz + (tail.rz * ox * wide + tail.fz * oz * deep) * shown;
				// moving, it streams out behind you: each cube trails by its own little delay
				final float lag = 0.02F + 0.16F * (float) Math.pow(rnd(h, 5), 1.5);
				x -= tail.vax * lag;
				y -= tail.vay * lag;
				z -= tail.vaz * lag;
				final float half = px * 0.5F * (1.0F - NanoCubes.GAP) * (tail.morph ? 1.0F : 0.4F + 0.6F * shown);
				y = Math.max(y, tail.ground + half);
				final float f = Mth.clamp((float) ((tail.ay - y) / height), 0.0F, 1.0F);
				if (morphing < 1.0F) {
					// bursting out of your two legs (or gathering back into them), the hips' cubes first, along curves that bow out
					final float hl = Mth.sqrt(ox * ox + oz * oz);
					final float side = hl < 1.0E-4F ? 1.0F : ox / hl, front = hl < 1.0E-4F ? 0.0F : oz / hl;
					final float e = smooth(morphing * 1.45F - f * 0.45F);
					final double[] from = legSpot(tail, side, front, f, px);
					final float bow = Mth.sin(e * Mth.PI) * 3.0F * px;
					x = from[0] + (x - from[0]) * e + (side * tail.rx + front * tail.fx) * bow;
					y = from[1] + (y - from[1]) * e + Mth.sin(e * Mth.PI) * px;
					z = from[2] + (z - from[2]) * e + (side * tail.rz + front * tail.fz) * bow;
				}
				// each cube tumbles on its own axis
				direction(h, 6, v);
				turn.rotationAxis((2.0F + 6.0F * rnd(h, 7)) * now * ((h & 32) != 0 ? 1.0F : -1.0F), v.x, v.y, v.z);
				axes(turn, half, axes);
				sink.cube(x, y, z, axes, paint.color(f, h));
				// now and then a cube catches the nanite light and sparkles
				final float wave = Mth.sin(rnd(h, 8) * Mth.TWO_PI + Mth.TWO_PI * (0.5F + rnd(h, 9)) * now);
				if (wave > 0.97F && energy > 0.0F && glowK > 0.0F) {
					axes(turn, half * 1.6F, axes);
					sink.glow(x, y, z, axes, Glow.color((wave - 0.97F) / 0.03F * 0.55F * energy * glowK, 0.25F));
				}
			}
		}
		strands(player, tail, now, eye, light, energy, solids, glows);
	}

	/** How many cubes make the legs form's swarm, and its half-width and half-depth (pixels): a little wider than you. */
	private static final int BALL_CUBES = 260;
	private static final float BALL_WIDE = 5.5F, BALL_DEEP = 4.0F;

	/** A steady random number 0 to 1 for this cube, the {@code k}th. */
	private static float rnd(final int hash, final int k) {
		return (NanoCubes.hash(hash, k, 13, 19) & 0xFFFF) / 65536.0F;
	}

	/** A steady random direction for this cube. */
	private static void direction(final int hash, final int k, final org.joml.Vector3f out) {
		final float y = rnd(hash, k + 40) * 2.0F - 1.0F;
		final float around = rnd(hash, k + 41) * Mth.TWO_PI;
		final float ring = Mth.sqrt(Math.max(0.0F, 1.0F - y * y));
		out.set(ring * Mth.cos(around), y, ring * Mth.sin(around));
	}

	private static void axes(final org.joml.Quaternionf turn, final float half, final float[] out) {
		final org.joml.Vector3f a = new org.joml.Vector3f();
		turn.transform(half, 0.0F, 0.0F, a);
		out[0] = a.x;
		out[1] = a.y;
		out[2] = a.z;
		turn.transform(0.0F, half, 0.0F, a);
		out[3] = a.x;
		out[4] = a.y;
		out[5] = a.z;
		turn.transform(0.0F, 0.0F, half, a);
		out[6] = a.x;
		out[7] = a.y;
		out[8] = a.z;
	}

	/** The cubes' colours: your legs' own, down the legs as down the tail (see LegPalette), each a shade lighter or darker. */
	private interface Paint extends CubeStream.Paint {
	}

	private static Paint paint(final Player player) {
		final CubeStream.Paint paint = LegPalette.paint(player, player.getId(), SuitColors.OWN_PLATES);
		return paint::color;
	}

	/** Collects cubes (world space) as camera-relative draw lists. */
	private static CubeStream.Sink sink(final Vec3 eye, final int light, final List<float[]> solids, final List<float[]> glows) {
		return new CubeStream.Sink() {
			@Override
			public void cube(final double x, final double y, final double z, final float[] a, final int color) {
				solids.add(new float[] {(float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8],
					hi(color), lo(color), light});
			}

			@Override
			public void glow(final double x, final double y, final double z, final float[] a, final int color) {
				glows.add(new float[] {(float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8],
					hi(color), lo(color)});
			}
		};
	}

	/**
	 * Where a tail cube starts (or ends) in your two legs: the leg on its side, round that leg as it is round the tail, as far
	 * down the leg as it is down the tail.
	 */
	private static double[] legSpot(final Tail tail, final float cos, final float sin, final float f, final float px) {
		final float side = cos >= 0.0F ? 2.0F : -2.0F;
		final double across = (side + cos * 1.8F) * px, front = sin * 1.8F * px, down = f * 12.0F * px;
		return new double[] {tail.ax + tail.rx * across + tail.fx * front, tail.ay - down, tail.az + tail.rz * across + tail.fz * front};
	}

	/**
	 * Rising onto the six legs (or drawing them back in): six streams of cubes pull out of the swarm and reach out to where
	 * the legs stand, gone as the legs take your weight (Andy's picks c6, e-rise).
	 */
	private static void strands(final Player player, final Tail tail, final float now, final Vec3 eye, final int light, final float energy,
		final List<float[]> solids, final List<float[]> glows) {
		final float k = tail.rise;
		if (k <= 0.001F || k >= 0.999F || tail.riseToLegs) {
			return;
		}
		final float weight = Mth.sin(k * Mth.PI);
		if (weight < 0.05F) {
			return;
		}
		final float px = PX * tail.scale;
		// out of the swarm where your legs were: from its middle
		final double[] start = {tail.ax, tail.ay - 6.0F * px, tail.az};
		final double floor = Math.max(tail.ground + HOVER * tail.scale, tail.ground);
		final float[][] ways = {{-0.7F, 0.7F}, {0.7F, 0.7F}, {-0.7F, -0.7F}, {0.7F, -0.7F}, {-1.0F, 0.0F}, {1.0F, 0.0F}};
		final Paint paint = paint(player);
		final CubeStream.Sink sink = sink(eye, light, solids, glows);
		final float reach = smooth(k * 1.6F);
		for (int s = 0; s < ways.length; s++) {
			final double ex = tail.ax + (tail.rx * ways[s][0] + tail.fx * ways[s][1]) * 0.62 * tail.scale;
			final double ez = tail.az + (tail.rz * ways[s][0] + tail.fz * ways[s][1]) * 0.62 * tail.scale;
			final double arch = 0.18 * tail.scale;
			final CubeStream.Curve curve = (u, at, way) -> {
				at[0] = start[0] + (ex - start[0]) * u;
				at[1] = start[1] + (floor - start[1]) * u + Mth.sin(u * Mth.PI) * arch;
				at[2] = start[2] + (ez - start[2]) * u;
				way[0] = ex - start[0];
				way[1] = floor - start[1] + Mth.cos(u * Mth.PI) * Mth.PI * arch;
				way[2] = ez - start[2];
				final double len = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
				if (len > 1.0E-6) {
					way[0] /= len;
					way[1] /= len;
					way[2] /= len;
				} else {
					way[1] = -1.0;
				}
			};
			CubeStream.draw(curve, new CubeStream.Look(40, 1.8F * px * weight, 0.7F * px * weight, px, 0.15F, 1.0F), now, player.getId() * 131 + s * 7,
				paint, energy, weight, reach, null, (f, cos, sin, hash, pos) -> {
				}, sink);
		}
	}
}
