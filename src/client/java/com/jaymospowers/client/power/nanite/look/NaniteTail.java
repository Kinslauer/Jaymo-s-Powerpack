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
 * The legs form's look (Andy 2026-12-11, "the nanite legs ... should look like a nanite version of the wispy ghost tail"):
 * below the waist one tail of the swarm's packed cubes, as wide as your hips where it starts and tapering to a point, hanging
 * from the hips and trailing behind as you move (a chain of links on springs, like the ki ghosts' tail), its tip hovering just
 * over the ground, so you seem to glide. Its cubes are the nanites' gunmetal, lit amethyst through the gaps (dimmer as energy
 * runs low); leggings and boots you wear turn into cubes of their own colour in it (the top of the tail and the tip). A thin
 * stream of loose cubes peels off the tip and fades, more the faster you go.
 * <p>
 * Every change flows (Andy's picks c1 to c6, about half a second, never holding you up): from your two legs the cubes fly
 * along curved paths into the tail, and back out into two legs, the body then settling as cubes into seamless skin; up onto
 * the six legs the tail draws up into the hips as it splits into six strands reaching out to where the legs will stand (and
 * grows back down as they draw in); into any other form it draws up into the body as the body comes apart.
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
	/** Loose cubes off the tip: a few a second at rest, more per block a second of speed; how long one lasts (seconds). */
	private static final float SHED_REST = 3.0F, SHED_SPEED = 11.0F, SHED_LIFE = 0.75F;
	private static final int SHED_MAX = 48;

	private static final class Loose {
		double x, y, z, vx, vy, vz;
		float age, life, size;
		int hash;
		boolean lit;
	}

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
		float shed;
		final List<Loose> loose = new ArrayList<>();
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
	private static final Random RANDOM = new Random();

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
			shed(player, tail, dt, now, eye, light, solids, glows);
		} else {
			tail.loose.clear();
		}
		if (tail.amt <= 0.0F && tail.rise <= 0.0F && tail.loose.isEmpty() && amtTarget == 0.0F && riseTarget == 0.0F) {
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
	 * The tail: a loose cloud of the swarm's cubes in the tail's shape, churning round the chain and drifting down it, thick
	 * at the hips and wispy at the tip (Andy's round 2 picks); its cubes the colours of your legs and what's worn on them.
	 */
	private static void cubes(final Player player, final Tail tail, final float now, final Vec3 eye, final int light, final float energy,
		final List<float[]> solids, final List<float[]> glows) {
		final float px = PX * tail.scale;
		// grown from (or drawn up into) the hips: how much of the tail shows; out of two legs it all shows, its cubes on the way
		final float shown = tail.morph ? 1.0F : smooth(tail.amt);
		final float morphing = tail.morph ? tail.amt : 1.0F;
		final float glowK = tail.morph ? tail.amt * tail.amt : 1.0F;
		if (tail.amt > 0.001F && shown > 0.001F) {
			final Paint paint = paint(player);
			final CubeStream.Curve curve = (f, at, way) -> along(tail, f, at, way);
			final CubeStream.Morph morph = morphing >= 1.0F ? (f, cos, sin, hash, pos) -> {
			} : (f, cos, sin, hash, pos) -> {
				// on the way between your two legs and the tail, along a curve that bows out, the hips' cubes first
				final float e = smooth(morphing * 1.45F - f * 0.45F);
				final double[] from = legSpot(tail, cos, sin, f, px);
				final float bow = Mth.sin(e * Mth.PI) * 2.6F * px;
				pos[0] = from[0] + (pos[0] - from[0]) * e + (cos * tail.rx - sin * tail.fx * 0.5) * bow - tail.fx * bow * 0.4;
				pos[1] = from[1] + (pos[1] - from[1]) * e + Mth.sin(e * Mth.PI) * px;
				pos[2] = from[2] + (pos[2] - from[2]) * e + (cos * tail.rz - sin * tail.fz * 0.5) * bow - tail.fz * bow * 0.4;
			};
			CubeStream.draw(curve, new CubeStream.Look(TAIL_CUBES, HIP_X * px, 0.5F * px, px, 0.12F, HIP_Z / HIP_X), now, player.getId() * 977,
				paint, energy, glowK, shown, new double[] {tail.rx, 0.0, tail.rz}, morph, sink(eye, light, solids, glows));
		}
		strands(player, tail, now, eye, light, energy, solids, glows);
	}

	/** How many cubes make the tail. */
	private static final int TAIL_CUBES = 300;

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
	 * Rising onto the six legs (or drawing them back in): the tail splits into six streams of cubes reaching out to where the
	 * legs stand, gone as the legs take your weight (Andy's pick c6).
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
		final double[] start = new double[3], dir = new double[3];
		along(tail, Math.max(0.05F, (tail.morph ? 1.0F : smooth(tail.amt)) * (1.0F - k)), start, dir);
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

	/** Loose cubes peeling off the tip and fading (shrinking away), more the faster you go (Andy's pick a3). */
	private static void shed(final Player player, final Tail tail, final float dt, final float now, final Vec3 eye, final int light, final List<float[]> solids,
		final List<float[]> glows) {
		final float shown = tail.morph ? (tail.amt >= 0.999F ? 1.0F : 0.0F) : smooth(tail.amt) * (1.0F - tail.rise);
		if (shown > 0.6F && dt > 0.0F) {
			final double speed = Math.sqrt(tail.tipX * tail.tipX + tail.tipY * tail.tipY + tail.tipZ * tail.tipZ);
			tail.shed += (float) (SHED_REST + SHED_SPEED * Math.min(speed, 8.0)) * dt;
			final double[] at = new double[3], dir = new double[3];
			along(tail, shown * 0.97F, at, dir);
			while (tail.shed >= 1.0F && tail.loose.size() < SHED_MAX) {
				tail.shed -= 1.0F;
				final Loose cube = new Loose();
				final float px = PX * tail.scale;
				cube.x = at[0] + (RANDOM.nextFloat() - 0.5F) * px * 1.5F;
				cube.y = at[1] + (RANDOM.nextFloat() - 0.5F) * px;
				cube.z = at[2] + (RANDOM.nextFloat() - 0.5F) * px * 1.5F;
				cube.vx = tail.tipX * 0.35 + (RANDOM.nextFloat() - 0.5F) * 0.35;
				cube.vy = tail.tipY * 0.35 + (RANDOM.nextFloat() - 0.2F) * 0.2;
				cube.vz = tail.tipZ * 0.35 + (RANDOM.nextFloat() - 0.5F) * 0.35;
				cube.life = SHED_LIFE * (0.65F + RANDOM.nextFloat() * 0.6F);
				cube.size = px * (0.42F + RANDOM.nextFloat() * 0.18F);
				cube.hash = RANDOM.nextInt(Integer.MAX_VALUE);
				cube.lit = RANDOM.nextInt(4) == 0;
				tail.loose.add(cube);
			}
			tail.shed = Math.min(tail.shed, 1.0F);
		}
		final CubeStream.Paint paint = paint(player);
		final java.util.Iterator<Loose> it = tail.loose.iterator();
		while (it.hasNext()) {
			final Loose cube = it.next();
			cube.age += dt;
			if (cube.age >= cube.life) {
				it.remove();
				continue;
			}
			final double drag = Math.exp(-2.2 * dt);
			cube.vx *= drag;
			cube.vy = cube.vy * drag + 0.06 * dt;
			cube.vz *= drag;
			cube.x += cube.vx * dt;
			cube.y += cube.vy * dt;
			cube.z += cube.vz * dt;
			final float left = 1.0F - cube.age / cube.life;
			final float half = cube.size * (float) Math.pow(left, 0.7);
			final float spin = now * 2.0F + (cube.hash & 255) * 0.1F;
			final float cs = Mth.cos(spin) * half, sn = Mth.sin(spin) * half;
			final float x = (float) (cube.x - eye.x), y = (float) (cube.y - eye.y), z = (float) (cube.z - eye.z);
			solids.add(new float[] {x, y, z, cs, 0, sn, 0, half, 0, -sn, 0, cs, hi(paint.color(1.0F, cube.hash)), lo(paint.color(1.0F, cube.hash)), light});
			if (cube.lit) {
				glows.add(new float[] {x, y, z, half * 1.3F, 0, 0, 0, half * 1.3F, 0, 0, 0, half * 1.3F, hi(Glow.color(0.7F * left, 0.5F)), lo(Glow.color(0.7F * left, 0.5F))});
			}
		}
	}
}
