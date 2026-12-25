package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.look.BodyGlow;
import com.jaymospowers.client.power.nanite.look.Glow;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.client.power.nanite.voxel.VoxelCube;
import com.jaymospowers.power.nanite.form.Looks;
import com.jaymospowers.power.nanite.form.MobCopy;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A player's nanites as free-flying cubes. Only exists while a form is showing or the body
 * is changing shape; once the player is back to normal and every cube has landed, it goes
 * away and the body is drawn straight from the model again (the fast way).
 *
 * "Local" space below = the player's own spot: origin at the feet, world directions, y up.
 * Each cube has a position, a speed, a turn (quaternion) and a size. A change of form kicks
 * every cube outward ("burst"), then springs pull them to their new spots, and finally each
 * cube locks onto its spot so moving shapes (a turning boat, swinging arms) stay crisp.
 */
public final class CubeCloud {
	/** How hard the springs pull (bigger = snappier). */
	private static final float SPRING = 13.0F;
	/** How fast cubes turn and resize toward their spot. */
	private static final float TURN_RATE = 11.0F;
	/** Cubes don't all leave at once: each waits up to this long (seconds) before being pulled. */
	private static final float MAX_DELAY = 0.1F;
	/** After being pulled this long (seconds), a cube starts locking onto its spot... */
	private static final float LOCK_START = 0.16F;
	/** ...and is fully locked this much later. */
	private static final float LOCK_LENGTH = 0.14F;
	/** How fast cubes flow off toward their new spots as a change starts (a share of the way there, per second). */
	private static final float LEAD = 2.5F;
	/** Pull of gravity on knocked-off cubes (blocks per second, per second). */
	private static final float GRAVITY = 22.0F;
	private static final float AIR_DRAG = 0.4F;
	/** The mound a body falls apart into: how tall in the middle, and how far out it reaches (blocks). */
	private static final float HEAP_HEIGHT = 0.55F;
	private static final float HEAP_RADIUS = 1.1F;
	/** No floor under the player (in the air): knocked-off cubes just keep falling until called back. */
	public static final float NO_FLOOR = -100.0F;
	/** How fast a flaring cube cools down (per second). */
	private static final float HEAT_COOLING = 3.2F;

	private final int n;
	private final float[] pos;
	private final float[] vel;
	private final float[] rot;
	private final float[] size;
	private final float[] targetPos;
	private final float[] targetRot;
	private final float[] targetSize;
	private final float[] uv;
	private final int[] layerOf;
	/** Suited up as you changed, the form is made of the suit: its plates' color (ARGB; 0: your skin's own colors), and its lights'. */
	private int suitTint;
	private int suitLight;
	/** The glider's wings as they were built (Looks.WINGS_...): another pick rebuilds them. */
	private int wings;
	private final float[] phase;
	private final int[] tallestFirst;
	/** Which cubes a form would rather use: armor 3, solid skin 2, see-through-able outer skin layer 1. */
	private final byte[] priority;
	private final int[] formColor;
	private final boolean[] usesFormColor;
	private final int[] spotOf;
	/** When (cloud time) each cube stops flying free and gets pulled to its spot. */
	private final float[] releaseAt;
	/** When (cloud time) each cube takes on the new form's colors. */
	private final float[] switchAt;
	/** Knocked-off cubes fall, bounce on the ground and tumble, and stay put in the world while you move. */
	private final boolean[] falls;
	/** How hard a loose cube is pulled down, and how fast the air slows it (splatted cubes drift like a puff). */
	private final float[] fallGravity;
	private final float[] fallDrag;
	/** Part of absorbing the nanites: waits in the hand until {@link #launchAt}, then flies out growing. */
	private final boolean[] held;
	private final float[] launchAt;
	private static final int[] NANITE_COLORS = {0xFF8E2CE1, 0xFFA856F0, 0xFFC68BFA, 0xFF821FC9};
	/** A wild strain's lit nanites: its colour at these strengths. */
	private static final float[] WILD_SHADES = {0.75F, 1.0F, 0.88F, 0.55F};
	/** Wild nanites: the strain's colour, or -1 (see PlayerFrame). */
	private int wild = -1;
	private final float[] spin;
	private final SplittableRandom random = new SplittableRandom(1234L);

	// ---- the light
	/** How brightly each cube is glowing (0..1): flares at bursts, hits and splats, and while flying fast, then cools. */
	private final float[] heat;
	/** How each cube is moving (blocks per second): through the world if loose, against the body if not. */
	private final float[] motion;
	/** Cubes along the glider's leading edges carry a thin line of light (0 or 1). */
	private final float[] edge;
	/** The body's cores (the dark insides of the head, body, arms and legs, that glow through the gaps). */
	private final int coreN;
	private final float[] coreBox;   // center x, y, z then three half-axes (local space), per core
	private final float[] coreUv;
	private final int[] coreLayer;
	/** Each core shows only from this (cloud time): a rebuilt limb's insides wait until its cubes are back (see rebuild). */
	private final float[] coreAt;
	/** ...and not before this: an arrow going through opens the ones on its way for a moment (see part). */
	private final float[] coreOpenUntil;
	/** Which of the cubes (first one, how many) and which core (or -1) each box of the model became, per layer. */
	private final List<java.util.IdentityHashMap<ModelPart.Cube, int[]>> boxes = new java.util.ArrayList<>();
	/** Set by backTogether for the change back to the body: the cubes and cores of the limbs the swarm mended. */
	private boolean @Nullable [] rebuilt;
	private boolean @Nullable [] rebuiltCores;
	/** How long a mended limb takes to build out from its stump, from the first cube to the last (seconds). */
	private static final float REBUILD_TIME = 1.5F;
	/** How much of the cores shows (they're inside the body: only there in normal shape). */
	private float coreShow;
	/** Cores light up only after this (cloud time): absorbed nanites have to arrive first. */
	private float coreFrom;
	/** Extra light in the cores right after a hit or a splat (holes show the glow underneath). */
	private float coreFlare;
	/** How hot a lava shell has them glowing (0: none up; see LavaShellLook). */
	private float shellHeat;
	/** A band of light sweeping up the shape: when it started, how long it takes, how bright, and from/to what height. */
	private float scanStart = -100.0F;
	private float scanTime = 1.0F;
	private float scanPower;
	private float scanLow;
	private float scanHigh;
	private float nextScan = Float.MAX_VALUE;
	private final Sparks sparks = new Sparks();
	/** The climber or the ball: a shape worked out fresh every frame. */
	private @Nullable LiveShape live;
	/** Which cubes take on the live shape's own colors (body text pictures), or null. */
	private boolean @Nullable [] liveColored;
	/** Tiny cubes shed into the world: wisps off the glider's wing tips, foam off the boat's sides and spray at its bow. */
	private final Motes motes = new Motes();
	/** How many to shed (a running count: one goes when it passes 1). */
	private float shed;
	/** The boat's bow (the front cube at the water), or -1. */
	private int bow = -1;
	/** How fast the glider's going (0 to 1, eased), for how hard its wing ripples. */
	private float glideSpeed;
	/** How fast the body's moving through the world right now (blocks a second): what it sheds starts out going with it. */
	private float bodyVX;
	private float bodyVY;
	private float bodyVZ;
	/** Shed wisps: mostly the wing's own dark nanites, now and then a lit one. */
	private static final int[] WISP_DARK = {0xFF20252B, 0xFF2B3138, 0xFF363D46, 0xFF1A1E23};
	/** Foam and spray: white and the palest blues. */
	private static final int[] FOAM = {0xFFF3F8FA, 0xFFE2EFF4, 0xFFCFE5EE, 0xFFBBDCE8};
	/** The two cubes that leave trails (glider wing tips, the back corners of the boat), or -1. */
	private int tipA = -1;
	private int tipB = -1;

	private NanoForm form = NanoForm.HUMAN;
	private @Nullable BlockState block;
	private @Nullable FormShape shape;
	private boolean started;
	/** Seconds this cloud has existed (game time: stops while paused). */
	private float time;
	/** The last time any cube gets released; once everything after it has locked in, a change is over. */
	private float latestRelease;
	/** The mob being copied (MOB form), or null. */
	private @Nullable MobCopy copy;
	private boolean finished;
	private boolean anyFormColors;
	/** The player died: every cube is loose for good, shrinking away. */
	private boolean dying;
	/** How bright the cubes are (1, dimming while dying). */
	private float dim = 1.0F;
	/** How bright the nanites' light is for the energy left (see BodyGlow.energyLight; set by PlayerFrame each pass). */
	public float energyLight = 1.0F;
	/**
	 * Once a cube has locked into its spot in a form it grows over this long (seconds) until it meets its neighbours, so a
	 * finished ball, wall, bridge, boat or wing is a solid shape in the body's colors rather than a cloud of cubes. Only the
	 * cubes still on their way (and the loose motes at the edges) show as separate cubes.
	 */
	private static final float FUSE_TIME = 0.25F;
	private float shrink = 1.0F;
	/** Where the body fell apart (local space); the cubes settle into a mound around it. */
	private float heapX;
	private float heapZ;
	/** How high in the mound each cube comes to rest (0 = on the ground, 1 = as high as the mound goes there). */
	private float[] restHeight = new float[0];
	/** When (cloud time) the player died, for the light dying out. */
	private float diedAt;
	/** The ground under the player (local height), as of the last step. */
	private float groundY;

	// ------------------------------------------------------------------ the chameleon (blending in)

	/** Seconds to blend in from the feet up, and to come back into view from the head down. */
	private static final float BLEND_IN = 1.0F;
	private static final float BLEND_OUT = 0.3F;
	/** How far the blending has got (0 = not at all, 1 = all of you). */
	private float blend;
	/** Cubes showing what's behind them right now. */
	private final boolean[] blended;
	/** What each cube shows while blended (opaque color), and the light it's drawn with (that spot's). */
	private final int[] blendColor;
	private final int[] blendLight;
	/** Cubes whose blend color has been worked out at least once. */
	private final boolean[] blendKnown;
	/**
	 * For a cube with a block close behind it: that block's tile on the chameleon's picture sheet (0 = none, flat color),
	 * which side of it, where it is, and that side's shading; the cube wears the part of it that's right behind it.
	 */
	private final int[] blendTile;
	private final byte[] blendSide;
	private final int[] blendBlock;
	private final float[] blendShade;
	/** How far into the block that side is, and the game's smooth lighting at its four corners (brightness, then light). */
	private final float[] blendPlane;
	private final float[] blendCornerShade;
	private final int[] blendCornerLight;
	/** The picture sheet's round when these were worked out (it starts over when full). */
	private int blendSheet;
	/** Where the round of blend color updates has got to. */
	private int blendCursor;
	/** Where the camera was (relative to the body) when the blend colors were last all worked out. */
	private final float[] blendSeenFrom = {Float.MAX_VALUE, 0.0F, 0.0F};
	private boolean anyBlended;

	/** The decoy: how long a decoy takes to fill in from half its cubes as it sets off (seconds). */
	public static final float DECOY_FILL = 0.7F;
	/** Seconds to go see-through as the decoy sets off. */
	private static final float THIN_TIME = 0.25F;
	/**
	 * Each cube's place in the split (0 to 1, spread evenly, the same for you and your decoy): the cubes below one half
	 * go off as the decoy, the rest stay.
	 */
	private final float[] splitAt;
	/** How see-through you are (0 to 1: half your cubes away). */
	private float thin;
	/** Cubes hidden right now: those whose split place is below the first or at or above the second. */
	private float hideBelow;
	private float hideAbove = 1.0F;
	/** When a decoy's cubes land back on you (you fill back in then; no going see-through again just after, while the world catches up). */
	private float refillAt = -100.0F;
	private boolean refilled = true;

	// ------------------------------------------------------------------ meeting the world (steps, edges, gaps)

	/**
	 * While the cloud's clock is below this, the body is meeting the world (a step, an edge, bars): its dark insides stay
	 * hidden, and the cloud isn't finished.
	 */
	private float worldUntil = -1.0F;
	/**
	 * Cubes flowing through the world instead of sitting on their spots. Each is held off its spot by {@link #off} (blocks,
	 * the player's space), which springs back to nothing at the cube's own pace ({@link #flowRate} up and down, and
	 * {@link #FLOW_ACROSS} the other ways). Pouring up a step, they don't rise with the player: they're left where they were
	 * in the world and pour up after the body, the front foot first and the back foot last. They never pass into anything
	 * solid on the way (up the step's face, over its edge; in bars, only through the gaps). Back on its spot, a cube locks
	 * on again.
	 */
	private final boolean[] flow;
	private final float[] off;
	private final float[] flowRate;
	/** Each cube's spot last frame (so a spot that jumps, say to the next gap over, is flowed to rather than jumped to). */
	private final float[] lastTarget;
	/** How fast a flowing cube closes the gap to its spot across (per second; a spring that doesn't overshoot). */
	private static final float FLOW_ACROSS = 18.0F;
	/** Close enough to its spot to lock on again (blocks), and slow enough (blocks a second). */
	private static final float ARRIVED = 0.02F;
	private static final float SETTLED = 0.3F;
	/** Until then the body doesn't follow the player up or down (a step being poured up). */
	private float keepWorldUntil = -100.0F;
	/** When the body last walked off an edge: the legs reach down to the ground below as it drops. */
	private float droppedAt = -100.0F;
	/** How far the legs reach down right now (blocks). */
	private float reach;
	/** The gaps being streamed through right now, or null. */
	private com.jaymospowers.client.power.nanite.world.@Nullable GapMap gaps;
	/** Where in a gap each cube sits (so the ones sharing a gap spread across it): -0.5 to 0.5, across and up. */
	private final float[] gapU;
	private final float[] gapV;
	private final double[] scratchUv = new double[2];
	private final double[] scratchWorld = new double[3];

	private CubeCloud(final int n, final int cores) {
		this.n = n;
		this.flow = new boolean[n];
		this.off = new float[n * 3];
		this.flowRate = new float[n];
		this.lastTarget = new float[n * 3];
		this.gapU = new float[n];
		this.gapV = new float[n];
		for (int i = 0; i < n; i++) {
			this.gapU[i] = ((((i * 0x2545F491) >>> 9) & 0xFFFF) / 65536.0F) - 0.5F;
			this.gapV[i] = ((((i * 0x9E3779B1 + 0x632BE5AB) >>> 9) & 0xFFFF) / 65536.0F) - 0.5F;
		}
		this.heat = new float[n];
		this.motion = new float[n * 3];
		this.edge = new float[n];
		this.coreN = cores;
		this.coreBox = new float[cores * 12];
		this.coreUv = new float[cores * 2];
		this.coreLayer = new int[cores];
		this.coreAt = new float[cores];
		this.coreOpenUntil = new float[cores];
		Arrays.fill(this.coreAt, -100.0F);
		this.pos = new float[n * 3];
		this.vel = new float[n * 3];
		this.rot = new float[n * 4];
		this.size = new float[n * 3];
		this.targetPos = new float[n * 3];
		this.targetRot = new float[n * 4];
		this.targetSize = new float[n * 3];
		this.uv = new float[n * 12];
		this.layerOf = new int[n];
		this.phase = new float[n];
		this.tallestFirst = new int[n];
		this.priority = new byte[n];
		this.formColor = new int[n * 6];
		this.usesFormColor = new boolean[n];
		this.spotOf = new int[n];
		this.releaseAt = new float[n];
		this.switchAt = new float[n];
		this.falls = new boolean[n];
		this.fallGravity = new float[n];
		this.fallDrag = new float[n];
		this.held = new boolean[n];
		this.launchAt = new float[n];
		this.spin = new float[n * 3];
		this.blended = new boolean[n];
		this.blendColor = new int[n];
		this.blendLight = new int[n];
		this.blendKnown = new boolean[n];
		this.blendTile = new int[n];
		this.blendSide = new byte[n];
		this.blendBlock = new int[n * 3];
		this.blendShade = new float[n];
		this.blendPlane = new float[n];
		this.blendCornerShade = new float[n * 4];
		this.blendCornerLight = new int[n * 4];
		this.splitAt = new float[n];
		for (int i = 0; i < n; i++) {
			this.splitAt[i] = (((i * 0x9E3779B1) >>> 8) & 0xFFFF) / 65536.0F;
		}
	}

	// ------------------------------------------------------------------ building from the body

	/** Turns the body as it looks right now into free cubes. Null if there is nothing to turn into cubes. */
	public static @Nullable CubeCloud capture(final PlayerFrame frame) {
		final Walk counting = new Walk(frame, null, false);
		final int count = counting.count;
		if (count == 0) {
			return null;
		}
		final CubeCloud cloud = new CubeCloud(count, counting.cores);
		new Walk(frame, cloud, true);
		System.arraycopy(cloud.targetPos, 0, cloud.pos, 0, count * 3);
		System.arraycopy(cloud.targetRot, 0, cloud.rot, 0, count * 4);
		System.arraycopy(cloud.targetSize, 0, cloud.size, 0, count * 3);

		final Integer[] order = new Integer[count];
		for (int i = 0; i < count; i++) {
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Float.compare(cloud.pos[b * 3 + 1], cloud.pos[a * 3 + 1]));
		for (int i = 0; i < count; i++) {
			cloud.tallestFirst[i] = order[i];
		}
		Arrays.fill(cloud.spotOf, -1);
		cloud.coreShow = 1.0F;
		return cloud;
	}

	/**
	 * Going back to the body with more of it than went into the form: the swarm mended a lost limb (SwarmMend; Andy
	 * 2026-12-13: "the cubes taking the time to recoalesce into the form"). The cubes that were out come back together as
	 * usual, carried over from {@code old} as they are, and the mended limb's cubes build it out from the stump one after
	 * another once the rest has arrived ({@link #rebuild}). Null when there's nothing to rebuild (go on with {@code old}).
	 */
	public static @Nullable CubeCloud backTogether(final PlayerFrame frame, final CubeCloud old) {
		if (!old.started || old.dying || frame.dying || old.form == NanoForm.HUMAN || !frame.nano.form().bodyShaped()
			|| old.boxes.isEmpty() || new Walk(frame, null, false).count <= old.n) {
			return null;
		}
		final CubeCloud cloud = capture(frame);
		if (cloud == null) {
			return null;
		}
		final boolean[] fresh = new boolean[cloud.n];
		Arrays.fill(fresh, true);
		final boolean[] freshCores = new boolean[cloud.coreN];
		Arrays.fill(freshCores, true);
		int kept = 0;
		for (int layer = 0; layer < Math.min(cloud.boxes.size(), old.boxes.size()); layer++) {
			final java.util.IdentityHashMap<ModelPart.Cube, int[]> was = old.boxes.get(layer);
			for (Map.Entry<ModelPart.Cube, int[]> box : cloud.boxes.get(layer).entrySet()) {
				final int[] now = box.getValue();
				final int[] then = was.get(box.getKey());
				if (then == null || then[1] != now[1]) {
					continue;
				}
				for (int v = 0; v < now[1]; v++) {
					carry(old, then[0] + v, cloud, now[0] + v);
					fresh[now[0] + v] = false;
					kept++;
				}
				if (now[2] >= 0 && then[2] >= 0) {
					freshCores[now[2]] = false;
				}
			}
		}
		if (kept == 0) {
			return null;
		}
		cloud.time = old.time;
		cloud.started = true;
		cloud.form = old.form;
		cloud.block = old.block;
		cloud.copy = old.copy;
		cloud.latestRelease = old.latestRelease;
		cloud.coreShow = old.coreShow;
		cloud.coreFrom = old.coreFrom;
		cloud.coreFlare = old.coreFlare;
		cloud.dim = old.dim;
		cloud.shrink = old.shrink;
		cloud.blend = old.blend;
		cloud.thin = old.thin;
		cloud.hideBelow = old.hideBelow;
		cloud.hideAbove = old.hideAbove;
		cloud.refillAt = old.refillAt;
		cloud.refilled = old.refilled;
		cloud.worldUntil = old.worldUntil;
		cloud.keepWorldUntil = old.keepWorldUntil;
		cloud.droppedAt = old.droppedAt;
		cloud.reach = old.reach;
		cloud.groundY = old.groundY;
		cloud.bodyVX = old.bodyVX;
		cloud.bodyVY = old.bodyVY;
		cloud.bodyVZ = old.bodyVZ;
		cloud.nextScan = old.nextScan;
		cloud.energyLight = old.energyLight;
		cloud.rebuilt = fresh;
		cloud.rebuiltCores = freshCores;
		return cloud;
	}

	/** One cube carried over from another cloud as it is right now (where, how it's moving, how big, how lit). */
	private static void carry(final CubeCloud from, final int i, final CubeCloud to, final int j) {
		System.arraycopy(from.pos, i * 3, to.pos, j * 3, 3);
		System.arraycopy(from.vel, i * 3, to.vel, j * 3, 3);
		System.arraycopy(from.size, i * 3, to.size, j * 3, 3);
		System.arraycopy(from.rot, i * 4, to.rot, j * 4, 4);
		System.arraycopy(from.spin, i * 3, to.spin, j * 3, 3);
		System.arraycopy(from.motion, i * 3, to.motion, j * 3, 3);
		System.arraycopy(from.lastTarget, i * 3, to.lastTarget, j * 3, 3);
		System.arraycopy(from.off, i * 3, to.off, j * 3, 3);
		System.arraycopy(from.formColor, i * 6, to.formColor, j * 6, 6);
		to.usesFormColor[j] = from.usesFormColor[i];
		to.flow[j] = from.flow[i];
		to.flowRate[j] = from.flowRate[i];
		to.heat[j] = from.heat[i];
		to.releaseAt[j] = from.releaseAt[i];
		to.switchAt[j] = from.switchAt[i];
		to.falls[j] = from.falls[i];
		to.fallGravity[j] = from.fallGravity[i];
		to.fallDrag[j] = from.fallDrag[i];
		to.held[j] = from.held[i];
		to.launchAt[j] = from.launchAt[i];
	}

	/**
	 * The mended limb builds out from its stump: each new cube waits, too small to see, at the nearest cube of the body
	 * that came back, and once the rest of the body has arrived they set off one after another (the ones nearest the
	 * stump first), growing to full size on the way to their spots. A core of the new limb lights up once its cubes are in.
	 */
	private void rebuild(final boolean[] fresh, final boolean[] freshCores) {
		final int[] from = new int[this.n];
		final float[] away = new float[this.n];
		float farthest = 1.0E-3F;
		boolean anyKept = false;
		for (int i = 0; i < this.n; i++) {
			if (!fresh[i]) {
				anyKept = true;
				continue;
			}
			final int p = i * 3;
			int best = -1;
			float bestSq = Float.MAX_VALUE;
			for (int j = 0; j < this.n; j++) {
				if (fresh[j]) {
					continue;
				}
				final float dx = this.targetPos[j * 3] - this.targetPos[p];
				final float dy = this.targetPos[j * 3 + 1] - this.targetPos[p + 1];
				final float dz = this.targetPos[j * 3 + 2] - this.targetPos[p + 2];
				final float sq = dx * dx + dy * dy + dz * dz;
				if (sq < bestSq) {
					bestSq = sq;
					best = j;
				}
			}
			from[i] = best;
			away[i] = (float) Math.sqrt(bestSq);
			farthest = Math.max(farthest, away[i]);
		}
		if (!anyKept) {
			return;
		}
		final float start = this.latestRelease + LOCK_START + LOCK_LENGTH;
		float last = this.latestRelease;
		for (int i = 0; i < this.n; i++) {
			if (!fresh[i]) {
				continue;
			}
			final int p = i * 3;
			final int q = from[i] * 3;
			System.arraycopy(this.targetPos, q, this.pos, p, 3);
			System.arraycopy(this.targetRot, i * 4, this.rot, i * 4, 4);
			Arrays.fill(this.vel, p, p + 3, 0.0F);
			Arrays.fill(this.size, p, p + 3, 0.0F);
			Arrays.fill(this.off, p, p + 3, 0.0F);
			this.flow[i] = false;
			this.falls[i] = false;
			this.heat[i] = 0.0F;
			this.releaseAt[i] = start + REBUILD_TIME * away[i] / farthest + (float) this.random.nextDouble() * 0.08F;
			this.launchAt[i] = this.releaseAt[i];
			this.held[i] = true;
			this.switchAt[i] = this.releaseAt[i];
			last = Math.max(last, this.releaseAt[i]);
		}
		this.latestRelease = last;
		for (java.util.IdentityHashMap<ModelPart.Cube, int[]> layer : this.boxes) {
			for (int[] box : layer.values()) {
				if (box[2] < 0 || !freshCores[box[2]]) {
					continue;
				}
				float in = start;
				for (int v = 0; v < box[1]; v++) {
					in = Math.max(in, this.releaseAt[box[0] + v]);
				}
				this.coreAt[box[2]] = in + LOCK_START;
			}
		}
	}

	/**
	 * Walks every layer of the player (skin, armor; not trims) the same way the direct renderer
	 * does, and writes where each cube sits on the body into the cloud's targets.
	 * With no cloud it only counts the cubes.
	 */
	private static final class Walk {
		int count;
		int cores;
		private final @Nullable CubeCloud cloud;
		private final boolean firstFill;
		private final Vector3f ax = new Vector3f();
		private final Vector3f ay = new Vector3f();
		private final Vector3f az = new Vector3f();
		private final Matrix3f axes = new Matrix3f();
		private final Quaternionf turn = new Quaternionf();
		private TextureAlpha.Sampler alpha = TextureAlpha.UNKNOWN;
		private int coreIndex;
		/** The lost limbs' parts hidden for this layer's walk (shown again after it). */
		private final java.util.ArrayList<ModelPart> hidden = new java.util.ArrayList<>();

		/** A giant's cubes spread out instead of growing (see NanoLook.spread). */
		private final float spread;

		Walk(final PlayerFrame frame, final @Nullable CubeCloud cloud, final boolean firstFill) {
			this.cloud = cloud;
			this.firstFill = firstFill;
			this.spread = frame.spread;
			final Matrix4f rootInverse = new Matrix4f(frame.rootPose.pose()).invert();
			for (int layerIndex = 0; layerIndex < frame.layers.size(); layerIndex++) {
				final Layer layer = frame.layers.get(layerIndex);
				if (layer.isTrim()) {
					continue;
				}
				final PoseStack poseStack = new PoseStack();
				poseStack.last().pose().set(rootInverse).mul(layer.pose.pose());
				com.jaymospowers.client.power.nanite.NanoLook.pose(layer.model, layer.state);
				this.alpha = firstFill ? TextureAlpha.of(layer.texture) : TextureAlpha.UNKNOWN;
				if (!com.jaymospowers.client.wounds.ProstheticLayer.owns(layer.model)) {
					this.hideLost(layer.model.root(), layer.state);
				}
				try {
					this.walk(layer.model.root(), poseStack, layerIndex);
				} finally {
					for (ModelPart part : this.hidden) {
						part.visible = true;
					}
					this.hidden.clear();
				}
			}
		}

		/**
		 * The limbs this body has lost aren't there to come apart (Dismembered hides them when the body is drawn the usual
		 * way; the cubes are walked from the model on their own, so they hide them here too). Nothing is hidden when living
		 * bodies are drawn whole (streamer safe).
		 */
		private void hideLost(final ModelPart root, final Object state) {
			if (!(state instanceof net.minecraft.client.renderer.entity.state.EntityRenderState drawn)
				|| com.jaymospowers.client.blood.BloodSettings.streamerSafe()) {
				return;
			}
			final Integer lost = drawn.getData(com.jaymospowers.client.Dismembered.MISSING);
			if (lost == null || lost == 0) {
				return;
			}
			for (int limb : com.jaymospowers.core.Dismember.PARTS) {
				if ((lost & limb) == 0) {
					continue;
				}
				for (String name : com.jaymospowers.client.Dismembered.names(limb)) {
					final ModelPart part = com.jaymospowers.client.Dismembered.find(root, name);
					if (part != null && part.visible) {
						part.visible = false;
						this.hidden.add(part);
					}
				}
			}
		}

		private void walk(final ModelPart part, final PoseStack poseStack, final int layerIndex) {
			if (!part.visible) {
				return;
			}
			final ModelPartAccessor access = (ModelPartAccessor) (Object) part;
			final List<ModelPart.Cube> cubes = access.nanotech$getCubes();
			final Map<String, ModelPart> children = access.nanotech$getChildren();
			if (cubes.isEmpty() && children.isEmpty()) {
				return;
			}
			poseStack.pushPose();
			part.translateAndRotate(poseStack);
			if (!part.skipDraw) {
				for (ModelPart.Cube cube : cubes) {
					this.cube(cube, VoxelCube.of(cube), poseStack.last().pose(), layerIndex);
				}
			}
			for (ModelPart child : children.values()) {
				this.walk(child, poseStack, layerIndex);
			}
			poseStack.popPose();
		}

		/**
		 * How much a form wants this cube: armor 3, skin 2, invisible 0.
		 * If the texture can't be read: the skin's outer layer (often see-through) gets 1.
		 */
		private int priority(final float[] d, final int o, final int layerIndex, final boolean baseBox) {
			if (!this.alpha.known()) {
				return layerIndex > 0 ? 3 : baseBox ? 2 : 1;
			}
			for (int face = 0; face < 6; face++) {
				if (this.alpha.solidAt(d[o + VoxelCube.UV + face * 2], d[o + VoxelCube.UV + face * 2 + 1])) {
					return layerIndex > 0 ? 3 : 2;
				}
			}
			return 0;
		}

		private void cube(final ModelPart.Cube box, final VoxelCube voxels, final Matrix4f m, final int layerIndex) {
			final CubeCloud c = this.cloud;
			if (c == null) {
				this.count += voxels.count;
				if (voxels.core != null) {
					this.cores++;
				}
				return;
			}
			if (this.firstFill) {
				// which of the cloud's cubes (and which core) this box of the model is, for a cloud built again later (backTogether)
				while (c.boxes.size() <= layerIndex) {
					c.boxes.add(new java.util.IdentityHashMap<>());
				}
				c.boxes.get(layerIndex).put(box, new int[] {this.count, Math.min(voxels.count, c.n - this.count),
					voxels.core != null && this.coreIndex < c.coreN ? this.coreIndex : -1});
			}
			// The box's turn: the pose's axes, straightened out. Its stretch: how long each axis is.
			this.ax.set(m.m00(), m.m01(), m.m02());
			this.ay.set(m.m10(), m.m11(), m.m12());
			this.az.set(m.m20(), m.m21(), m.m22());
			final float lx = this.ax.length() / 16.0F;
			final float ly = this.ay.length() / 16.0F;
			final float lz = this.az.length() / 16.0F;
			this.axes.set(this.ax.normalize(), this.ay.normalize(), this.az.normalize());
			this.axes.getNormalizedRotation(this.turn);

			final float[] d = voxels.data;
			for (int v = 0; v < voxels.count && this.count < c.n; v++) {
				final int o = v * VoxelCube.STRIDE;
				final int i = this.count++;
				final float cx = d[o] / 16.0F;
				final float cy = d[o + 1] / 16.0F;
				final float cz = d[o + 2] / 16.0F;
				c.targetPos[i * 3] = m.m00() * cx + m.m10() * cy + m.m20() * cz + m.m30();
				c.targetPos[i * 3 + 1] = m.m01() * cx + m.m11() * cy + m.m21() * cz + m.m31();
				c.targetPos[i * 3 + 2] = m.m02() * cx + m.m12() * cy + m.m22() * cz + m.m32();
				c.targetRot[i * 4] = this.turn.x;
				c.targetRot[i * 4 + 1] = this.turn.y;
				c.targetRot[i * 4 + 2] = this.turn.z;
				c.targetRot[i * 4 + 3] = this.turn.w;
				c.targetSize[i * 3] = d[o + VoxelCube.HALF] * lx * this.spread;
				c.targetSize[i * 3 + 1] = d[o + VoxelCube.HALF + 1] * ly * this.spread;
				c.targetSize[i * 3 + 2] = d[o + VoxelCube.HALF + 2] * lz * this.spread;
				if (this.firstFill) {
					System.arraycopy(d, o + VoxelCube.UV, c.uv, i * 12, 12);
					c.layerOf[i] = layerIndex;
					c.phase[i] = d[o + VoxelCube.PHASE];
					c.priority[i] = (byte) priority(d, o, layerIndex, voxels.core != null);
					if (layerIndex == 0 && voxels.core == null) {
						// the skin's outer layer goes off with the decoy whole (else it would cover the gaps the inner one leaves)
						c.splitAt[i] *= 0.5F;
					}
				}
			}
			final float[] core = voxels.core;
			if (core != null && this.coreIndex < c.coreN) {
				final int k = this.coreIndex++;
				final float cx = core[0] / 16.0F;
				final float cy = core[1] / 16.0F;
				final float cz = core[2] / 16.0F;
				final int b = k * 12;
				c.coreBox[b] = m.m00() * cx + m.m10() * cy + m.m20() * cz + m.m30();
				c.coreBox[b + 1] = m.m01() * cx + m.m11() * cy + m.m21() * cz + m.m31();
				c.coreBox[b + 2] = m.m02() * cx + m.m12() * cy + m.m22() * cz + m.m32();
				c.coreBox[b + 3] = this.ax.x * core[3] * lx;
				c.coreBox[b + 4] = this.ax.y * core[3] * lx;
				c.coreBox[b + 5] = this.ax.z * core[3] * lx;
				c.coreBox[b + 6] = this.ay.x * core[4] * ly;
				c.coreBox[b + 7] = this.ay.y * core[4] * ly;
				c.coreBox[b + 8] = this.ay.z * core[4] * ly;
				c.coreBox[b + 9] = this.az.x * core[5] * lz;
				c.coreBox[b + 10] = this.az.y * core[5] * lz;
				c.coreBox[b + 11] = this.az.z * core[5] * lz;
				if (this.firstFill) {
					c.coreUv[k * 2] = core[6];
					c.coreUv[k * 2 + 1] = core[7];
					c.coreLayer[k] = layerIndex;
				}
			}
		}
	}

	// ------------------------------------------------------------------ every frame

	/**
	 * Moves the cloud on by {@code dt} seconds. {@code moveX/Y/Z} is how far the player moved since
	 * last time (world blocks): loose cubes lying around get moved back by it, so they stay put in the world.
	 */
	/** For the tests: how long the clouds have taken to move on (nanoseconds, all together), and how many times. */
	public static long statNanos;
	public static long statCalls;

	public void update(final PlayerFrame frame, final float dt, final float moveX, final float moveY, final float moveZ) {
		final long started = System.nanoTime();
		try {
			this.updateTimed(frame, dt, moveX, moveY, moveZ);
		} finally {
			statNanos += System.nanoTime() - started;
			statCalls++;
		}
	}

	private void updateTimed(final PlayerFrame frame, final float dt, final float moveX, final float moveY, final float moveZ) {
		this.time += dt;
		this.wild = frame.wild;
		this.shellHeat = com.jaymospowers.client.power.nanite.look.LavaShellLook.heat(frame.entityId);
		this.coreFlare = Math.max(this.coreFlare, 0.8F * this.shellHeat);
		if (this.dying && !frame.dying) {
			this.finished = true; // came back to life (respawned with the same id): drop the old cubes
			return;
		}
		final NanoForm wanted = frame.nano.form().bodyShaped() ? NanoForm.HUMAN : frame.nano.form();
		final BlockState wantedBlock = wanted == NanoForm.BLOCK ? frame.nano.block() : null;
		if (!this.started) {
			this.started = true;
			if (frame.decoySeconds >= 0.0F && frame.decoySeconds < DECOY_FILL) {
				this.coreShow = 0.0F; // a decoy setting off: only half its cubes yet, and no dark insides between them
			}
			if (wanted == NanoForm.HUMAN) {
				// made for a hit or a death: start exactly as the body looks, nothing moving
				this.form = NanoForm.HUMAN;
				Arrays.fill(this.releaseAt, this.time - 10.0F);
				Arrays.fill(this.switchAt, this.time);
				this.latestRelease = this.time - 10.0F;
			} else {
				this.retarget(frame, wanted, wantedBlock, true);
			}
		} else if (!this.dying && (wanted != this.form || (wanted == NanoForm.BLOCK && wantedBlock != this.block)
			|| (wanted == NanoForm.MOB && !java.util.Objects.equals(frame.nano.mob().orElse(null), this.copy))
			|| (wanted == NanoForm.SAY && this.live instanceof SayShape say && !say.text.equals(frame.nano.text()))
			|| (wanted == NanoForm.GLIDER && Looks.Part.WINGS.in(frame.looks) != this.wings))) {
			this.retarget(frame, wanted, wantedBlock, false);
		}

		if (frame.absorbStarting) {
			this.absorb(frame.absorbFrom());
		}
		if (frame.dying && !this.dying) {
			this.die();
		} else if (!this.dying) {
			if (frame.newHit != null && this.form != NanoForm.MOB) {
				// (a mob copy shows a hit the way the mob would, with its own red flash: no cubes fly off it)
				this.hit(frame.newHit);
			}
			if (frame.newSplat != null) {
				this.splat(frame.newSplat);
			}
			if (frame.newPart != null) {
				this.part(frame, frame.newPart);
			}
			if (frame.newSlam != null) {
				if (frame.newSlam.soft()) {
					this.softSplash(frame, frame.newSlam);
				} else {
					this.slam(frame, frame.newSlam);
				}
			}
		}

		if (!this.dying) {
			if (this.form == NanoForm.HUMAN) {
				if (new Walk(frame, null, false).count != this.n) {
					this.finished = true; // armor changed mid-change: just switch back to the normal body
					return;
				}
				new Walk(frame, this, false);
			} else {
				this.placeTargets(frame);
			}
		}
		// the decoy: see-through while it's out (half the cubes away); a decoy fills in from half its cubes as it sets off;
		// the cubes coming back from it
		if (frame.newBack != null && !this.dying) {
			this.comeBack(frame, frame.newBack);
		}
		final boolean wantThin = this.form == NanoForm.HUMAN && !this.dying
			&& (this.time < this.refillAt || frame.thinned && this.time > this.refillAt + 1.0F);
		this.thin = wantThin ? Math.min(1.0F, this.thin + dt / THIN_TIME) : Math.max(0.0F, this.thin - dt / THIN_TIME);
		if (!this.refilled && this.time >= this.refillAt) {
			// the cubes are back: the body lights up as they settle in
			this.refilled = true;
			this.coreFlare = Math.max(this.coreFlare, 0.9F);
			for (int i = 0; i < this.n; i++) {
				if (this.splitAt[i] < 0.5F) {
					this.heat[i] = Math.max(this.heat[i], 0.7F);
				}
			}
		}
		this.hideBelow = 0.5F * smooth(this.thin);
		this.hideAbove = frame.decoySeconds >= 0.0F ? 0.5F + 0.5F * smooth(frame.decoySeconds / DECOY_FILL) : 1.0F;

		this.shrink = this.dying ? 1.0F - smooth((frame.deathTime - 10.0F) / 9.5F) : 1.0F;
		// dying: the cubes dim as the nanites power down
		this.dim = this.dying ? 1.0F - 0.45F * smooth(frame.deathTime / 12.0F) : 1.0F;

		// meeting the world: a step up pours the body up it, walking off an edge the legs reach down to the ground below,
		// and bars and fences are streamed through (only through their gaps)
		final boolean ownShape = this.form == NanoForm.HUMAN && !this.dying;
		if (ownShape && frame.newStep != null) {
			this.pour(frame, frame.newStep);
		}
		this.gaps = ownShape || this.form == NanoForm.SWARM && !this.dying ? frame.gaps : null;
		if (ownShape && this.gaps != null) {
			this.startFlow(FLOW_ACROSS);
			this.worldUntil = Math.max(this.worldUntil, this.time + 0.1F);
		}
		if (ownShape) {
			this.reachDown(frame);
		}

		this.step(dt, frame.floorY, moveX, moveY, moveZ, frame.worldX, frame.worldY, frame.worldZ);
		if (this.time < this.worldUntil) {
			// (not finished while it's still flowing)
			this.latestRelease = Math.max(this.latestRelease, this.worldUntil);
		}
		this.stepLight(frame, dt, moveX, moveY, moveZ);

		// the chameleon: blending in runs up from the feet; coming back runs down from the head
		final boolean wantBlend = frame.blending && com.jaymospowers.power.nanite.form.ChameleonRules.blendsIn(this.form) && !this.dying;
		this.blend = wantBlend ? Math.min(1.0F, this.blend + dt / BLEND_IN) : Math.max(0.0F, this.blend - dt / BLEND_OUT);
		boolean any = false;
		for (int i = 0; i < this.n; i++) {
			final float height = Mth.clamp(this.pos[i * 3 + 1] / 1.9F, 0.0F, 1.0F);
			this.blended[i] = this.blend > 0.0F && height < this.blend * 1.2F - 0.1F;
			any |= this.blended[i];
		}
		this.anyBlended = any;

		if (this.form == NanoForm.HUMAN && !this.dying && !this.anyFormColors && this.blend <= 0.0F && !wantBlend
			&& this.thin <= 0.0F && !wantThin && this.hideAbove >= 1.0F
			&& this.time > this.latestRelease + LOCK_START + LOCK_LENGTH + 0.02F) {
			this.finished = true;
		}
	}

	/**
	 * A step up: the body pours up it. Every cube stays where it was in the world as the player rises, then flows up after
	 * the body: the head and body first, then the legs, the front foot before the back one. Nothing passes through the
	 * step, so the legs stream up its face and over its edge. Walking off an edge instead, the legs reach down to the
	 * ground below as the body drops (see {@link #reachDown}).
	 */
	private void pour(final PlayerFrame frame, final com.jaymospowers.client.power.nanite.world.FlowEvents.Step step) {
		if (step.rise() <= 0.0F) {
			this.droppedAt = this.time;
			this.startFlow(DROP_RATE);
			return;
		}
		float fx = step.dirX();
		float fz = step.dirZ();
		final float flat = (float) Math.sqrt(fx * fx + fz * fz);
		if (flat < 1.0E-4F) {
			final float yaw = frame.bodyYaw * Mth.DEG_TO_RAD;
			fx = -Mth.sin(yaw);
			fz = Mth.cos(yaw);
		} else {
			fx /= flat;
			fz /= flat;
		}
		float lo = Float.MAX_VALUE;
		float hi = -Float.MAX_VALUE;
		for (int i = 0; i < this.n; i++) {
			final float along = this.targetPos[i * 3] * fx + this.targetPos[i * 3 + 2] * fz;
			lo = Math.min(lo, along);
			hi = Math.max(hi, along);
		}
		final float span = Math.max(0.05F, hi - lo);
		this.keepWorldUntil = this.time + 0.3F;
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			if (this.releaseAt[i] > this.time) {
				continue; // knocked loose by a hit just now (or still on its way in): let it come back the way it was going
			}
			final float front = (this.targetPos[p] * fx + this.targetPos[p + 2] * fz - lo) / span;
			final float height = Mth.clamp(this.targetPos[p + 1] / 1.9F, 0.0F, 1.0F);
			// the head, body and arms rise with you; the legs stream up after them, the feet last (the front foot before
			// the back one)
			final float leg = Math.min(1.0F, height / LEG_TOP);
			this.flowRate[i] = UPPER_RATE - (UPPER_RATE - FEET_RATE) * (1.0F - leg) + FRONT_RATE * front * (1.0F - leg);
			this.beginFlow(i);
		}
		this.worldUntil = Math.max(this.worldUntil, this.time + 0.3F);
	}

	/** Every cube that isn't flowing yet starts to, at this pace up and down (those already flowing keep theirs). */
	private void startFlow(final float rate) {
		for (int i = 0; i < this.n; i++) {
			if (!this.flow[i] && this.releaseAt[i] <= this.time) {
				this.flowRate[i] = rate;
				this.beginFlow(i);
			}
		}
	}

	private void beginFlow(final int i) {
		if (this.flow[i]) {
			return;
		}
		final int p = i * 3;
		this.flow[i] = true;
		this.falls[i] = false;
		this.held[i] = false;
		for (int a = 0; a < 3; a++) {
			// it starts right where it is (so its spot moving this frame isn't a jump to flow to as well)
			this.off[p + a] = this.pos[p + a] - this.targetPos[p + a];
			this.lastTarget[p + a] = this.targetPos[p + a];
			this.vel[p + a] = 0.0F;
		}
	}

	private void endFlow(final int i) {
		final int p = i * 3;
		this.flow[i] = false;
		for (int a = 0; a < 3; a++) {
			this.off[p + a] = 0.0F;
			this.vel[p + a] = 0.0F;
		}
	}

	/**
	 * Pouring up a step: how fast the cubes catch up with the body, up and down (per second): the head, body and arms, the
	 * feet, and how much sooner the front of the legs is; and the top of the legs (a share of the body's height).
	 */
	private static final float UPPER_RATE = 30.0F;
	private static final float FEET_RATE = 9.0F;
	private static final float FRONT_RATE = 10.0F;
	private static final float LEG_TOP = 0.4F;
	/** Walking off an edge: how fast the cubes follow the feet reaching down (up and down, per second). */
	private static final float DROP_RATE = 26.0F;
	/** The farthest the feet reach down to the ground below (blocks), and how high up the legs the reach goes (a share of the height). */
	private static final float MAX_REACH = 0.5F;
	private static final float REACH_TOP = 0.3F;

	/**
	 * Walked off an edge: as the body drops, the feet reach down to the ground below (half a block at most), so they touch
	 * down first and the body pours down onto them. A real fall lets them go again after half a second.
	 */
	private void reachDown(final PlayerFrame frame) {
		final float since = this.time - this.droppedAt;
		if (since > 0.85F) {
			this.reach = 0.0F;
			return;
		}
		double gap = 0.0;
		while (gap < MAX_REACH && !com.jaymospowers.client.power.nanite.world.NaniteWorld.blocks(frame.worldX, frame.worldY - gap - 1.0 / 32.0, frame.worldZ, false)) {
			gap += 1.0 / 16.0;
		}
		this.reach = (float) Math.min(gap, MAX_REACH) * smooth(since / 0.12F) * (1.0F - smooth((since - 0.5F) / 0.3F));
		if (this.reach < 0.01F) {
			return;
		}
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			final float height = this.targetPos[p + 1] / 1.9F;
			if (height < REACH_TOP) {
				this.targetPos[p + 1] -= this.reach * (1.0F - Math.max(0.0F, height) / REACH_TOP);
			}
		}
	}

	/** A hit knocks cubes off the side facing whatever hit you; they fall, bounce, then fly back into place. */
	private void hit(final PlayerFrame.Hit hit) {
		float midX = 0.0F;
		float midZ = 0.0F;
		int counted = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.visible(i)) {
				midX += this.pos[i * 3];
				midZ += this.pos[i * 3 + 2];
				counted++;
			}
		}
		if (counted == 0) {
			return;
		}
		midX /= counted;
		midZ /= counted;
		for (int i = 0; i < this.n; i++) {
			if (!this.visible(i) || (this.falls[i] && this.time < this.releaseAt[i])) {
				continue; // invisible, or already knocked off
			}
			final int p = i * 3;
			float ox = this.pos[p] - midX;
			float oz = this.pos[p + 2] - midZ;
			final float length = (float) Math.sqrt(ox * ox + oz * oz);
			if (length > 1.0E-3F) {
				ox /= length;
				oz /= length;
			} else {
				ox = hit.dirX();
				oz = hit.dirZ();
			}
			// (a chip off the side it came from, not half the body)
			final float chance = hit.hasDir()
				? Mth.clamp(((ox * hit.dirX() + oz * hit.dirZ()) - 0.2F) * 0.3F, 0.0F, 0.22F)
				: 0.045F;
			if (this.random.nextDouble() >= chance) {
				continue;
			}
			this.falls[i] = true;
			this.held[i] = false;
			this.fallGravity[i] = GRAVITY;
			this.fallDrag[i] = AIR_DRAG;
			// (knocked loose, not blown away: they land close by and are back before you've gone far)
			this.releaseAt[i] = this.time + 0.45F + (float) this.random.nextDouble() * 0.3F;
			this.latestRelease = Math.max(this.latestRelease, this.releaseAt[i]);
			final float out = 0.9F + (float) this.random.nextDouble() * 1.1F;
			this.vel[p] = ox * out + hit.dirX() * 0.6F + this.jitter(0.4F);
			this.vel[p + 1] = 0.9F + (float) this.random.nextDouble() * 1.2F;
			this.vel[p + 2] = oz * out + hit.dirZ() * 0.6F + this.jitter(0.4F);
			this.randomSpin(i, 14.0F);
			this.heat[i] = 0.45F;
		}
		// the glow underneath shows through the hole, and sparks fly off where it landed
		this.coreFlare = Math.max(this.coreFlare, 1.0F);
		final float dx = hit.hasDir() ? hit.dirX() : 0.0F;
		final float dz = hit.hasDir() ? hit.dirZ() : 0.0F;
		final float hx = midX + dx * 0.28F;
		final float hz = midZ + dz * 0.28F;
		final float hy = 1.15F;
		for (int k = 0; k < 12; k++) {
			final float speed = 2.5F + (float) this.random.nextDouble() * 4.0F;
			this.sparks.add(hx, hy + this.jitter(0.3F), hz,
				dx * speed + this.jitter(2.5F), 0.5F + this.jitter(2.0F), dz * speed + this.jitter(2.5F), 0.2F + (float) this.random.nextDouble() * 0.2F);
		}
	}

	/**
	 * An arrow slipping through: the cubes along its way get out of its way to the rim of a round hole right through you,
	 * the arrow flies through it, and a moment later they flow back and close it (a glint or two where it went in and
	 * came out).
	 */
	private void part(final PlayerFrame frame, final PlayerFrame.Part part) {
		final float k = Math.max(0.05F, frame.scale);
		// its line, in the body's own space (from the feet, at normal size)
		final float ax = (float) ((part.x() - frame.worldX) / k);
		final float ay = (float) ((part.y() - frame.worldY) / k);
		final float az = (float) ((part.z() - frame.worldZ) / k);
		final float length = (float) Math.sqrt(part.dirX() * part.dirX() + part.dirY() * part.dirY() + part.dirZ() * part.dirZ());
		if (length < 1.0E-4F) {
			return;
		}
		final float dx = part.dirX() / length;
		final float dy = part.dirY() / length;
		final float dz = part.dirZ() / length;
		final float reach = 0.17F; // how far from its line the cubes give way (a hole about as wide as a hand: the rest of you stays put)
		final float drag = 14.0F; // (stopping at the hole's rim in a couple of ticks)
		float farthest = 0.0F;
		for (int i = 0; i < this.n; i++) {
			if (!this.visible(i) || (this.falls[i] && this.time < this.releaseAt[i])) {
				continue;
			}
			final int p = i * 3;
			final float rx = this.pos[p] - ax;
			final float ry = this.pos[p + 1] - ay;
			final float rz = this.pos[p + 2] - az;
			final float along = rx * dx + ry * dy + rz * dz;
			if (along < -0.2F) {
				continue; // (behind where it went in)
			}
			float ox = rx - along * dx;
			float oy = ry - along * dy;
			float oz = rz - along * dz;
			final float off = (float) Math.sqrt(ox * ox + oy * oy + oz * oz);
			if (off > reach) {
				continue;
			}
			if (off > 1.0E-3F) {
				ox /= off;
				oy /= off;
				oz /= off;
			} else {
				// right on its line: any way out at all, square to it
				ox = -dz;
				oy = 0.0F;
				oz = dx;
			}
			farthest = Math.max(farthest, along);
			this.falls[i] = true;
			this.held[i] = false;
			this.fallGravity[i] = 0.0F;
			this.fallDrag[i] = drag;
			// each goes just past the rim (the ones nearest its line farthest, and fastest), waits there while it goes
			// through, and flows back a moment later
			final float out = (reach + 0.06F - off) * drag;
			this.releaseAt[i] = this.time + 0.3F + 0.03F * along + (float) this.random.nextDouble() * 0.08F;
			this.latestRelease = Math.max(this.latestRelease, this.releaseAt[i]);
			this.vel[p] = ox * out + dx * 0.4F + this.jitter(0.1F);
			this.vel[p + 1] = oy * out + dy * 0.4F + this.jitter(0.1F);
			this.vel[p + 2] = oz * out + dz * 0.4F + this.jitter(0.1F);
			this.randomSpin(i, 4.0F);
		}
		// the dark insides its way goes through open up too, so the hole is a hole: you see right through it
		for (int core = 0; core < this.coreN; core++) {
			final int b = core * 12;
			final float rx = this.coreBox[b] - ax;
			final float ry = this.coreBox[b + 1] - ay;
			final float rz = this.coreBox[b + 2] - az;
			final float along = rx * dx + ry * dy + rz * dz;
			final float ox = rx - along * dx;
			final float oy = ry - along * dy;
			final float oz = rz - along * dz;
			// (how far out the core reaches: its longest half-axis)
			float half = 0.0F;
			for (int j = 0; j < 3; j++) {
				half = Math.max(half, (float) Math.sqrt(this.coreBox[b + 3 + j * 3] * this.coreBox[b + 3 + j * 3]
					+ this.coreBox[b + 4 + j * 3] * this.coreBox[b + 4 + j * 3] + this.coreBox[b + 5 + j * 3] * this.coreBox[b + 5 + j * 3]));
			}
			if (along > -0.2F - half && (float) Math.sqrt(ox * ox + oy * oy + oz * oz) < half + reach) {
				this.coreOpenUntil[core] = this.time + 0.42F;
			}
		}
		// a glint where it went in, and a few cubes' worth of sparkle out the far side
		for (int s = 0; s < 6; s++) {
			final float at = s < 3 ? 0.0F : farthest;
			final float speed = 1.0F + (float) this.random.nextDouble() * 1.5F;
			this.sparks.add(ax + dx * at, ay + dy * at, az + dz * at, dx * speed + this.jitter(1.2F), dy * speed + this.jitter(1.2F),
				dz * speed + this.jitter(1.2F), 0.12F + (float) this.random.nextDouble() * 0.1F);
		}
	}

	/**
	 * Gliding into a wall: the body splats flat against it. Cubes burst out along the wall
	 * in every direction (and a little back off it), hang in the air like a puff, then fly back
	 * together. The faster the crash, the more cubes come loose and the farther they go.
	 */
	private void splat(final PlayerFrame.Splat splat) {
		final float strength = Mth.clamp(splat.speed() / 12.0F, 0.3F, 2.2F);
		// some cubes always stay put, so there's still a "you" to fly back to
		final float share = Mth.clamp((splat.speed() - 3.0F) / 13.0F, 0.15F, 0.8F);
		final float dirX = splat.dirX();
		final float dirZ = splat.dirZ();
		for (int i = 0; i < this.n; i++) {
			if (!this.visible(i) || (this.falls[i] && this.time < this.releaseAt[i]) || this.random.nextDouble() >= share) {
				continue;
			}
			final int p = i * 3;
			this.falls[i] = true;
			this.held[i] = false;
			this.fallGravity[i] = GRAVITY * 0.3F;
			this.fallDrag[i] = 1.8F;
			this.releaseAt[i] = this.time + 0.7F + 0.45F * strength + (float) this.random.nextDouble() * 0.35F;
			this.latestRelease = Math.max(this.latestRelease, this.releaseAt[i]);
			// out along the wall (sideways and up/down), at a random angle
			final double angle = this.random.nextDouble() * Math.PI * 2.0;
			final float spread = (0.35F + 0.65F * (float) this.random.nextDouble()) * strength * 6.5F;
			final float side = (float) Math.cos(angle) * spread;
			final float up = (float) Math.sin(angle) * spread * 0.85F + 0.6F;
			final float back = (0.2F + 0.8F * (float) this.random.nextDouble()) * strength * 3.0F;
			this.vel[p] = -dirZ * side - dirX * back;
			this.vel[p + 1] = up;
			this.vel[p + 2] = dirX * side - dirZ * back;
			// (a few glint as they burst; the rest are just the body's cubes, flying)
			this.heat[i] = this.random.nextDouble() < 0.3 ? 0.55F : 0.15F;
			// never into the wall (it isn't solid to loose cubes)
			final float into = this.vel[p] * dirX + this.vel[p + 2] * dirZ;
			if (into > 0.0F) {
				this.vel[p] -= dirX * into;
				this.vel[p + 2] -= dirZ * into;
			}
			this.randomSpin(i, 16.0F);
		}
		// a shockwave of light spreads across the wall, and sparks spray out along it
		float cx = 0.0F;
		float cy = 0.0F;
		float cz = 0.0F;
		int counted = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.size[i * 3] > 1.0E-3F) {
				cx += this.pos[i * 3];
				cy += this.pos[i * 3 + 1];
				cz += this.pos[i * 3 + 2];
				counted++;
			}
		}
		if (counted > 0) {
			cx /= counted;
			cy /= counted;
			cz /= counted;
		}
		cx += dirX * 0.25F;
		cz += dirZ * 0.25F;
		this.coreFlare = Math.max(this.coreFlare, 0.6F);
		final int count = 6 + Math.round(14.0F * strength / 2.2F);
		for (int k = 0; k < count; k++) {
			final double angle = this.random.nextDouble() * Math.PI * 2.0;
			final float speed = (3.0F + (float) this.random.nextDouble() * 6.0F) * (0.6F + 0.5F * strength);
			final float side = (float) Math.cos(angle) * speed;
			final float up = (float) Math.sin(angle) * speed;
			final float back = 0.5F + (float) this.random.nextDouble() * 2.0F;
			this.sparks.add(cx, cy, cz, -dirZ * side - dirX * back, up, dirX * side - dirZ * back,
				0.25F + (float) this.random.nextDouble() * 0.35F);
		}
	}

	/**
	 * A superhero landing: the legs burst out across the ground in every direction as a shockwave (with a few cubes
	 * from higher up), skid and tumble to a stop, then stream back to the kneeling body. A ring of light runs out along
	 * the ground as far as the shockwave reached, with a spray of sparks.
	 */
	private void slam(final PlayerFrame frame, final PlayerFrame.Slam slam) {
		final float power = slam.power();
		// the body may still be drawn a little above the ground this frame (it's catching up with the landing):
		// the burst and the ring go where the ground really is
		final float ground = frame.floorY > NO_FLOOR ? Math.min(0.0F, frame.floorY) : 0.0F;
		float midX = 0.0F;
		float midZ = 0.0F;
		int counted = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.visible(i)) {
				midX += this.pos[i * 3];
				midZ += this.pos[i * 3 + 2];
				counted++;
			}
		}
		if (counted > 0) {
			midX /= counted;
			midZ /= counted;
		}
		for (int i = 0; i < this.n; i++) {
			if (!this.visible(i) || (this.falls[i] && this.time < this.releaseAt[i])) {
				continue;
			}
			final int p = i * 3;
			final boolean leg = this.pos[p + 1] < 0.78F;
			if (!leg && (this.pos[p + 1] > 1.15F || this.random.nextDouble() > 0.04 + 0.04 * power)) {
				continue;
			}
			this.falls[i] = true;
			this.held[i] = false;
			this.fallGravity[i] = GRAVITY;
			this.fallDrag[i] = 1.3F;
			// out and straight back, so the kneeling pose is whole again for its moment
			this.releaseAt[i] = this.time + 0.2F + 0.1F * power + (float) this.random.nextDouble() * 0.12F;
			this.latestRelease = Math.max(this.latestRelease, this.releaseAt[i]);
			// out across the ground, mostly away from the middle of the body, at a slant
			final float ox = this.pos[p] - midX;
			final float oz = this.pos[p + 2] - midZ;
			double angle = ox * ox + oz * oz > 4.0E-4F ? Math.atan2(oz, ox) : this.random.nextDouble() * Math.PI * 2.0;
			angle += (this.random.nextDouble() - 0.5) * 1.8;
			final float speed = (4.0F + 6.5F * power) * (0.45F + 0.8F * (float) this.random.nextDouble());
			this.vel[p] = (float) Math.cos(angle) * speed;
			this.vel[p + 1] = 0.3F + (float) this.random.nextDouble() * (0.9F + 1.0F * power);
			this.vel[p + 2] = (float) Math.sin(angle) * speed;
			this.pos[p + 1] += ground;
			this.randomSpin(i, 18.0F);
			this.heat[i] = this.random.nextDouble() < 0.3 ? 0.6F : 0.2F;
		}
		final float ringY = (frame.floorY > NO_FLOOR ? frame.floorY : 0.0F) + 0.05F;
		// the shockwave: a ring of nanites racing out across the ground as far as it reached
		this.groundRing(midX, ringY - 0.05F, midZ, slam.radius(), 110 + Math.round(170.0F * power));
		final int count = 24 + Math.round(36.0F * power);
		for (int k = 0; k < count; k++) {
			final double angle = this.random.nextDouble() * Math.PI * 2.0;
			final float speed = (4.0F + (float) this.random.nextDouble() * 6.0F) * (0.7F + 0.6F * power);
			this.sparks.add(midX, ringY + 0.1F, midZ, (float) Math.cos(angle) * speed, 0.3F + (float) this.random.nextDouble() * 2.0F,
				(float) Math.sin(angle) * speed, 0.25F + (float) this.random.nextDouble() * 0.35F);
		}
		this.coreFlare = Math.max(this.coreFlare, 1.3F);
	}

	/**
	 * A soft landing (the cushion): a few of the lowest cubes splash out around the feet, low and quick, and are back in
	 * a moment; a small ring of light runs out along the ground. The body itself keeps its shape (it only gives at the
	 * knees, see LandingLook), so nothing gets in the way of walking or running on.
	 */
	private void softSplash(final PlayerFrame frame, final PlayerFrame.Slam soft) {
		final float power = soft.power();
		final float ground = frame.floorY > NO_FLOOR ? Math.min(0.0F, frame.floorY) : 0.0F;
		float midX = 0.0F;
		float midZ = 0.0F;
		int counted = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.visible(i)) {
				midX += this.pos[i * 3];
				midZ += this.pos[i * 3 + 2];
				counted++;
			}
		}
		if (counted > 0) {
			midX /= counted;
			midZ /= counted;
		}
		for (int i = 0; i < this.n; i++) {
			if (!this.visible(i) || (this.falls[i] && this.time < this.releaseAt[i])) {
				continue;
			}
			final int p = i * 3;
			// the feet and a little above them: only some of those
			if (this.pos[p + 1] > 0.22F + 0.12F * power || this.random.nextDouble() > 0.3 + 0.25 * power) {
				continue;
			}
			this.falls[i] = true;
			this.held[i] = false;
			this.fallGravity[i] = GRAVITY;
			this.fallDrag[i] = 2.2F;
			this.releaseAt[i] = this.time + 0.1F + 0.06F * power + (float) this.random.nextDouble() * 0.08F;
			this.latestRelease = Math.max(this.latestRelease, this.releaseAt[i]);
			final float ox = this.pos[p] - midX;
			final float oz = this.pos[p + 2] - midZ;
			double angle = ox * ox + oz * oz > 4.0E-4F ? Math.atan2(oz, ox) : this.random.nextDouble() * Math.PI * 2.0;
			angle += (this.random.nextDouble() - 0.5) * 1.4;
			final float speed = (1.4F + 2.2F * power) * (0.5F + 0.7F * (float) this.random.nextDouble());
			this.vel[p] = (float) Math.cos(angle) * speed;
			this.vel[p + 1] = 0.2F + (float) this.random.nextDouble() * (0.5F + 0.6F * power);
			this.vel[p + 2] = (float) Math.sin(angle) * speed;
			this.pos[p + 1] += ground;
			this.randomSpin(i, 10.0F);
			this.heat[i] = Math.max(this.heat[i], 0.35F);
		}
		final float ringY = (frame.floorY > NO_FLOOR ? frame.floorY : 0.0F) + 0.04F;
		this.groundRing(midX, ringY - 0.04F, midZ, Math.max(0.6F, soft.radius()), 26 + Math.round(40.0F * power));
		final int count = 4 + Math.round(8.0F * power);
		for (int k = 0; k < count; k++) {
			final double angle = this.random.nextDouble() * Math.PI * 2.0;
			final float speed = 2.0F + (float) this.random.nextDouble() * 2.5F;
			this.sparks.add(midX, ringY + 0.05F, midZ, (float) Math.cos(angle) * speed, 0.2F + (float) this.random.nextDouble() * 0.8F,
				(float) Math.sin(angle) * speed, 0.15F + (float) this.random.nextDouble() * 0.15F);
		}
		this.coreFlare = Math.max(this.coreFlare, 0.35F + 0.3F * power);
	}

	/**
	 * Nanites just absorbed: every cube starts in the right hand and streams out to its place,
	 * nearest first (arm, then body and head, legs last).
	 */
	private void absorb(final float[] hand) {
		this.latestRelease = this.time;
		float farthest = 1.0E-3F;
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			final float dx = this.targetPos[p] - hand[0];
			final float dy = this.targetPos[p + 1] - hand[1];
			final float dz = this.targetPos[p + 2] - hand[2];
			farthest = Math.max(farthest, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
		}
		float midX = 0.0F;
		float midZ = 0.0F;
		for (int i = 0; i < this.n; i++) {
			midX += this.targetPos[i * 3];
			midZ += this.targetPos[i * 3 + 2];
		}
		midX /= this.n;
		midZ /= this.n;
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			final float dx = this.targetPos[p] - hand[0];
			final float dy = this.targetPos[p + 1] - hand[1];
			final float dz = this.targetPos[p + 2] - hand[2];
			final float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			this.pos[p] = hand[0] + this.jitter(0.05F);
			this.pos[p + 1] = hand[1] + this.jitter(0.05F);
			this.pos[p + 2] = hand[2] + this.jitter(0.05F);
			// each cube flies to a spot just outside the body near its place (so the swarm wraps
			// around you, outside the skin where you can see it), circling a little, then sinks in
			float ox = this.targetPos[p] - midX;
			float oz = this.targetPos[p + 2] - midZ;
			final float out = (float) Math.sqrt(ox * ox + oz * oz) + 1.0E-3F;
			ox /= out;
			oz /= out;
			final float away = 0.6F + (float) this.random.nextDouble() * 0.5F;
			final float aimX = this.targetPos[p] + ox * away;
			final float aimY = this.targetPos[p + 1] + 0.1F + this.jitter(0.3F);
			final float aimZ = this.targetPos[p + 2] + oz * away;
			final float flight = 0.3F + (float) this.random.nextDouble() * 0.12F;
			// distance covered in that time while the air slows it (see the burst drag in step)
			final float reach = (1.0F - (float) Math.exp(-2.5F * flight)) / 2.5F;
			final float swirl = 1.2F + (float) this.random.nextDouble() * 1.2F;
			this.vel[p] = (aimX - this.pos[p]) / reach - oz * swirl;
			this.vel[p + 1] = (aimY - this.pos[p + 1]) / reach;
			this.vel[p + 2] = (aimZ - this.pos[p + 2]) / reach + ox * swirl;
			this.size[p] = 0.0F;
			this.size[p + 1] = 0.0F;
			this.size[p + 2] = 0.0F;
			this.falls[i] = false;
			this.held[i] = true;
			this.launchAt[i] = this.time + 0.05F + 0.45F * distance / farthest + (float) this.random.nextDouble() * 0.06F;
			this.releaseAt[i] = this.launchAt[i] + flight;
			// nanite-colored while flying, turning into your skin colors as they settle
			final int color = this.litColor();
			Arrays.fill(this.formColor, i * 6, i * 6 + 6, color);
			this.usesFormColor[i] = true;
			this.switchAt[i] = this.releaseAt[i] + 0.3F + (float) this.random.nextDouble() * 0.1F;
			this.latestRelease = Math.max(this.latestRelease, this.releaseAt[i]);
		}
		this.anyFormColors = true;
		this.coreShow = 0.0F;
		this.coreFrom = this.time + 1.1F;

		for (int k = 0; k < 14; k++) {
			this.sparks.add(hand[0], hand[1], hand[2], this.jitter(4.0F), this.jitter(3.0F) + 1.0F, this.jitter(4.0F),
				0.2F + (float) this.random.nextDouble() * 0.25F);
		}
	}

	/**
	 * A decoy came back: its cubes stream back to you through the world (see DecoyStream); you stay see-through until
	 * they land, then fill back in.
	 */
	private void comeBack(final PlayerFrame frame, final PlayerFrame.Back back) {
		final double dx = back.x() - frame.worldX;
		final double dy = back.y() - 1.0 - frame.worldY;
		final double dz = back.z() - frame.worldZ;
		this.refillAt = this.time + com.jaymospowers.client.power.nanite.look.DecoyStream.flight(Math.sqrt(dx * dx + dy * dy + dz * dz)) * 0.9F;
		this.refilled = false;
	}

	/** Death: every cube bursts out and falls apart (no real explosion), then shrinks away. */
	private void die() {
		this.dying = true;
		this.coreShow = 0.0F; // the dark insides only fill the body's gaps; with the body burst, they'd float in the air
		float midX = 0.0F;
		float midY = 0.0F;
		float midZ = 0.0F;
		for (int i = 0; i < this.n; i++) {
			midX += this.pos[i * 3];
			midY += this.pos[i * 3 + 1];
			midZ += this.pos[i * 3 + 2];
		}
		midX /= this.n;
		midY /= this.n;
		midZ /= this.n;
		this.heapX = midX;
		this.heapZ = midZ;
		this.restHeight = new float[this.n];
		for (int i = 0; i < this.n; i++) {
			// most cubes end up low in the pile, a few near its top
			final float r = (float) this.random.nextDouble();
			this.restHeight[i] = r * r;
		}
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			float ox = this.pos[p] - midX;
			float oy = this.pos[p + 1] - midY;
			float oz = this.pos[p + 2] - midZ;
			final float length = (float) Math.sqrt(ox * ox + oy * oy + oz * oz) + 1.0E-4F;
			final float out = 0.5F + (float) this.random.nextDouble() * 1.4F;
			this.falls[i] = true;
			this.held[i] = false;
			this.fallGravity[i] = GRAVITY;
			this.fallDrag[i] = AIR_DRAG;
			this.releaseAt[i] = Float.MAX_VALUE;
			this.vel[p] = ox / length * out + this.jitter(0.5F);
			this.vel[p + 1] = oy / length * out * 0.5F + 0.6F + (float) this.random.nextDouble() * 1.8F;
			this.vel[p + 2] = oz / length * out + this.jitter(0.5F);
			this.randomSpin(i, 10.0F);
			this.heat[i] = 1.0F;
		}
		// one last flash as the nanites let go, then the light dies out
		this.diedAt = this.time;
		this.groundRing(midX, this.groundY, midZ, 1.6F, 90);
		for (int k = 0; k < 36; k++) {
			final double angle = this.random.nextDouble() * Math.PI * 2.0;
			final float speed = 2.0F + (float) this.random.nextDouble() * 5.0F;
			this.sparks.add(midX, midY, midZ, (float) Math.cos(angle) * speed, 1.0F + (float) this.random.nextDouble() * 3.0F,
				(float) Math.sin(angle) * speed, 0.3F + (float) this.random.nextDouble() * 0.4F);
		}
	}

	private boolean visible(final int i) {
		return this.size[i * 3] * this.shrink > 1.0E-3F && (this.priority[i] > 0 || this.usesFormColor[i]) && !this.splitOff(i);
	}

	/** Off with the decoy (or, on a decoy, not filled in yet)? */
	private boolean splitOff(final int i) {
		final float at = this.splitAt[i];
		return at < this.hideBelow || at >= this.hideAbove;
	}

	private float jitter(final float amount) {
		return ((float) this.random.nextDouble() * 2.0F - 1.0F) * amount;
	}

	private void randomSpin(final int i, final float most) {
		this.spin[i * 3] = this.jitter(most);
		this.spin[i * 3 + 1] = this.jitter(most);
		this.spin[i * 3 + 2] = this.jitter(most);
	}

	/** One line describing the cloud right now, for test logs. */
	public String describe() {
		float sx = 0, sy = 0, sz = 0, size = 0;
		int shown = 0;
		for (int i = 0; i < this.n; i++) {
			sx += this.pos[i * 3];
			sy += this.pos[i * 3 + 1];
			sz += this.pos[i * 3 + 2];
			size += this.size[i * 3];
			if (this.size[i * 3] > 1.0E-4F && !this.splitOff(i)) {
				shown++;
			}
		}
		return String.format("form=%s t=%.3f n=%d shown=%d mid=(%.2f,%.2f,%.2f) avgHalf=%.4f dying=%s shrink=%.2f thin=%.2f hide=%.2f-%.2f cores=%.2f",
			this.form, this.time, this.n, shown, sx / this.n, sy / this.n, sz / this.n, size / this.n, this.dying, this.shrink, this.thin,
			this.hideBelow, this.hideAbove, this.coreShow);
	}

	public boolean finished() {
		return this.finished;
	}

	/** True if any cube is wearing the form's own colors (needs the extra plain-white pass). */
	/**
	 * Has the cloud finished becoming this block, every cube in place? Then the disguise is drawn as the real
	 * block (no gaps, no shimmer, no light): the cubes only show while it changes.
	 */
	public boolean settledAs(final BlockState state) {
		return this.form == NanoForm.BLOCK && state.equals(this.block) && !this.dying && this.time > this.latestRelease + LOCK_START + LOCK_LENGTH + 0.12F;
	}

	/** Has the cloud finished becoming this mob, every cube in place? Then the real mob is drawn instead (see MobLook). */
	public boolean settledAs(final MobCopy mob) {
		return this.form == NanoForm.MOB && mob.equals(this.copy) && !this.dying && this.time > this.latestRelease + LOCK_START + LOCK_LENGTH + 0.12F;
	}

	public boolean anyFormColors() {
		return this.anyFormColors;
	}

	/**
	 * Suited up, a form is made of the suit: your skin's cubes take its plates' color, and its lines of light run through them
	 * (see LiveShape.lines). Not a body still shaped like yours, nor a disguise: a block or a mob you copy looks like it, suit
	 * or no suit. Wild nanites' own suit is black (see WildSuitLook).
	 */
	private void dress(final PlayerFrame frame, final NanoForm newForm) {
		this.suitTint = 0;
		if (!frame.suited || newForm.bodyShaped() || newForm == NanoForm.BLOCK || newForm == NanoForm.MOB) {
			return;
		}
		final int style = Looks.style(frame.looks);
		this.suitTint = 0xFF000000 | (this.wild >= 0 ? WILD_PLATES : com.jaymospowers.power.nanite.form.SuitColors.platePaint(frame.suitColors, style));
		this.suitLight = com.jaymospowers.power.nanite.form.SuitColors.lightPaint(frame.suitColors, style);
		for (int i = 0; i < this.n; i++) {
			if (this.layerOf[i] == 0 && (this.liveColored == null || !this.liveColored[i])) {
				// (each cube a shade lighter or darker, so the suit's color reads as nanites, not a flat paint)
				final float vary = this.phase[i] / Mth.TWO_PI;
				Arrays.fill(this.formColor, i * 6, i * 6 + 6, shade(this.suitTint, 0.84F + 0.16F * (vary - (float) Math.floor(vary))));
			}
		}
	}

	/** A wild host's plates in a form (glossy black, as their suit is). */
	private static final int WILD_PLATES = 0x17151C;

	private void retarget(final PlayerFrame frame, final NanoForm newForm, final @Nullable BlockState newBlock, final boolean firstTime) {
		this.form = newForm;
		this.block = newBlock;
		this.copy = newForm == NanoForm.MOB ? frame.nano.mob().orElse(null) : null;
		final MobCopy newCopy = this.copy;
		final net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		this.shape = switch (newForm) {
			case MOB -> newCopy != null && level != null ? MobShape.of(newCopy, level, this.n) : FormShapes.squeeze();
			case BLOCK -> newBlock != null
				? FormShapes.block(newBlock, BlockPos.containing(frame.worldX, frame.worldY + 0.5, frame.worldZ))
				: FormShapes.squeeze();
			case BOAT -> FormShapes.boat();
			case GLIDER -> {
				// (with an elytra inside, the elytra's own wings, in cubes, unless you picked others)
				this.wings = Looks.Part.WINGS.in(frame.looks);
				final FormShape elytra = this.wings == Looks.WINGS_SWEPT ? ElytraShape.forPlayer(frame) : null;
				yield elytra != null ? elytra : FormShapes.glider(this.wings);
			}
			case CUSHION -> FormShapes.cushion();
			case SQUEEZE -> FormShapes.squeeze();
			case HUMAN, LEGS, RISEN, BALL, SWARM, WALL, BRIDGE, SAY, THRUST, GRAPPLE, PLATFORM -> null;
		};
		// shapes that move with you, worked out from where each cube sits on the body now
		this.live = switch (newForm) {
			case SWARM -> SwarmShape.of(this.n, this.phase, this.priority);
			case BRIDGE -> BridgeShape.of(this.n, this.pos, this.phase, this.priority);
			case PLATFORM -> PlatformShape.of(this.n, this.pos, this.phase, this.priority, frame);
			case SAY -> SayShape.of(this.n, this.pos, this.phase, this.priority, frame);
			default -> null;
		};
		this.liveColored = null;
		if (this.live instanceof SayShape say && say.colors != null) {
			System.arraycopy(say.colors, 0, this.formColor, 0, this.n * 6);
			this.liveColored = say.colored;
		}
		this.dress(frame, newForm);

		// Hand out the shape's spots: high parts of the body go to high parts of the shape.
		Arrays.fill(this.spotOf, -1);
		final FormShape s = this.shape;
		if (s != null) {
			if (s.count <= this.n) {
				final int[] chosen = this.choose(s.count);
				for (int spot = 0; spot < s.count; spot++) {
					this.spotOf[chosen[spot]] = s.sorted[spot];
				}
			} else {
				for (int r = 0; r < this.n; r++) {
					this.spotOf[this.tallestFirst[r]] = s.sorted[(int) ((r + 0.5F) * s.count / this.n)];
				}
			}
			if (s.colors != null) {
				for (int i = 0; i < this.n; i++) {
					if (this.spotOf[i] >= 0) {
						System.arraycopy(s.colors, this.spotOf[i] * 6, this.formColor, i * 6, 6);
					}
				}
			}
		}

		this.findTips();
		this.findEdges();

		// Seen for the first time after the change happened a while ago (walked into view,
		// joined a world): show the form already finished instead of replaying the change.
		final boolean settleNow = firstTime && FormClock.secondsSinceChange(frame.entityId) > 1.0F;
		this.nextScan = this.time + 2.0F + (float) this.random.nextDouble() * 4.0F;
		if (settleNow) {
			Arrays.fill(this.releaseAt, this.time - 10.0F);
			Arrays.fill(this.switchAt, this.time);
			Arrays.fill(this.falls, false);
			Arrays.fill(this.held, false);
			this.latestRelease = this.time - 10.0F;
			this.placeTargets(frame);
			System.arraycopy(this.targetPos, 0, this.pos, 0, this.n * 3);
			System.arraycopy(this.targetRot, 0, this.rot, 0, this.n * 4);
			System.arraycopy(this.targetSize, 0, this.size, 0, this.n * 3);
			Arrays.fill(this.vel, 0.0F);
			return;
		}

		// The change: no explosion, the body flows into its new shape. Each cube sets off toward its new spot (the ones
		// with farthest to go a moment sooner, so they all arrive together), loosening just a little on the way. Only
		// the swarm really bursts apart (that's what it is).
		this.placeTargets(frame);
		float midX = 0.0F;
		float midY = 0.0F;
		float midZ = 0.0F;
		float farthest = 1.0E-3F;
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			midX += this.pos[p];
			midY += this.pos[p + 1];
			midZ += this.pos[p + 2];
			final float dx = this.targetPos[p] - this.pos[p];
			final float dy = this.targetPos[p + 1] - this.pos[p + 1];
			final float dz = this.targetPos[p + 2] - this.pos[p + 2];
			farthest = Math.max(farthest, dx * dx + dy * dy + dz * dz);
		}
		midX /= this.n;
		midY /= this.n;
		midZ /= this.n;
		farthest = (float) Math.sqrt(farthest);
		final boolean bursts = newForm == NanoForm.SWARM || newForm == NanoForm.SAY;
		final float loosen = bursts ? 1.4F : 0.35F;
		this.latestRelease = this.time + MAX_DELAY;
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			final float dx = this.targetPos[p] - this.pos[p];
			final float dy = this.targetPos[p + 1] - this.pos[p + 1];
			final float dz = this.targetPos[p + 2] - this.pos[p + 2];
			final float way = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			this.releaseAt[i] = this.time + MAX_DELAY * (0.85F * (1.0F - way / farthest) + 0.15F * (float) this.random.nextDouble());
			this.switchAt[i] = this.time + 0.05F + (float) this.random.nextDouble() * 0.12F;
			this.falls[i] = false;
			this.held[i] = false;
			// off toward the new spot, plus a little loosening (out from the middle for the swarm)
			float ox = this.pos[p] - midX;
			float oy = this.pos[p + 1] - midY;
			float oz = this.pos[p + 2] - midZ;
			final float out = (float) Math.sqrt(ox * ox + oy * oy + oz * oz) + 1.0E-4F;
			ox /= out;
			oy /= out;
			oz /= out;
			final float kick = loosen * (0.5F + (float) this.random.nextDouble());
			this.vel[p] += dx * LEAD + (ox * (bursts ? 1.0F : 0.3F) + this.jitter(0.5F)) * kick;
			this.vel[p + 1] += dy * LEAD + (oy * (bursts ? 1.0F : 0.3F) + this.jitter(0.5F)) * kick + (bursts ? 0.6F : 0.0F);
			this.vel[p + 2] += dz * LEAD + (oz * (bursts ? 1.0F : 0.3F) + this.jitter(0.5F)) * kick;
			this.heat[i] = Math.max(this.heat[i], bursts ? 0.6F : 0.22F);
		}

		// a little light only where it means something: the swarm bursting apart, a boat landing on the water
		final float yawNow = frame.bodyYaw * Mth.DEG_TO_RAD;
		if (newForm == NanoForm.BOAT) {
			// landing on the water: a ring of foam spreading out
			for (int k = 0; k < 70; k++) {
				final double angle = this.random.nextDouble() * Math.PI * 2.0;
				final float speed = 0.8F + 1.6F * this.rnd();
				this.motes.add(midX + (float) Math.cos(angle) * 0.5F, 0.32F, midZ + (float) Math.sin(angle) * 0.5F,
					(float) Math.cos(angle) * speed, 0.0F, (float) Math.sin(angle) * speed, 0.6F + 0.6F * this.rnd(), FOAM[this.random.nextInt(FOAM.length)],
					(0.35F + 0.55F * this.rnd()) * 0.5F / 16.0F, 0.0F, 1.6F, 0.32F);
			}
		} else if (newForm == NanoForm.SWARM) {
			for (int k = 0; k < 8; k++) {
				final double angle = this.random.nextDouble() * Math.PI * 2.0;
				final float speed = 2.5F + (float) this.random.nextDouble() * 3.0F;
				this.sparks.add(midX, midY, midZ, (float) Math.cos(angle) * speed, this.jitter(2.0F), (float) Math.sin(angle) * speed,
					0.2F + (float) this.random.nextDouble() * 0.2F);
			}
		}
		float low = 0.0F;
		float high = newForm == NanoForm.SWARM ? SwarmShape.MIDDLE + SwarmShape.RADIUS : 1.9F;
		if (this.live instanceof SayShape say) {
			low = say.middleY(frame) - say.height * 0.5F;
			high = say.middleY(frame) + say.height * 0.5F;
		}
		if (s != null) {
			low = Float.MAX_VALUE;
			high = -Float.MAX_VALUE;
			for (int spot = 0; spot < s.count; spot++) {
				low = Math.min(low, s.spots[spot * 3 + 1]);
				high = Math.max(high, s.spots[spot * 3 + 1]);
			}
			if (newForm == NanoForm.GLIDER) {
				low += 0.3F;
				high += 0.3F;
			} else if (newForm == NanoForm.BOAT) {
				low += 0.2F;
				high += 0.2F;
			}
		}
		if (newForm == NanoForm.BLOCK || newForm == NanoForm.MOB) {
			// becoming something else entirely: a band of light runs up the new shape as it finishes
			this.startScan(this.latestRelease + LOCK_START + LOCK_LENGTH - 0.12F, 0.45F, 0.5F, low - 0.1F, high + 0.1F);
		}
		// back to normal: the insides light up once the cubes are nearly home, not while they're still flying in
		this.coreFrom = this.latestRelease + LOCK_START;
		final boolean[] fresh = this.rebuilt;
		final boolean[] freshCores = this.rebuiltCores;
		this.rebuilt = null;
		this.rebuiltCores = null;
		if (newForm == NanoForm.HUMAN && fresh != null && freshCores != null) {
			this.rebuild(fresh, freshCores);
		}
	}

	private void startScan(final float at, final float seconds, final float power, final float low, final float high) {
		this.scanStart = at;
		this.scanTime = seconds;
		this.scanPower = power;
		this.scanLow = low;
		this.scanHigh = high;
		this.nextScan = at + seconds + 6.5F;
	}

	/** The glider's two leading edges (the outermost cube of each row, from the nose out to the tips) glow faintly. */
	private void findEdges() {
		Arrays.fill(this.edge, 0.0F);
		final FormShape s = this.shape;
		if (s == null || this.form != NanoForm.GLIDER) {
			return;
		}
		final java.util.Map<Integer, Float> widest = new java.util.HashMap<>();
		for (int spot = 0; spot < s.count; spot++) {
			final int row = Math.round(s.spots[spot * 3 + 2] * 16.0F);
			widest.merge(row, Math.abs(s.spots[spot * 3]), Math::max);
		}
		for (int i = 0; i < this.n; i++) {
			final int spot = this.spotOf[i];
			if (spot < 0) {
				continue;
			}
			final Float most = widest.get(Math.round(s.spots[spot * 3 + 2] * 16.0F));
			if (most != null && most > 0.1F && Math.abs(s.spots[spot * 3]) >= most - 0.6F / 16.0F) {
				this.edge[i] = 1.0F;
			}
		}
	}

	/** The two cubes at the glider's wing tips (or the back corners of the boat) shed nanites (foam off a boat). */
	private void findTips() {
		this.tipA = -1;
		this.tipB = -1;
		this.bow = -1;
		final FormShape s = this.shape;
		if (s == null || (this.form != NanoForm.GLIDER && this.form != NanoForm.BOAT)) {
			return;
		}
		float bestA = -Float.MAX_VALUE;
		float bestB = -Float.MAX_VALUE;
		for (int i = 0; i < this.n; i++) {
			final int spot = this.spotOf[i];
			if (spot < 0) {
				continue;
			}
			final float x = s.spots[spot * 3];
			final float y = s.spots[spot * 3 + 1];
			final float z = s.spots[spot * 3 + 2];
			// glider: furthest out along each wing; boat: the low back corners
			final float a = this.form == NanoForm.GLIDER ? x : x - z * 1.5F - y * 2.0F;
			final float b = this.form == NanoForm.GLIDER ? -x : -x - z * 1.5F - y * 2.0F;
			if (a > bestA) {
				bestA = a;
				this.tipA = i;
			}
			if (b > bestB) {
				bestB = b;
				this.tipB = i;
			}
		}
		if (this.form == NanoForm.BOAT) {
			// the bow: the front cube nearest the water
			float best = -Float.MAX_VALUE;
			for (int i = 0; i < this.n; i++) {
				final int spot = this.spotOf[i];
				if (spot >= 0 && s.group[spot] == FormShape.STATIC) {
					final float front = s.spots[spot * 3 + 2] - s.spots[spot * 3 + 1] * 1.5F;
					if (front > best) {
						best = front;
						this.bow = i;
					}
				}
			}
		}
	}

	private float rnd() {
		return (float) this.random.nextDouble();
	}

	/** Roughly bell-shaped, mostly between -1 and 1. */
	private float gauss() {
		return (float) (this.random.nextDouble() + this.random.nextDouble() + this.random.nextDouble() - 1.5) * 1.15F;
	}

	/** A lit nanite's colour: a shade of amethyst, or of a wild strain's own colour. */
	private int litColor() {
		final int shade = this.random.nextInt(NANITE_COLORS.length);
		return this.wild < 0 ? NANITE_COLORS[shade] : net.minecraft.util.ARGB.scaleRGB(0xFF000000 | this.wild, WILD_SHADES[shade]);
	}

	/** The body's own nanites out in the world: mostly dark, some lit. */
	private int naniteColor() {
		return this.rnd() < 0.3F ? this.litColor() : WISP_DARK[this.random.nextInt(WISP_DARK.length)];
	}

	/**
	 * A ring of the body's nanites racing out across the ground from {@code x, z} (local, the ground at {@code y}) to about
	 * {@code radius}: low hops along the ground, gone in half a second or so (they sink back in).
	 */
	private void groundRing(final float x, final float y, final float z, final float radius, final int count) {
		final float drag = 2.4F;
		for (int k = 0; k < count; k++) {
			final double angle = this.random.nextDouble() * Math.PI * 2.0;
			final float reach = radius * (0.65F + 0.45F * this.rnd());
			// (going this fast, the ground's drag stops it at about its reach)
			final float speed = reach * drag * 1.15F;
			final float start = 0.2F + 0.15F * this.rnd();
			this.motes.add(x + (float) Math.cos(angle) * start, y + 0.03F, z + (float) Math.sin(angle) * start,
				(float) Math.cos(angle) * speed, 0.4F + 1.2F * this.rnd(), (float) Math.sin(angle) * speed,
				0.45F + 0.35F * this.rnd(), this.naniteColor(), 0.5F / 16.0F * (0.45F + 0.4F * this.rnd()), 16.0F, drag, y);
		}
	}

	/** A nanite peels off this cube of the glider's wing and drifts away behind. */
	private void wisp(final int i) {
		if (i < 0 || !this.visible(i)) {
			return;
		}
		final int p = i * 3;
		final boolean lit = this.rnd() < 0.28F;
		final int color = lit ? this.litColor() : WISP_DARK[this.random.nextInt(WISP_DARK.length)];
		final float jitter = 0.03F;
		// it starts out going with the wing and the air slows it: it falls behind a little at a time, a short wisp off
		// the tip (never left hanging in the air for the camera behind to fly through)
		final float keep = 0.9F + 0.08F * this.rnd();
		this.motes.add(
			this.pos[p] + (this.rnd() - 0.5F) * jitter, this.pos[p + 1] + (this.rnd() - 0.5F) * jitter,
			this.pos[p + 2] + (this.rnd() - 0.5F) * jitter,
			this.bodyVX * keep + this.gauss() * 0.3F, this.bodyVY * keep - 0.2F + this.gauss() * 0.2F, this.bodyVZ * keep + this.gauss() * 0.3F,
			0.25F + 0.35F * this.rnd(), color, this.size[p] * (0.45F + 0.4F * this.rnd()), 0.8F, 2.0F, NO_FLOOR);
	}

	/**
	 * Foam off the boat's side at this back corner, spreading out sideways on the water as the boat goes on (the two
	 * corners together leave a V); {@code outX, outZ}: outward from that side.
	 */
	private void foam(final int i, final float outX, final float outZ, final float speed) {
		if (i < 0) {
			return;
		}
		final int p = i * 3;
		final float water = this.pos[p + 1] + 0.12F;
		final float out = (0.1F + 0.45F * this.rnd()) * Math.min(speed, 6.0F) * 0.3F;
		this.motes.add(this.pos[p] + (this.rnd() - 0.5F) * 0.3F, water, this.pos[p + 2] + (this.rnd() - 0.5F) * 0.3F,
			outX * out + (this.rnd() - 0.5F) * 0.3F, 0.0F, outZ * out + (this.rnd() - 0.5F) * 0.3F, 0.6F + 0.8F * this.rnd(),
			FOAM[this.random.nextInt(FOAM.length)], (0.25F + 0.65F * this.rnd()) * 0.5F / 16.0F, 0.0F, 1.4F, water);
	}

	/** Spray thrown up at the bow, falling back onto the water (and lying there as foam a moment). */
	private void spray(final float sideX, final float sideZ, final float speed) {
		if (this.bow < 0) {
			return;
		}
		final int p = this.bow * 3;
		final float water = this.pos[p + 1] + 0.1F;
		final float side = this.random.nextBoolean() ? 1.0F : -1.0F;
		final float out = (0.5F + 0.7F * this.rnd()) * Math.min(speed, 7.0F) * 0.22F;
		this.motes.add(this.pos[p], water + 0.04F, this.pos[p + 2], sideX * side * out, 0.9F + 1.2F * this.rnd(), sideZ * side * out,
			0.55F + 0.35F * this.rnd(), FOAM[this.random.nextInt(FOAM.length)], (0.3F + 0.4F * this.rnd()) * 0.5F / 16.0F,
			11.0F, 0.6F, water);
	}

	/** The light moves on: cores fade in or out, sparks fly, rings spread, trails grow, and bands sweep now and then. */
	private void stepLight(final PlayerFrame frame, final float dt, final float moveX, final float moveY, final float moveZ) {
		// (flowing through the world, the cubes leave their spots: the dark insides would show where the body should be)
		final boolean flowing = this.time < this.worldUntil + 0.2F;
		final boolean wantCores = this.form == NanoForm.HUMAN && !this.dying && this.time >= this.coreFrom && !flowing;
		final float rate = wantCores ? 5.0F : this.dying ? 2.2F : flowing ? 25.0F : 12.0F;
		// see-through (or a decoy still filling in): no dark insides, so you can see through the gaps
		final float coreTarget = wantCores ? (1.0F - smooth(this.thin)) * Mth.clamp((this.hideAbove - 0.5F) * 2.0F, 0.0F, 1.0F) : 0.0F;
		this.coreShow += (coreTarget - this.coreShow) * Math.min(1.0F, dt * (this.thin > 0.0F ? 14.0F : rate));
		this.coreFlare *= (float) Math.exp(-2.6F * dt);
		this.sparks.step(dt, moveX, moveY, moveZ);

		this.motes.step(dt, moveX, moveY, moveZ);
		final boolean shaped = this.time > this.latestRelease + LOCK_START + LOCK_LENGTH && !this.dying && dt > 0.0F;
		final float speed = (float) Math.sqrt(moveX * moveX + moveY * moveY + moveZ * moveZ) / Math.max(dt, 1.0E-4F);
		this.glideSpeed += (Mth.clamp((speed - 4.0F) / 14.0F, 0.0F, 1.0F) - this.glideSpeed) * Math.min(1.0F, dt * 3.0F);
		if (dt > 0.0F) {
			final float ease = Math.min(1.0F, dt * 10.0F);
			this.bodyVX += (moveX / dt - this.bodyVX) * ease;
			this.bodyVY += (moveY / dt - this.bodyVY) * ease;
			this.bodyVZ += (moveZ / dt - this.bodyVZ) * ease;
		}
		if (shaped && this.form == NanoForm.GLIDER) {
			// nanites peel off the wing tips (and now and then off the leading edges) and drift away behind: the faster,
			// the more
			this.shed += dt * (14.0F + 4.0F * Math.min(speed, 20.0F));
			while (this.shed >= 1.0F) {
				this.shed -= 1.0F;
				this.wisp(this.tipA);
				this.wisp(this.tipB);
				if (this.rnd() < 0.6F) {
					final int edgeCube = this.random.nextInt(this.n);
					if (this.edge[edgeCube] > 0.0F) {
						this.wisp(edgeCube);
					}
				}
			}
		} else if (shaped && this.form == NanoForm.BOAT) {
			final float flat = (float) Math.sqrt(moveX * moveX + moveZ * moveZ) / Math.max(dt, 1.0E-4F);
			if (flat > 0.6F) {
				// foam off both sides spreading into a V behind, and spray at the bow when it's going fast
				final float goX = moveX / (flat * dt);
				final float goZ = moveZ / (flat * dt);
				final float sideX = -goZ;
				final float sideZ = goX;
				this.shed += dt * (14.0F + 15.0F * Math.min(flat, 8.0F));
				while (this.shed >= 1.0F) {
					this.shed -= 1.0F;
					for (int corner = 0; corner < 2; corner++) {
						final int tip = corner == 0 ? this.tipA : this.tipB;
						if (tip < 0) {
							continue;
						}
						// outward on that corner's own side of the boat
						final float across = this.pos[tip * 3] * sideX + this.pos[tip * 3 + 2] * sideZ;
						final float sign = across >= 0.0F ? 1.0F : -1.0F;
						this.foam(tip, sideX * sign - goX * 0.15F, sideZ * sign - goZ * 0.15F, flat);
					}
					if (flat > 2.5F && this.rnd() < 0.5F) {
						this.spray(sideX, sideZ, flat);
					}
				}
			}
		}

		// now and then a gentle band of light sweeps up a resting form (never a block disguise: that would give it away)
		final boolean settled = this.time > this.latestRelease + LOCK_START + LOCK_LENGTH + 0.3F;
		if (settled && this.form != NanoForm.BLOCK && this.form != NanoForm.HUMAN && !this.dying && this.time >= this.nextScan) {
			float low = Float.MAX_VALUE;
			float high = -Float.MAX_VALUE;
			for (int i = 0; i < this.n; i++) {
				if (this.size[i * 3] > 1.0E-3F) {
					low = Math.min(low, this.pos[i * 3 + 1]);
					high = Math.max(high, this.pos[i * 3 + 1]);
				}
			}
			if (low < high) {
				this.startScan(this.time, 0.9F, 0.5F, low - 0.1F, high + 0.1F);
			} else {
				this.nextScan = this.time + 6.5F;
			}
		}
	}

	/** How brightly the sweeping band lights something at local height {@code y} right now. */
	private float band(final float y) {
		final float t = (this.time - this.scanStart) / this.scanTime;
		if (t < 0.0F || t > 1.0F) {
			return 0.0F;
		}
		final float at = this.scanLow + (this.scanHigh - this.scanLow) * t;
		final float width = Math.max(0.08F, (this.scanHigh - this.scanLow) * 0.12F);
		final float d = (y - at) / width;
		return d * d > 9.0F ? 0.0F : this.scanPower * Mth.sin(t * Mth.PI) * (float) Math.exp(-d * d);
	}

	/**
	 * Picks which cubes make up a shape with {@code wanted} spots: armor first, then solid skin,
	 * then the outer skin layer; within a group, spread evenly from head to toe.
	 * Returned tallest first, so they line up with the shape's spots (also tallest first).
	 */
	private int[] choose(final int wanted) {
		final boolean[] picked = new boolean[this.n];
		int left = wanted;
		for (int level = 3; level >= 0 && left > 0; level--) {
			int inGroup = 0;
			for (int r = 0; r < this.n; r++) {
				if (this.priority[this.tallestFirst[r]] == level) {
					inGroup++;
				}
			}
			if (inGroup == 0) {
				continue;
			}
			final int take = Math.min(left, inGroup);
			int seen = 0;
			int next = 0;
			for (int r = 0; r < this.n && next < take; r++) {
				final int particle = this.tallestFirst[r];
				if (this.priority[particle] != level) {
					continue;
				}
				// take the members whose place in the group lands on an even spacing
				if (seen == (int) ((next + 0.5F) * inGroup / take)) {
					picked[particle] = true;
					next++;
				}
				seen++;
			}
			left -= next;
		}
		final int[] chosen = new int[wanted - left];
		int k = 0;
		for (int r = 0; r < this.n; r++) {
			if (picked[this.tallestFirst[r]]) {
				chosen[k++] = this.tallestFirst[r];
			}
		}
		return chosen.length == wanted ? chosen : Arrays.copyOf(chosen, wanted);
	}

	/** Where each cube should be for the current form this frame (forms can turn, tilt, row and ripple). */
	/** Where every cube should be this moment, in the current form. */
	private void placeTargets(final PlayerFrame frame) {
		if (this.live != null) {
			this.live.place(frame, this.time, 0.5F / 16.0F, this.targetPos, this.targetRot, this.targetSize);
		} else {
			this.placeFormTargets(frame);
		}
		// a giant's glider is a giant one (and a tiny you's a tiny one): the shape spreads out from your
		// feet, its cubes keeping their own size, the way a giant's body does
		final float k = frame.scale;
		if (Math.abs(k - 1.0F) < 1.0E-3F) {
			return;
		}
		for (int i = 0; i < this.n * 3; i++) {
			this.targetPos[i] *= k;
		}
	}

	private void placeFormTargets(final PlayerFrame frame) {
		final FormShape s = this.shape;
		if (s == null) {
			return;
		}
		// Form space -> local space: x = the body's left, y = up, z = forward (tilted for the glider).
		final float yaw = s.turnsWithBody ? frame.bodyYaw * Mth.DEG_TO_RAD : 0.0F;
		// half of the look angle: enough to read as diving or climbing without ever being seen edge-on from behind
		final float pitch = s.tiltsWithLook ? Mth.clamp(frame.pitch * 0.5F, -35.0F, 35.0F) * Mth.DEG_TO_RAD : 0.0F;
		final Vector3f left = new Vector3f(Mth.cos(yaw), 0.0F, Mth.sin(yaw));
		final Vector3f forward = new Vector3f(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
		final Vector3f up = new Vector3f(forward).cross(left);
		if (this.form == NanoForm.GLIDER) {
			// lean into turns like a real glider: turning right dips the right wing
			final float roll = Mth.clamp(frame.turnRate * 0.2F, -35.0F, 35.0F) * Mth.DEG_TO_RAD;
			final Vector3f leftRolled = new Vector3f(left).mul(Mth.cos(roll)).add(new Vector3f(up).mul(Mth.sin(roll)));
			up.mul(Mth.cos(roll)).sub(new Vector3f(left).mul(Mth.sin(roll)));
			left.set(leftRolled);
		}
		final Quaternionf turn = new Matrix3f(left, up, forward).getNormalizedRotation(new Quaternionf());
		// Crouching lowers the whole player model a little; forms should stay on the ground.
		final float lift = frame.crouchDrop + switch (this.form) {
			case GLIDER -> 0.3F;   // the wing sits at the middle of the gliding body
			case BOAT -> 0.2F;     // ride on top of the water instead of being drawn under its surface
			default -> 0.0F;
		};

		final float ticks = frame.ageTicks;
		final float rowing = frame.moving > 0.05F ? 0.65F * Mth.sin(ticks * 0.45F) : 0.25F;
		final float ripple = this.form == NanoForm.BLOCK ? 0.03F * frame.moving : 0.0F;
		final Quaternionf spotTurn = new Quaternionf();

		for (int i = 0; i < this.n; i++) {
			final int spot = this.spotOf[i];
			float x;
			float y;
			float z;
			final float half;
			if (spot < 0) {
				x = s.hideX;
				y = s.hideY;
				z = s.hideZ;
				half = 0.0F;
			} else {
				x = s.spots[spot * 3];
				y = s.spots[spot * 3 + 1];
				z = s.spots[spot * 3 + 2];
				half = s.half;
				if (s.group[spot] != FormShape.STATIC) {
					// paddles swing forward and back around their pivot
					final float dy = y - FormShapes.PADDLE_PIVOT_Y;
					final float cos = Mth.cos(rowing);
					final float sin = Mth.sin(rowing);
					y = FormShapes.PADDLE_PIVOT_Y + dy * cos - z * sin;
					z = dy * sin + z * cos;
				}
				if (this.form == NanoForm.GLIDER) {
					// the wing tips flex a little, like it's holding the air; a ripple runs out along the wing from the
					// body (harder the faster it goes), and every nanite in it shivers on its own: a skin of nanites
					// holding the air, not a board
					final float out = Math.abs(x);
					y += out * 0.04F * Mth.sin(ticks * 0.3F);
					y += (0.012F + 0.02F * this.glideSpeed) * (0.35F + out) * Mth.sin(ticks * 0.75F - out * 5.0F + z * 3.0F);
					y += 0.007F * Mth.sin(ticks * 1.9F + this.phase[i] * Mth.TWO_PI);
				}
				if (this.form == NanoForm.SQUEEZE) {
					// a blob that crawls: a ripple runs back to front over it as it goes (the top moving more than the
					// bottom, the sides bulging with it), and it breathes a little when it's still
					final float crawl = Math.min(1.0F, frame.moving * 3.0F);
					final float wave = Mth.sin(z * 22.0F - ticks * 0.85F);
					final float topShare = Math.max(0.0F, y) / 0.5F;
					y += 0.03F * crawl * wave * topShare + 0.012F * Mth.sin(ticks * 0.13F) * topShare;
					x *= 1.0F + 0.06F * crawl * Mth.sin(z * 22.0F - ticks * 0.85F + 1.6F);
				}
				if (this.form == NanoForm.BOAT) {
					// riding the water: a slow bob, a little rock from side to side and from bow to stern, and the bow
					// riding up a touch when it's going
					y += 0.022F * Mth.sin(ticks * 0.13F) + x * 0.035F * Mth.sin(ticks * 0.09F + 1.3F)
						+ z * (0.018F * Mth.sin(ticks * 0.11F + 0.4F) + 0.03F * Math.min(1.0F, frame.moving * 2.0F));
				}
				if (ripple > 0.0F) {
					// a moving block wobbles a little, like it's made of something alive
					final float wave = ripple * Mth.sin(ticks * 0.9F + this.phase[i] * 3.0F + y * 20.0F);
					final float dx = Math.abs(x);
					final float dyc = Math.abs(y - 0.5F);
					final float dz = Math.abs(z);
					if (dx >= dyc && dx >= dz) {
						x += Math.signum(x) * wave;
					} else if (dz >= dyc) {
						z += Math.signum(z) * wave;
					} else {
						y += Math.signum(y - 0.5F) * wave;
					}
				}
			}
			y += lift;
			this.targetPos[i * 3] = left.x * x + up.x * y + forward.x * z;
			this.targetPos[i * 3 + 1] = left.y * x + up.y * y + forward.y * z;
			this.targetPos[i * 3 + 2] = left.z * x + up.z * y + forward.z * z;
			if (spot >= 0 && s.turns != null) {
				// a shape whose cubes sit at their own angles (a copied mob's legs, say): the form's turn, then the cube's own
				spotTurn.set(s.turns[spot * 4], s.turns[spot * 4 + 1], s.turns[spot * 4 + 2], s.turns[spot * 4 + 3]).premul(turn);
				this.targetRot[i * 4] = spotTurn.x;
				this.targetRot[i * 4 + 1] = spotTurn.y;
				this.targetRot[i * 4 + 2] = spotTurn.z;
				this.targetRot[i * 4 + 3] = spotTurn.w;
			} else {
				this.targetRot[i * 4] = turn.x;
				this.targetRot[i * 4 + 1] = turn.y;
				this.targetRot[i * 4 + 2] = turn.z;
				this.targetRot[i * 4 + 3] = turn.w;
			}
			if (spot >= 0 && s.halves != null) {
				this.targetSize[i * 3] = s.halves[spot * 3];
				this.targetSize[i * 3 + 1] = s.halves[spot * 3 + 1];
				this.targetSize[i * 3 + 2] = s.halves[spot * 3 + 2];
			} else {
				this.targetSize[i * 3] = half;
				this.targetSize[i * 3 + 1] = half;
				this.targetSize[i * 3 + 2] = half;
			}
		}
	}

	/**
	 * Moves every cube: free flight (with gravity, bounces and tumbling if knocked off),
	 * then springs, then locked onto its spot.
	 */
	private void step(final float dt, final float floorY, final float moveX, final float moveY, final float moveZ,
		final double baseX, final double baseY, final double baseZ) {
		final float t = this.time;
		final boolean formColors = this.shape != null && this.shape.colors != null;
		boolean any = false;
		if (dt <= 0.0F) {
			for (int i = 0; i < this.n; i++) {
				any |= this.usesFormColor[i];
			}
			this.anyFormColors = any;
			return;
		}
		// a scout swarm never flies through a wall (only through the holes in it); the body's own cubes flowing through the
		// world never pass into anything solid either, and pouring up a step they stay where they were as the player rises
		final boolean swarm = this.form == NanoForm.SWARM && !this.dying;
		final boolean ownShape = this.form == NanoForm.HUMAN && !this.dying;
		final float keepY = t < this.keepWorldUntil ? moveY : 0.0F;
		final float jumpLimit = Math.max(0.15F, 8.0F * dt);
		boolean anyFlow = false;
		if (this.gaps != null) {
			this.routeThroughGaps(baseX, baseY, baseZ);
		}
		final int steps = Math.max(1, (int) Math.ceil(dt / (1.0F / 120.0F)));
		final float h = dt / steps;
		final float k = SPRING * SPRING;
		final float damping = 2.0F * SPRING;
		final float turnBlend = 1.0F - (float) Math.exp(-TURN_RATE * dt);
		final float burstDrag = (float) Math.exp(-2.5F * dt);
		final float airDrag = (float) Math.exp(-AIR_DRAG * dt);
		final Quaternionf q = new Quaternionf();
		this.groundY = floorY > NO_FLOOR ? floorY : 0.0F;
		final float cool = (float) Math.exp(-HEAT_COOLING * dt);
		// dying: the light goes out over a second
		final float heatCap = this.dying ? Math.max(0.0F, 1.0F - (t - this.diedAt) / 1.1F) : 1.0F;

		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			final float beforeX = this.pos[p];
			final float beforeY = this.pos[p + 1];
			final float beforeZ = this.pos[p + 2];
			final float pulled = t - this.releaseAt[i];
			if (this.flow[i] && (!ownShape || pulled < 0.0F)) {
				this.endFlow(i); // knocked loose, or not the body's own shape any more
			}
			if (this.flow[i]) {
				anyFlow |= this.flowOne(i, steps, h, keepY, t >= this.keepWorldUntil, jumpLimit,
					baseX - moveX + beforeX, baseY - moveY + beforeY, baseZ - moveZ + beforeZ, baseX, baseY, baseZ, turnBlend);
			} else if (pulled < 0.0F) {
				if (this.falls[i]) {
					// knocked off: an arc under gravity, staying put in the world while the player moves
					this.vel[p + 1] -= this.fallGravity[i] * dt;
					final float drag = this.fallDrag[i] == AIR_DRAG ? airDrag : (float) Math.exp(-this.fallDrag[i] * dt);
					for (int a = 0; a < 3; a++) {
						this.vel[p + a] *= drag;
						this.pos[p + a] += this.vel[p + a] * dt;
					}
					this.pos[p] -= moveX;
					this.pos[p + 1] -= moveY;
					this.pos[p + 2] -= moveZ;
					float ground = floorY;
					if (this.dying) {
						// a mound of cubes rather than a flat layer one cube thick
						final float dx = this.pos[p] - this.heapX;
						final float dz = this.pos[p + 2] - this.heapZ;
						final float fromMiddle = (float) Math.sqrt(dx * dx + dz * dz);
						ground += HEAP_HEIGHT * Math.max(0.0F, 1.0F - fromMiddle / HEAP_RADIUS) * this.restHeight[i];
					}
					final float bottom = ground + this.size[p + 1] * this.shrink;
					if (floorY > NO_FLOOR && this.pos[p + 1] < bottom) {
						this.pos[p + 1] = bottom;
						if (this.vel[p + 1] < 0.0F) {
							this.vel[p + 1] *= -0.3F;
						}
						this.vel[p] *= 0.7F;
						this.vel[p + 2] *= 0.7F;
						this.heat[i] *= 0.5F;
						this.spin[p] *= 0.6F;
						this.spin[p + 1] *= 0.6F;
						this.spin[p + 2] *= 0.6F;
					}
					q.set(this.rot[i * 4], this.rot[i * 4 + 1], this.rot[i * 4 + 2], this.rot[i * 4 + 3]);
					q.rotateXYZ(this.spin[p] * dt, this.spin[p + 1] * dt, this.spin[p + 2] * dt);
					this.rot[i * 4] = q.x;
					this.rot[i * 4 + 1] = q.y;
					this.rot[i * 4 + 2] = q.z;
					this.rot[i * 4 + 3] = q.w;
				} else if (!this.held[i] || t >= this.launchAt[i]) {
					// the burst at the start of a change: flying free, slowed by drag
					for (int a = 0; a < 3; a++) {
						this.vel[p + a] *= burstDrag;
						this.pos[p + a] += this.vel[p + a] * dt;
					}
					if (this.held[i]) {
						// out of the hand: growing to full size on the way
						for (int a = 0; a < 3; a++) {
							this.size[p + a] += (this.targetSize[p + a] - this.size[p + a]) * turnBlend;
						}
					}
				}
			} else {
				for (int sub = 0; sub < steps; sub++) {
					for (int a = 0; a < 3; a++) {
						float v = this.vel[p + a];
						v += (k * (this.targetPos[p + a] - this.pos[p + a]) - damping * v) * h;
						this.vel[p + a] = v;
						this.pos[p + a] += v * h;
					}
				}
				for (int a = 0; a < 3; a++) {
					this.size[p + a] += (this.targetSize[p + a] - this.size[p + a]) * turnBlend;
				}
				blendTurn(this.rot, this.targetRot, i * 4, turnBlend);
				final float lock = smooth((pulled - LOCK_START) / LOCK_LENGTH);
				if (lock > 0.0F) {
					for (int a = 0; a < 3; a++) {
						this.pos[p + a] += (this.targetPos[p + a] - this.pos[p + a]) * lock;
						this.vel[p + a] *= 1.0F - lock;
						this.size[p + a] += (this.targetSize[p + a] - this.size[p + a]) * lock;
					}
					blendTurn(this.rot, this.targetRot, i * 4, lock);
				}
				if (swarm) {
					// never through a wall: only through the holes in it
					this.collide(i, baseX - moveX + beforeX, baseY - moveY + beforeY, baseZ - moveZ + beforeZ, baseX, baseY, baseZ);
				}
			}
			this.lastTarget[p] = this.targetPos[p];
			this.lastTarget[p + 1] = this.targetPos[p + 1];
			this.lastTarget[p + 2] = this.targetPos[p + 2];
			if (t >= this.switchAt[i]) {
				this.usesFormColor[i] = formColors && this.spotOf[i] >= 0 || this.liveColored != null && this.liveColored[i]
					|| this.suitTint != 0 && this.layerOf[i] == 0;
			}
			any |= this.usesFormColor[i];

			// how it moves: loose cubes through the world, the rest against the body
			if (this.falls[i] && pulled < 0.0F) {
				this.motion[p] = this.vel[p];
				this.motion[p + 1] = this.vel[p + 1];
				this.motion[p + 2] = this.vel[p + 2];
			} else {
				this.motion[p] = (this.pos[p] - beforeX) / dt;
				this.motion[p + 1] = (this.pos[p + 1] - beforeY) / dt;
				this.motion[p + 2] = (this.pos[p + 2] - beforeZ) / dt;
			}
			final float speed = (float) Math.sqrt(
				this.motion[p] * this.motion[p] + this.motion[p + 1] * this.motion[p + 1] + this.motion[p + 2] * this.motion[p + 2]
			);
			// (only cubes flying loose light up with speed: a settled body's own swinging legs, running, don't)
			final boolean settled = this.form == NanoForm.HUMAN && !this.falls[i] && pulled >= LOCK_START + LOCK_LENGTH;
			final float fromSpeed;
			if (this.flow[i]) {
				// flowing over the world: a faint glint on the cubes left well behind as they hurry after the body (the
				// body at work, not a burst: the cubes keeping up with it don't light up)
				final float behind = (float) Math.sqrt(this.off[p] * this.off[p] + this.off[p + 1] * this.off[p + 1] + this.off[p + 2] * this.off[p + 2]);
				final float hurry = (float) Math.sqrt(this.vel[p] * this.vel[p] + this.vel[p + 1] * this.vel[p + 1] + this.vel[p + 2] * this.vel[p + 2]);
				fromSpeed = Mth.clamp((behind - 0.15F) * 0.4F, 0.0F, 0.16F) * Mth.clamp(hurry / 2.0F, 0.0F, 1.0F);
			} else {
				// (a glint as they fly, not a blaze: it's the cubes that should show)
				fromSpeed = settled ? 0.0F : Mth.clamp((speed - 5.5F) / 12.0F, 0.0F, this.form == NanoForm.SWARM ? 0.3F : 0.45F);
			}
			this.heat[i] = Math.min(heatCap, Math.max(this.heat[i] * cool, fromSpeed));
		}
		this.anyFormColors = any;
		if (anyFlow) {
			this.worldUntil = Math.max(this.worldUntil, t + 0.1F);
		}
	}

	/**
	 * Moves one flowing cube: its offset from its spot springs back to nothing (up and down at its own pace), it stays where
	 * it was in the world as the player rises ({@code keepY}, while a step is being poured up), and it never passes into
	 * anything solid. Back on its spot (and slow, and once the step has been poured), it locks on again. Returns whether it's
	 * still flowing.
	 */
	private boolean flowOne(final int i, final int steps, final float h, final float keepY, final boolean canArrive, final float jumpLimit,
		final double startX, final double startY, final double startZ, final double baseX, final double baseY, final double baseZ,
		final float turnBlend) {
		final int p = i * 3;
		for (int a = 0; a < 3; a++) {
			// a spot that jumps (to the next gap over, say) is flowed to, not jumped to
			final float jump = this.targetPos[p + a] - this.lastTarget[p + a];
			if (Math.abs(jump) > jumpLimit) {
				this.off[p + a] -= jump;
			}
		}
		this.off[p + 1] = Mth.clamp(this.off[p + 1] - keepY, -2.6F, 2.6F);
		final float rate = this.flowRate[i];
		for (int sub = 0; sub < steps; sub++) {
			for (int a = 0; a < 3; a++) {
				final float w = a == 1 ? rate : FLOW_ACROSS;
				float v = this.vel[p + a];
				v += (-w * w * this.off[p + a] - 2.0F * w * v) * h;
				this.vel[p + a] = v;
				this.off[p + a] += v * h;
			}
		}
		for (int a = 0; a < 3; a++) {
			this.pos[p + a] = this.targetPos[p + a] + this.off[p + a];
			this.size[p + a] += (this.targetSize[p + a] - this.size[p + a]) * turnBlend;
		}
		blendTurn(this.rot, this.targetRot, i * 4, turnBlend);
		this.collide(i, startX, startY, startZ, baseX, baseY, baseZ);
		float far = 0.0F;
		float fast = 0.0F;
		for (int a = 0; a < 3; a++) {
			this.off[p + a] = this.pos[p + a] - this.targetPos[p + a];
			far += this.off[p + a] * this.off[p + a];
			fast += this.vel[p + a] * this.vel[p + a];
		}
		if (canArrive && far < ARRIVED * ARRIVED && fast < SETTLED * SETTLED) {
			this.endFlow(i);
			System.arraycopy(this.targetPos, p, this.pos, p, 3);
			return false;
		}
		return true;
	}

	/**
	 * Moves cube {@code i} from where it was in the world ({@code sx, sy, sz}) toward where its spring took it (its
	 * position, relative to the player now at {@code baseX, baseY, baseZ}), but never into anything solid: up and down
	 * first, then across, each way stopping short of a block (so a cube pressing on a step's face slides up it). In bars
	 * or a fence, only the open lines of the gaps let it through.
	 */
	private void collide(final int i, final double sx, final double sy, final double sz, final double baseX, final double baseY, final double baseZ) {
		final int p = i * 3;
		final double ex = baseX + this.pos[p];
		final double ey = baseY + this.pos[p + 1];
		final double ez = baseZ + this.pos[p + 2];
		if (this.blocked(sx, sy, sz)) {
			// it was already inside something (the body moved into it): out by the shortest way, if it's still in it
			if (this.blocked(ex, ey, ez)) {
				this.escape(i, ex, ey, ez, baseX, baseY, baseZ);
			}
			this.keepInGaps(i, baseX, baseY, baseZ);
			return;
		}
		double x = sx;
		double y = sy;
		double z = sz;
		if (this.blocked(x, ey, z)) {
			this.vel[p + 1] = 0.0F;
		} else {
			y = ey;
		}
		if (this.blocked(ex, y, z)) {
			this.vel[p] = 0.0F;
		} else {
			x = ex;
		}
		if (this.blocked(x, y, ez)) {
			this.vel[p + 2] = 0.0F;
		} else {
			z = ez;
		}
		this.pos[p] = (float) (x - baseX);
		this.pos[p + 1] = (float) (y - baseY);
		this.pos[p + 2] = (float) (z - baseZ);
		this.keepInGaps(i, baseX, baseY, baseZ);
	}

	/** The ways out of something solid, tried nearest first (up first at the same distance). */
	private static final int[][] OUT = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};

	/** A cube inside something solid: out to the nearest free spot (within a block), or left where it is (hidden). */
	private void escape(final int i, final double x, final double y, final double z, final double baseX, final double baseY, final double baseZ) {
		final int p = i * 3;
		for (int s = 1; s <= 16; s++) {
			final double d = s / 16.0;
			for (final int[] o : OUT) {
				final double ox = x + o[0] * d;
				final double oy = y + o[1] * d;
				final double oz = z + o[2] * d;
				if (!this.blocked(ox, oy, oz)) {
					this.pos[p] = (float) (ox - baseX);
					this.pos[p + 1] = (float) (oy - baseY);
					this.pos[p + 2] = (float) (oz - baseZ);
					for (int a = 0; a < 3; a++) {
						if (o[a] != 0) {
							this.vel[p + a] = 0.0F;
						}
					}
					return;
				}
			}
		}
	}

	/** Is this point (world) somewhere a cube of this body can't be? */
	private boolean blocked(final double x, final double y, final double z) {
		final int kind = com.jaymospowers.client.power.nanite.world.NaniteWorld.at(x, y, z);
		if (kind == com.jaymospowers.client.power.nanite.world.NaniteWorld.SOLID) {
			return true;
		}
		if (kind != com.jaymospowers.client.power.nanite.world.NaniteWorld.SLIP) {
			return false; // free, or leaves (pushed through like a bush)
		}
		final com.jaymospowers.client.power.nanite.world.GapMap map = this.gaps;
		// bars or a fence: only its gaps, and only while streaming through it (else it's as solid as a wall)
		return map == null || map.closed(map.u(x, y, z), map.v(x, y, z));
	}

	/** Inside the bars themselves, a cube can only be in a gap: one that isn't is moved to the nearest one. */
	private void keepInGaps(final int i, final double baseX, final double baseY, final double baseZ) {
		final com.jaymospowers.client.power.nanite.world.GapMap map = this.gaps;
		if (map == null) {
			return;
		}
		final int p = i * 3;
		final double x = baseX + this.pos[p];
		final double y = baseY + this.pos[p + 1];
		final double z = baseZ + this.pos[p + 2];
		final double along = map.along(x, y, z);
		if (!map.inSlab(along)) {
			return;
		}
		final double u = map.u(x, y, z);
		final double v = map.v(x, y, z);
		if (!map.closed(u, v) || !map.nearestOpen(u, v, this.gapU[i], this.gapV[i], this.scratchUv)) {
			return;
		}
		map.toWorld(along, this.scratchUv[0], this.scratchUv[1], this.scratchWorld);
		this.pos[p] = (float) (this.scratchWorld[0] - baseX);
		this.pos[p + 1] = (float) (this.scratchWorld[1] - baseY);
		this.pos[p + 2] = (float) (this.scratchWorld[2] - baseZ);
	}

	/**
	 * Streaming through bars or a fence: every cube whose spot on the body is in (or heading into) a solid part is aimed
	 * at the nearest gap instead, more so the nearer it is, and drawn a little smaller there: the body pinches into
	 * streams through the gaps and fills out again on the far side.
	 */
	private void routeThroughGaps(final double baseX, final double baseY, final double baseZ) {
		final com.jaymospowers.client.power.nanite.world.GapMap map = this.gaps;
		if (map == null) {
			return;
		}
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			final double x = baseX + this.targetPos[p];
			final double y = baseY + this.targetPos[p + 1];
			final double z = baseZ + this.targetPos[p + 2];
			final double along = map.along(x, y, z);
			// a cube that still has to get through (it's in the slab, or its spot is on the other side) goes for a gap
			// whatever its spot says, so none is left pressed against the solid parts
			final double here = map.along(baseX + this.pos[p], baseY + this.pos[p + 1], baseZ + this.pos[p + 2]);
			final boolean crossing = map.inSlab(here) || here < map.lo && along > map.lo || here > map.hi && along < map.hi;
			final float w = crossing ? 1.0F : map.weight(along);
			if (w <= 0.0F) {
				continue;
			}
			final double u = map.u(x, y, z);
			final double v = map.v(x, y, z);
			if (!map.closed(u, v) || !map.nearestOpen(u, v, this.gapU[i], this.gapV[i], this.scratchUv)) {
				continue; // its spot is in a gap (or over the top) already: it goes through as it is
			}
			// squeezed into a gap: a little smaller there
			final float thin = 1.0F - 0.35F * w;
			this.targetSize[p] *= thin;
			this.targetSize[p + 1] *= thin;
			this.targetSize[p + 2] *= thin;
			map.toWorld(along, u + (this.scratchUv[0] - u) * w, v + (this.scratchUv[1] - v) * w, this.scratchWorld);
			this.targetPos[p] = (float) (this.scratchWorld[0] - baseX);
			this.targetPos[p + 1] = (float) (this.scratchWorld[1] - baseY);
			this.targetPos[p + 2] = (float) (this.scratchWorld[2] - baseZ);
		}
	}

	private static float smooth(final float x) {
		if (x <= 0.0F) {
			return 0.0F;
		}
		if (x >= 1.0F) {
			return 1.0F;
		}
		return x * x * (3.0F - 2.0F * x);
	}

	/** Turns a cube part of the way toward its target turn (the short way round). */
	private static void blendTurn(final float[] current, final float[] target, final int o, final float blend) {
		float tx = target[o];
		float ty = target[o + 1];
		float tz = target[o + 2];
		float tw = target[o + 3];
		if (current[o] * tx + current[o + 1] * ty + current[o + 2] * tz + current[o + 3] * tw < 0.0F) {
			tx = -tx;
			ty = -ty;
			tz = -tz;
			tw = -tw;
		}
		final float x = current[o] + (tx - current[o]) * blend;
		final float y = current[o + 1] + (ty - current[o + 1]) * blend;
		final float z = current[o + 2] + (tz - current[o + 2]) * blend;
		final float w = current[o + 3] + (tw - current[o + 3]) * blend;
		final float length = (float) Math.sqrt(x * x + y * y + z * z + w * w);
		if (length > 1.0E-6F) {
			current[o] = x / length;
			current[o + 1] = y / length;
			current[o + 2] = z / length;
			current[o + 3] = w / length;
		}
	}

	// ------------------------------------------------------------------ drawing

	private static final int ONLY_FORM_COLORS = -1;
	private static final int EVERY_CUBE = -2;
	/** How dark the body's insides are next to the skin color they borrow (same as the normal body). */
	private static final float CORE_SHADE = 0.2F;

	/** Is any cube blended in (the chameleon) right now? */
	public boolean anyBlended() {
		return this.anyBlended;
	}

	/**
	 * Works out what's behind the blended cubes, seen from the camera ({@code root} places the cloud relative to it):
	 * every blended cube that has no color yet, plus up to {@code budget} others, round and round (so the colors keep up
	 * as the camera moves, a little at a time). When the camera has moved a good way since, they're all worked out again.
	 */
	public void refreshBlend(final PoseStack.Pose root, final com.jaymospowers.client.power.nanite.look.ChameleonLook.View view, final int budget) {
		final net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		if (level == null || !this.anyBlended) {
			return;
		}
		final Matrix4f m = root.pose();
		// seen from somewhere else now: every color is out of date
		final float rx = m.m30();
		final float ry = m.m31();
		final float rz = m.m32();
		final float moved = (float) Math.sqrt((rx - this.blendSeenFrom[0]) * (rx - this.blendSeenFrom[0]) + (ry - this.blendSeenFrom[1]) * (ry - this.blendSeenFrom[1])
			+ (rz - this.blendSeenFrom[2]) * (rz - this.blendSeenFrom[2]));
		final float away = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
		if (moved > away * 0.15F + 0.05F || this.blendSheet != com.jaymospowers.client.power.nanite.look.BlendTiles.generation()) {
			this.blendSheet = com.jaymospowers.client.power.nanite.look.BlendTiles.generation();
			java.util.Arrays.fill(this.blendKnown, false);
			this.blendSeenFrom[0] = rx;
			this.blendSeenFrom[1] = ry;
			this.blendSeenFrom[2] = rz;
		}
		final float scale = m.getScale(new Vector3f()).x;
		final Vector3f at = new Vector3f();
		final int[] out = new int[com.jaymospowers.client.power.nanite.look.ChameleonLook.OUT];
		int spent = 0;
		for (int i = 0; i < this.n; i++) {
			if (this.blended[i] && !this.blendKnown[i]) {
				this.blendFor(i, m, scale, at, view, level, out);
			}
		}
		// moving smoothly: a tenth of them each frame (a cube wearing a block picture finds its place on it afresh every
		// frame anyway; this only catches a cube's line of sight moving onto another block)
		final int round = Math.max(budget, this.n / 10);
		for (int k = 0; k < this.n && spent < round; k++) {
			final int i = this.blendCursor;
			this.blendCursor = (this.blendCursor + 1) % this.n;
			if (this.blended[i]) {
				this.blendFor(i, m, scale, at, view, level, out);
				spent++;
			}
		}
	}

	private void blendFor(final int i, final Matrix4f m, final float scale, final Vector3f at, final com.jaymospowers.client.power.nanite.look.ChameleonLook.View view,
		final net.minecraft.client.multiplayer.ClientLevel level, final int[] out) {
		m.transformPosition(this.pos[i * 3], this.pos[i * 3 + 1], this.pos[i * 3 + 2], at);
		final float length = at.length();
		if (length < 1.0E-4F) {
			return;
		}
		final int p = i * 3;
		final float across = 2.0F * Math.max(this.size[p], Math.max(this.size[p + 1], this.size[p + 2])) * NanoSettings.cubeFill * this.shrink * scale;
		com.jaymospowers.client.power.nanite.look.ChameleonLook.behind(level, view, view.x() + at.x, view.y() + at.y, view.z() + at.z,
			at.x / length, at.y / length, at.z / length, across, out);
		this.blendColor[i] = out[0];
		this.blendLight[i] = out[1];
		this.blendTile[i] = out[2];
		this.blendSide[i] = (byte) out[3];
		this.blendBlock[i * 3] = out[4];
		this.blendBlock[i * 3 + 1] = out[5];
		this.blendBlock[i * 3 + 2] = out[6];
		this.blendShade[i] = Float.intBitsToFloat(out[7]);
		this.blendPlane[i] = Float.intBitsToFloat(out[8]);
		for (int k = 0; k < 4; k++) {
			this.blendCornerShade[i * 4 + k] = Float.intBitsToFloat(out[9 + k]);
			this.blendCornerLight[i * 4 + k] = out[13 + k];
		}
		this.blendKnown[i] = true;
	}

	/**
	 * Draws the blended cubes on the chameleon's picture sheet, every face turned to the light so the colors show exactly
	 * as worked out. A cube with a block close behind it wears the part of that block right behind it (each corner
	 * finds its spot on the block along the camera's line of sight), lit like that spot; any other cube is one flat color.
	 */
	public void drawBlend(final PoseStack.Pose root, final VertexConsumer buffer, final int overlay, final com.jaymospowers.client.power.nanite.look.ChameleonLook.View view) {
		final Matrix4f m = root.pose();
		final Quaternionf q = new Quaternionf();
		final Vector3f ax = new Vector3f();
		final Vector3f ay = new Vector3f();
		final Vector3f az = new Vector3f();
		final Vector3f center = new Vector3f();
		final float[] corners = new float[24];
		final float[] us = new float[8];
		final float[] vs = new float[8];
		final int[] colors = new int[8];
		final int[] lights = new int[8];
		final float whiteU = com.jaymospowers.client.power.nanite.look.BlendTiles.u(0, 0.5F);
		final float whiteV = com.jaymospowers.client.power.nanite.look.BlendTiles.v(0, 0.5F);
		for (int i = 0; i < this.n; i++) {
			if (!this.blended[i] || !this.blendKnown[i] || !this.place(i, m, 1.0F, q, center, ax, ay, az)) {
				continue;
			}
			for (int corner = 0; corner < 8; corner++) {
				final float fx = (corner & 1) != 0 ? 1.0F : -1.0F;
				final float fy = (corner & 2) != 0 ? 1.0F : -1.0F;
				final float fz = (corner & 4) != 0 ? 1.0F : -1.0F;
				corners[corner * 3] = center.x + fx * ax.x + fy * ay.x + fz * az.x;
				corners[corner * 3 + 1] = center.y + fx * ax.y + fy * ay.y + fz * az.y;
				corners[corner * 3 + 2] = center.z + fx * ax.z + fy * ay.z + fz * az.z;
			}
			if (this.blendTile[i] == 0 || !this.project(i, corners, view, us, vs, colors, lights)) {
				java.util.Arrays.fill(us, whiteU);
				java.util.Arrays.fill(vs, whiteV);
				java.util.Arrays.fill(colors, this.blendColor[i]);
				java.util.Arrays.fill(lights, this.blendLight[i]);
			}
			for (int face = 0; face < 6; face++) {
				final int[] faceCorners = FACE_CORNERS[face];
				for (int k = 0; k < 4; k++) {
					final int corner = faceCorners[k];
					buffer.addVertex(corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2], colors[corner], us[corner], vs[corner], overlay,
						lights[corner], 0.0F, 1.0F, 0.0F);
				}
			}
		}
	}

	/**
	 * Where each corner of cube {@code i} lands on the block side behind it, along the camera's line of sight (corners are
	 * camera-relative), as places on its tile, with the color and light the game gives that spot (its smooth lighting,
	 * spread across the side); false if the side is seen edge-on from here (draw it flat then).
	 */
	private boolean project(final int i, final float[] corners, final com.jaymospowers.client.power.nanite.look.ChameleonLook.View view, final float[] us, final float[] vs,
		final int[] colors, final int[] lights) {
		final int side = this.blendSide[i];
		final int axis = side / 2;
		final int a = axis == 0 ? 1 : 0;
		final int b = axis == 2 ? 1 : 2;
		final double[] camera = {view.x(), view.y(), view.z()};
		final int[] block = {this.blendBlock[i * 3], this.blendBlock[i * 3 + 1], this.blendBlock[i * 3 + 2]};
		final float plane = (float) (block[axis] + this.blendPlane[i] - camera[axis]);
		final int k = i * 4;
		final float offsetA = (float) (camera[a] - block[a]);
		final float offsetB = (float) (camera[b] - block[b]);
		final int tile = this.blendTile[i];
		for (int c = 0; c < 8; c++) {
			final float along = corners[c * 3 + axis];
			if (Math.abs(along) < 1.0E-5F) {
				return false;
			}
			final float t = plane / along;
			if (t <= 0.0F) {
				return false;
			}
			final float la = Mth.clamp(corners[c * 3 + a] * t + offsetA, 0.001F, 0.999F);
			final float lb = Mth.clamp(corners[c * 3 + b] * t + offsetB, 0.001F, 0.999F);
			us[c] = com.jaymospowers.client.power.nanite.look.BlendTiles.u(tile, la);
			vs[c] = com.jaymospowers.client.power.nanite.look.BlendTiles.v(tile, lb);
			// the side's corners, mixed by how near this spot is to each
			final float w00 = (1.0F - la) * (1.0F - lb);
			final float w10 = la * (1.0F - lb);
			final float w01 = (1.0F - la) * lb;
			final float w11 = la * lb;
			final float bright = this.blendCornerShade[k] * w00 + this.blendCornerShade[k + 1] * w10 + this.blendCornerShade[k + 2] * w01
				+ this.blendCornerShade[k + 3] * w11;
			colors[c] = net.minecraft.util.ARGB.colorFromFloat(1.0F, bright, bright, bright);
			final int l00 = this.blendCornerLight[k];
			final int l10 = this.blendCornerLight[k + 1];
			final int l01 = this.blendCornerLight[k + 2];
			final int l11 = this.blendCornerLight[k + 3];
			final float blockLight = (l00 & 0xFF) * w00 + (l10 & 0xFF) * w10 + (l01 & 0xFF) * w01 + (l11 & 0xFF) * w11;
			final float skyLight = (l00 >> 16 & 0xFF) * w00 + (l10 >> 16 & 0xFF) * w10 + (l01 >> 16 & 0xFF) * w01 + (l11 >> 16 & 0xFF) * w11;
			lights[c] = net.minecraft.util.LightCoordsUtil.smoothPack(Math.round(blockLight), Math.round(skyLight));
		}
		return true;
	}

	/**
	 * Draws the cubes that still wear this layer's texture (the skin, or one armor piece).
	 * {@code halfU}/{@code halfV}: half an original pixel, if the texture is a tiled copy (else 0).
	 */
	public void drawLayer(
		final int layerIndex, final PoseStack.Pose root, final VertexConsumer buffer, final int light, final int overlay, final int color,
		final float ticks, final float halfU, final float halfV, final boolean hideBlended
	) {
		this.draw(root, buffer, light, overlay, color, ticks, layerIndex, halfU, halfV, hideBlended);
		this.drawCores(layerIndex, root, buffer, light, overlay, color, hideBlended);
	}

	/** Draws the cubes that have taken on the form's own colors (a block disguise), on a plain white (or plain tile) texture. */
	public void drawFormColors(final PoseStack.Pose root, final VertexConsumer buffer, final int light, final int overlay, final float ticks, final boolean tiled) {
		this.draw(root, buffer, light, overlay, -1, ticks, ONLY_FORM_COLORS, tiled ? 0.5F : 0.0F, tiled ? 0.5F : 0.0F, false);
	}

	/** Every cube in one flat color (for the glowing outline). */
	public void drawEveryCube(final PoseStack.Pose root, final VertexConsumer buffer, final int light, final int overlay, final int color, final float ticks) {
		this.draw(root, buffer, light, overlay, color, ticks, EVERY_CUBE, 0.0F, 0.0F, false);
	}

	private static final int[][] FACE_CORNERS = {
		{0, 4, 6, 2}, {5, 1, 3, 7}, {5, 4, 0, 1}, {3, 2, 6, 7}, {1, 0, 2, 3}, {4, 5, 7, 6}
	};

	/** Where a cube is this frame (camera space) and its three half-axes, worked out the same way for the cubes and their light. */
	private boolean place(
		final int i, final Matrix4f m, final float grow, final Quaternionf q, final Vector3f center,
		final Vector3f ax, final Vector3f ay, final Vector3f az
	) {
		if (this.splitOff(i)) {
			return false; // off with the decoy
		}
		final int p = i * 3;
		final float fused = this.fused(i);
		final float fill = (NanoSettings.cubeFill + (1.0F - NanoSettings.cubeFill) * fused) * grow;
		final float sx = this.size[p] * fill * this.shrink;
		final float sy = this.size[p + 1] * fill * this.shrink;
		final float sz = this.size[p + 2] * fill * this.shrink;
		if (sx < 1.0E-4F || sy < 1.0E-4F || sz < 1.0E-4F) {
			return false; // shrunk away (not needed by this form)
		}
		q.set(this.rot[i * 4], this.rot[i * 4 + 1], this.rot[i * 4 + 2], this.rot[i * 4 + 3]);
		q.transform(sx, 0.0F, 0.0F, ax);
		q.transform(0.0F, sy, 0.0F, ay);
		q.transform(0.0F, 0.0F, sz, az);
		m.transformDirection(ax);
		m.transformDirection(ay);
		m.transformDirection(az);
		m.transformPosition(this.pos[p], this.pos[p + 1], this.pos[p + 2], center);
		return true;
	}

	/**
	 * How far this cube has fused with its neighbours (0 to 1, see {@link #FUSE_TIME}): never while the body is falling apart,
	 * scattered as a swarm, or thinned out by a decoy.
	 */
	private float fused(final int i) {
		if (this.dying || this.form == NanoForm.SWARM || this.thin > 0.0F) {
			return 0.0F;
		}
		return smooth((this.time - this.releaseAt[i] - LOCK_START - LOCK_LENGTH) / FUSE_TIME);
	}

	private void draw(
		final PoseStack.Pose root, final VertexConsumer buffer, final int light, final int overlay, final int color,
		final float ticks, final int which, final float halfU, final float halfV, final boolean hideBlended
	) {
		final Matrix4f m = root.pose();
		final boolean shimmer = NanoSettings.shimmer;
		final Quaternionf q = new Quaternionf();
		final Vector3f ax = new Vector3f();
		final Vector3f ay = new Vector3f();
		final Vector3f az = new Vector3f();
		final Vector3f nx = new Vector3f();
		final Vector3f ny = new Vector3f();
		final Vector3f nz = new Vector3f();
		final Vector3f center = new Vector3f();
		final float[] corners = new float[24];
		final float[] normals = new float[18];

		for (int i = 0; i < this.n; i++) {
			if (which == ONLY_FORM_COLORS) {
				if (!this.usesFormColor[i]) {
					continue;
				}
			} else if (which != EVERY_CUBE && (this.usesFormColor[i] || this.layerOf[i] != which)) {
				continue;
			}
			if (hideBlended && this.blended[i]) {
				continue; // blended in: drawn in the colors of what's behind it instead
			}
			if (!this.place(i, m, 1.0F, q, center, ax, ay, az)) {
				continue;
			}
			// Light comes from the face directions.
			nx.set(ax).normalize();
			ny.set(ay).normalize();
			nz.set(az).normalize();
			setFaceNormals(normals, 0, nx);
			setFaceNormals(normals, 1, ny);
			setFaceNormals(normals, 2, nz);
			for (int corner = 0; corner < 8; corner++) {
				final float fx = (corner & 1) != 0 ? 1.0F : -1.0F;
				final float fy = (corner & 2) != 0 ? 1.0F : -1.0F;
				final float fz = (corner & 4) != 0 ? 1.0F : -1.0F;
				corners[corner * 3] = center.x + fx * ax.x + fy * ay.x + fz * az.x;
				corners[corner * 3 + 1] = center.y + fx * ax.y + fy * ay.y + fz * az.y;
				corners[corner * 3 + 2] = center.z + fx * ax.z + fy * ay.z + fz * az.z;
			}
			// Body cubes point "y" down (like the model); form cubes point it up. Tiles keep their bright edge on top either way.
			final boolean upsideDown = ay.y > 0.0F;

			// (a fused cube is part of a solid surface: no shimmer of its own)
			final float bright = (shimmer && this.fused(i) < 0.5F ? 0.9F + 0.1F * Mth.sin(ticks * 0.071F + this.phase[i] * 2.3F) : 1.0F) * this.dim;
			final boolean formPass = which == ONLY_FORM_COLORS;
			for (int face = 0; face < 6; face++) {
				final int faceColor = formPass ? shade(this.formColor[i * 6 + face], bright) : shade(color, which == EVERY_CUBE ? 1.0F : bright);
				final float u = formPass || which == EVERY_CUBE ? 0.5F : this.uv[i * 12 + face * 2];
				final float v = formPass || which == EVERY_CUBE ? 0.5F : this.uv[i * 12 + face * 2 + 1];
				final float fnx = normals[face * 3];
				final float fny = normals[face * 3 + 1];
				final float fnz = normals[face * 3 + 2];
				final int[] faceCorners = FACE_CORNERS[face];
				for (int k = 0; k < 4; k++) {
					final int corner = faceCorners[k];
					final float cu = halfU > 0.0F ? (k == 0 || k == 3 ? u - halfU : u + halfU) : u;
					final float cv = halfV > 0.0F ? ((k < 2) != upsideDown ? v - halfV : v + halfV) : v;
					buffer.addVertex(
						corners[corner * 3], corners[corner * 3 + 1], corners[corner * 3 + 2],
						faceColor, cu, cv, overlay, light, fnx, fny, fnz
					);
				}
			}
		}
	}

	/** The dark insides of the body, behind the cubes (so you can't see through the gaps, and holes show the glow). */
	private void drawCores(final int layerIndex, final PoseStack.Pose root, final VertexConsumer buffer, final int light, final int overlay, final int color,
		final boolean hideBlended) {
		if (this.coreShow < 0.01F) {
			return;
		}
		// blending in: the dark insides would show between the cubes, so they go too (up to where the blending has got)
		final float blendHeight = hideBlended && this.anyBlended ? (this.blend * 1.2F - 0.1F) * 1.9F : -1.0F;
		final Matrix4f m = root.pose();
		final Vector3f c = new Vector3f();
		final Vector3f[] axis = {new Vector3f(), new Vector3f(), new Vector3f()};
		final float[] normals = new float[18];
		final int a = color >>> 24;
		final int dark = (a << 24)
			| ((int) (((color >> 16) & 0xFF) * CORE_SHADE) << 16)
			| ((int) (((color >> 8) & 0xFF) * CORE_SHADE) << 8)
			| (int) ((color & 0xFF) * CORE_SHADE);
		for (int k = 0; k < this.coreN; k++) {
			if (this.coreLayer[k] != layerIndex || this.time < this.coreAt[k] || this.time < this.coreOpenUntil[k]) {
				continue;
			}
			final int b = k * 12;
			if (this.coreBox[b + 1] < blendHeight) {
				continue;
			}
			m.transformPosition(this.coreBox[b], this.coreBox[b + 1], this.coreBox[b + 2], c);
			for (int j = 0; j < 3; j++) {
				m.transformDirection(this.coreBox[b + 3 + j * 3], this.coreBox[b + 4 + j * 3], this.coreBox[b + 5 + j * 3], axis[j]);
				axis[j].mul(this.coreShow);
			}
			setFaceNormals(normals, 0, new Vector3f(axis[0]).normalize());
			setFaceNormals(normals, 1, new Vector3f(axis[1]).normalize());
			setFaceNormals(normals, 2, new Vector3f(axis[2]).normalize());
			for (int face = 0; face < 6; face++) {
				for (int corner : FACE_CORNERS[face]) {
					final float fx = (corner & 1) != 0 ? 1.0F : -1.0F;
					final float fy = (corner & 2) != 0 ? 1.0F : -1.0F;
					final float fz = (corner & 4) != 0 ? 1.0F : -1.0F;
					buffer.addVertex(
						c.x + fx * axis[0].x + fy * axis[1].x + fz * axis[2].x,
						c.y + fx * axis[0].y + fy * axis[1].y + fz * axis[2].y,
						c.z + fx * axis[0].z + fy * axis[1].z + fz * axis[2].z,
						dark, this.coreUv[k * 2], this.coreUv[k * 2 + 1], overlay, light,
						normals[face * 3], normals[face * 3 + 1], normals[face * 3 + 2]
					);
				}
			}
		}
	}

	/** Anything to light up right now (so the glow pass can be skipped when there's nothing). */
	public boolean anyLight() {
		return NanoSettings.glow;
	}

	/**
	 * The nanites' light, drawn on top of everything else of this player (added, like light):
	 * flaring cubes and their streaks, the glowing cores, the sweeping band, sparks, shockwaves and trails.
	 */
	public void drawGlow(final PoseStack.Pose root, final VertexConsumer buffer, final float ticks, final boolean hideBlended,
		final com.jaymospowers.client.power.nanite.look.KineticLook.Charge kinetic) {
		final Matrix4f m = root.pose();
		// kinetic charge: the light turns violet and brighter as it fills (pulsing once it's full), cubes here and there
		// crackle with it, and letting it out flashes the whole body
		final float charge = kinetic.charge();
		final float flash = kinetic.flash();
		final float violet = charge > 0.0F || flash > 0.0F ? Math.min(1.0F, 0.35F + 0.65F * charge + flash) : 0.0F;
		// a lava shell up (see LavaShellLook): every cube glows hot, molten light between them
		final int light = this.shellHeat > 0.0F ? com.jaymospowers.client.power.nanite.look.LavaShellLook.MOLTEN : this.wild >= 0 ? this.wild
			: this.suitTint != 0 ? this.suitLight : com.jaymospowers.power.nanite.form.SuitColors.OWN_LIGHTS;
		// made of the suit: its lines of light glow once the cubes have settled (black lights don't shine)
		final boolean lines = this.suitTint != 0 && light != 0 && this.time > this.latestRelease + LOCK_START;
		final float seconds = ticks / 20.0F;
		final float chargePulse = charge >= 1.0F ? 0.75F + 0.25F * Mth.sin(seconds * Mth.TWO_PI * 1.6F) : 1.0F;
		final float crackleRate = 1.2F + 2.4F * charge;
		final float crackleOn = 0.09F * charge;
		final Quaternionf q = new Quaternionf();
		final Vector3f ax = new Vector3f();
		final Vector3f ay = new Vector3f();
		final Vector3f az = new Vector3f();
		final Vector3f center = new Vector3f();
		final Vector3f tail = new Vector3f();
		final float[] axes = new float[9];
		final boolean scanning = this.time >= this.scanStart && this.time <= this.scanStart + this.scanTime;

		for (int i = 0; i < this.n; i++) {
			if (hideBlended && this.blended[i]) {
				continue;
			}
			final int p = i * 3;
			float flare = this.heat[i] + 0.45F * this.shellHeat;
			if (scanning) {
				flare += this.band(this.pos[p + 1]);
			}
			if (this.live != null && this.time > this.latestRelease) {
				flare += this.live.glow(i, this.time);
				if (lines && (this.liveColored == null || !this.liveColored[i])) {
					flare += this.live.lines(i, this.time);
				}
			}
			if (crackleOn > 0.0F) {
				final float t = seconds * crackleRate + (((i * 0x9E3779B1) >>> 16) & 1023) / 1024.0F;
				final float phase = t - (float) Math.floor(t);
				if (phase < crackleOn) {
					flare += 0.5F * charge * (1.0F - phase / crackleOn);
				}
			}
			if (flash > 0.0F) {
				flare += 0.6F * flash;
			}
			if (this.edge[i] > 0.0F && this.time > this.latestRelease + LOCK_START) {
				// a slow pulse runs out along the leading edges, from the nose to the tips
				final int spot = this.spotOf[i];
				final float out = spot >= 0 && this.shape != null ? Math.abs(this.shape.spots[spot * 3]) : 0.0F;
				flare += 0.3F + 0.15F * Mth.sin(this.time * 5.0F - out * 9.0F);
			}
			final float speed = (float) Math.sqrt(
				this.motion[p] * this.motion[p] + this.motion[p + 1] * this.motion[p + 1] + this.motion[p + 2] * this.motion[p + 2]
			);
			final boolean streak = speed > 4.5F && this.heat[i] > 0.2F && this.time > this.worldUntil + 0.3F;
			flare *= this.energyLight;
			if (flare < 0.03F && !streak) {
				continue;
			}
			if (!this.visible(i) || !this.place(i, m, 1.14F, q, center, ax, ay, az)) {
				continue;
			}
			if (flare >= 0.03F) {
				axes[0] = ax.x; axes[1] = ax.y; axes[2] = ax.z;
				axes[3] = ay.x; axes[4] = ay.y; axes[5] = ay.z;
				axes[6] = az.x; axes[7] = az.y; axes[8] = az.z;
				Glow.box(buffer, center.x, center.y, center.z, axes, Glow.color(flare * 0.8F, flare * 0.55F, violet, light));
			}
			if (streak) {
				// a short streak of light behind a cube that's flying fast (a glint, not a beam)
				final float length = Math.min(0.28F, speed * 0.022F);
				final float back = length / speed;
				m.transformPosition(
					this.pos[p] - this.motion[p] * back, this.pos[p + 1] - this.motion[p + 1] * back, this.pos[p + 2] - this.motion[p + 2] * back,
					tail
				);
				final float width = Math.max(ax.length(), Math.max(ay.length(), az.length())) * 1.6F;
				final int head = Glow.color(Math.min(1.0F, this.heat[i]) * 0.26F, 0.3F, violet, light);
				Glow.streak(buffer, center.x, center.y, center.z, tail.x, tail.y, tail.z, width, head, Glow.clear(head));
			}
		}

		// the cores' light, seen in the gaps (and through holes where cubes were knocked off); none where you've blended in
		final float blendHeight = hideBlended && this.anyBlended ? (this.blend * 1.2F - 0.1F) * 1.9F : -1.0F;
		if (this.coreShow > 0.01F) {
			final Vector3f c = new Vector3f();
			final Vector3f v = new Vector3f();
			final float strength = BodyGlow.REST * (0.84F + 0.16F * Mth.sin(ticks / 20.0F * (Mth.TWO_PI / 3.6F))) * (1.0F + this.coreFlare)
				+ 0.5F * charge * chargePulse + 1.4F * flash;
			final int color = Glow.color(strength * this.energyLight * this.coreShow, Math.max(Math.min(1.0F, this.coreFlare) * 0.4F, Math.min(1.0F, flash) * 0.8F), violet, light);
			for (int k = 0; k < this.coreN; k++) {
				final int b = k * 12;
				if (this.coreBox[b + 1] < blendHeight || this.time < this.coreAt[k] || this.time < this.coreOpenUntil[k]) {
					continue;
				}
				m.transformPosition(this.coreBox[b], this.coreBox[b + 1], this.coreBox[b + 2], c);
				for (int j = 0; j < 3; j++) {
					m.transformDirection(this.coreBox[b + 3 + j * 3], this.coreBox[b + 4 + j * 3], this.coreBox[b + 5 + j * 3], v);
					v.mul(this.coreShow * 1.004F);
					axes[j * 3] = v.x;
					axes[j * 3 + 1] = v.y;
					axes[j * 3 + 2] = v.z;
				}
				Glow.box(buffer, c.x, c.y, c.z, axes, color);
			}
		}

		this.sparks.draw(m, buffer);
	}

	/** Anything shed into the world right now (wisps, foam, spray)? */
	public boolean anyMotes() {
		return this.motes.any();
	}

	/** The tiny cubes shed into the world, as real little cubes (lit like the body). */
	public void drawMotes(final PoseStack.Pose root, final VertexConsumer buffer, final int light, final int overlay) {
		this.motes.draw(root, buffer, light, overlay);
	}

	/** Faces come in pairs per axis: -axis then +axis. */
	private static void setFaceNormals(final float[] normals, final int axis, final Vector3f direction) {
		final int minus = axis * 2 * 3;
		final int plus = minus + 3;
		normals[minus] = -direction.x;
		normals[minus + 1] = -direction.y;
		normals[minus + 2] = -direction.z;
		normals[plus] = direction.x;
		normals[plus + 1] = direction.y;
		normals[plus + 2] = direction.z;
	}

	private static int shade(final int color, final float bright) {
		if (bright >= 0.999F) {
			return color;
		}
		final int a = color >>> 24;
		final int r = (int) (((color >> 16) & 0xFF) * bright);
		final int g = (int) (((color >> 8) & 0xFF) * bright);
		final int b = (int) ((color & 0xFF) * bright);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}
}
