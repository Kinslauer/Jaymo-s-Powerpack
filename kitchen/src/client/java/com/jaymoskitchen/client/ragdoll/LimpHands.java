package com.jaymoskitchen.client.ragdoll;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * What a hand holds is placed by the arm as the layers find it, and that arm stands: a limp pose and a rise are only laid on the body
 * as it's drawn, later. So a sword hung in the air where the hand of someone standing would be. Here the body is posed for as long as
 * a hand of it is asked for ({@link #take}, {@link #give}), and what it holds lies on the ground rather than through it ({@link #lay}).
 * <p>
 * The render thread's own; drawing only. Nothing for a body that stands. The Dark Scythe has {@link ScytheHeld}.
 */
public final class LimpHands {
	private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg", "arms"};
	private static final ModelPart[] KEPT = new ModelPart[PARTS.length + 1];
	private static final float[] WAS = new float[KEPT.length * 9];
	private static final boolean[] SHOWN = new boolean[KEPT.length];
	/** How far over the ground it lies (blocks), and how near its holder it has to be drawn for there to be a ground. */
	private static final float OVER = 0.01F, NEAR = 4.0F;
	/** A thing that hangs straighter down than this (of its length, out to the side) is tipped away from the body. */
	private static final float STRAIGHT = 0.3F;
	/**
	 * A limp hand doesn't hold a blade up. With the grip no higher than this over the ground (blocks) what's in it lies flat along the ground, the
	 * tip down on it, and from there up to the second it comes round to how the hand has it.
	 */
	private static final float LIES = 0.35F, HELD = 0.8F;
	/** How much faster it falls with each tick, how fast at the most (radians a tick), and how much of what's left it goes in one. */
	private static final float FALLS = 0.1F, FASTEST = 0.5F, LEFT = 0.6F;
	/** The tip is no further down than this (radians). */
	private static final float DIPS = 0.5F;
	/** Ways it may lie (all round), how deep in the body it may be to stay as it lies (blocks), and what a turn of half round is worth of that. */
	private static final int WAYS = 24;
	private static final float TOUCHES = 0.03F, ROUND = 0.12F;
	/** Its far end is what's further from the grip than this (of its length). */
	private static final float ENDS = 0.8F;
	/** Not drawn for this long (ticks), it's as the hand has it. */
	private static final float FORGOTTEN = 5.0F;

	/** How what a hand holds was last drawn: a moment ago and now, and when. */
	private static final class Lain {
		private final Quaternionf before = new Quaternionf(), now = new Quaternionf();
		private float time = Float.NaN, since;
		/** How fast it turned (radians a tick), a moment ago and now. */
		private float went, goes;
		/** Which way along the ground it lies (radians), NaN as long as the hand has it. */
		private float way = Float.NaN;
		/** From the grip to its far end, and across it where it's thinnest, as the hand has them; of a thing with so many corners and so long. */
		private final Vector3f along = new Vector3f(), thin = new Vector3f();
		private int corners = -1;
		private float length;
	}

	private static final Map<SteadyLimbs, Lain[]> LAIN = new WeakHashMap<>();

	/** The body it mustn't lie in, as it's drawn: for each of these a line (from and to, blocks, as the corners' own space has them) and how thick it is round that. */
	private static final float[][] LINES = {{0, 0, -4, 0, 0, -4, 0, 4}, {1, -2, 1, 0, -2, 11, 0, 2}, {1, 2, 1, 0, 2, 11, 0, 2}, {4, 0, 1, 0, 0, 11, 0, 2}, {5, 0, 1, 0, 0, 11, 0, 2}};
	static final float[] BODY = new float[LINES.length * 7];
	static int lines;

	/** The corners of what is held, from the grip (blocks). */
	private static float[] corners = new float[3 * 64];
	private static int count;
	private static final Matrix4f AT = new Matrix4f();
	private static final Vector3f CORNER = new Vector3f();
	private static final Consumer<Vector3fc> ADD = LimpHands::add;

	private LimpHands() {
	}

	/** Before a hand is asked for: whether {@code model} is posed as it will be drawn until {@link #give}. */
	public static boolean take(Model<?> model, EntityRenderState state, ItemStack stack) {
		RagdollPose limp = state.getData(RagdollPose.KEY);
		if (limp == null && state.getData(RisePose.KEY) == null || stack.isEmpty() || ScytheHeld.is(stack) || PackRig.of(model)) {
			return false;
		}
		ModelPart root = model.root();
		if (!root.hasChild("right_arm") || !root.hasChild("left_arm")) {
			return false;
		}
		for (int i = 0; i < KEPT.length; i++) {
			ModelPart part = i == PARTS.length ? root : root.hasChild(PARTS[i]) ? root.getChild(PARTS[i]) : null;
			KEPT[i] = part;
			if (part != null) {
				int at = i * 9;
				WAS[at] = part.x;
				WAS[at + 1] = part.y;
				WAS[at + 2] = part.z;
				WAS[at + 3] = part.xRot;
				WAS[at + 4] = part.yRot;
				WAS[at + 5] = part.zRot;
				WAS[at + 6] = part.xScale;
				WAS[at + 7] = part.yScale;
				WAS[at + 8] = part.zScale;
				SHOWN[i] = part.visible;
			}
		}
		if (limp != null) {
			RagdollPose.apply(model, state);
		}
		RisePose.apply(model, state);
		lines = 0;
		return true;
	}

	/** After {@link #take}: where the body lies, {@code pose} being as its model is drawn. */
	public static void body(Model<?> model, PoseStack pose) {
		ModelPart root = model.root();
		int used = Scratch.open();
		try {
			Matrix4f at = Scratch.mat(pose.last().pose()), part = Scratch.mat();
			posed(at, root);
			for (float[] line : LINES) {
				ModelPart of = KEPT[(int) line[0]];
				if (of == null || !of.visible) {
					continue;
				}
				posed(part.set(at), of);
				int n = lines * 7;
				for (int i = 0; i < 2; i++) {
					part.transformPosition(CORNER.set(line[1 + i * 3], line[2 + i * 3], line[3 + i * 3]).div(16.0F));
					BODY[n + i * 3] = CORNER.x;
					BODY[n + i * 3 + 1] = CORNER.y;
					BODY[n + i * 3 + 2] = CORNER.z;
				}
				BODY[n + 6] = line[7] / 16.0F * part.getScale(CORNER).x();
				lines++;
			}
		} finally {
			Scratch.close(used);
		}
	}

	private static void posed(Matrix4f at, ModelPart part) {
		at.translate(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F).rotateZYX(part.zRot, part.yRot, part.xRot).scale(part.xScale, part.yScale, part.zScale);
	}

	/** The body as it was before {@link #take}. */
	public static void give(Model<?> model) {
		LimbSplitter.rest(model.root());
		for (int i = 0; i < KEPT.length; i++) {
			ModelPart part = KEPT[i];
			KEPT[i] = null;
			if (part != null) {
				int at = i * 9;
				part.x = WAS[at];
				part.y = WAS[at + 1];
				part.z = WAS[at + 2];
				part.xRot = WAS[at + 3];
				part.yRot = WAS[at + 4];
				part.zRot = WAS[at + 5];
				part.xScale = WAS[at + 6];
				part.yScale = WAS[at + 7];
				part.zScale = WAS[at + 8];
				part.visible = SHOWN[i];
			}
		}
	}

	/** What {@code state}'s body held in that hand as it was last drawn, moved on to now; null for a body nobody keeps anything of. */
	private static @Nullable Lain lain(EntityRenderState state, @Nullable RagdollPose limp, RisePose.@Nullable Frame rise, boolean right, Quaternionf hand) {
		SteadyLimbs body = rise != null ? rise.steady() : limp.steady;
		if (body == null) {
			return null;
		}
		Lain[] both = LAIN.get(body);
		if (both == null) {
			LAIN.put(body, both = new Lain[] {new Lain(), new Lain()});
		}
		Lain lain = both[right ? 0 : 1];
		float gone = state.ageInTicks - lain.time;
		if (!(gone >= 0.0F && gone < FORGOTTEN)) {
			lain.now.set(hand);
			lain.goes = 0.0F;
			lain.way = Float.NaN;
			gone = 1.0F;
		}
		if (gone > 0.0F) {
			lain.before.set(lain.now);
			lain.went = lain.goes;
			lain.since = gone;
			lain.time = state.ageInTicks;
		}
		return lain;
	}

	/** Right before {@code item} is drawn, its grip at the middle of {@code pose}: turned about the grip so that it lies on the ground, and doesn't follow each twist of the hand there. */
	public static void lay(EntityRenderState state, ItemStackRenderState item, ItemStack stack, boolean right, PoseStack pose) {
		RagdollPose limp = state.getData(RagdollPose.KEY);
		RisePose.Frame rise = state.getData(RisePose.KEY);
		if (limp == null && rise == null || ScytheHeld.is(stack)) {
			return;
		}
		Matrix4f at = pose.last().pose();
		Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		float x = at.m30(), y = at.m31(), z = at.m32(), outX = x - (float) (state.x - eye.x), outZ = z - (float) (state.z - eye.z), floor = (float) (state.y - eye.y) + OVER;
		// (drawn elsewhere than in the world, a picture of a body has no ground)
		if (Math.abs(outX) > NEAR || Math.abs(outZ) > NEAR || Math.abs(y - floor) > NEAR) {
			return;
		}
		// (a hand that lies lower than the body stands, over an edge or down a slope, has its own ground)
		float least = Math.min(0.0F, floor - y);
		count = 0;
		AT.set(at).setTranslation(0.0F, 0.0F, 0.0F);
		item.visitExtents(ADD);
		int used = Scratch.open();
		try {
			Quaternionf turn = Scratch.turn(), hand = at.getNormalizedRotation(Scratch.turn()), by = Scratch.turn();
			Lain lain = lain(state, limp, rise, right, hand);
			float longest = longest(), high = y - floor, out = (float) Math.sqrt(outX * outX + outZ * outZ);
			outX = out > 1.0E-3F ? outX / out : 1.0F;
			outZ = out > 1.0E-3F ? outZ / out : 0.0F;
			if (lain != null && longest > 1.0E-3F) {
				float lies = 1.0F - BalanceDraw.smooth((high - LIES) / (HELD - LIES));
				Quaternionf to = Scratch.turn(hand);
				if (lies > 0.0F) {
					flat(lain, hand, longest, x, y, z, high, outX, outZ, to);
					by.set(hand).slerp(to, lies);
					to.set(by);
				} else {
					lain.way = Float.NaN;
				}
				float off = 2.0F * (float) Math.acos(Math.min(Math.abs(lain.before.dot(to)), 1.0F));
				float most = Math.min(Math.min(lain.went + FALLS * lain.since, FASTEST), Math.max(off / lain.since * LEFT, FALLS)) * lain.since;
				if (off > most) {
					by.set(lain.before).slerp(to, most / off);
					to.set(by);
				}
				lain.goes = Math.min(off, most) / lain.since;
				lain.now.set(to).normalize();
				turn.set(to).mul(by.set(hand).conjugate()).normalize();
				turned(turn);
			}
			// (its tip comes up out of the ground; what's nearer the hand lifts it a little off that, or a guard would hold the blade up)
			int tip = end(longest * ENDS, -1.0F);
			if (tip >= 0 && corners[tip + 1] < least) {
				float length = length(tip);
				tip(by, tip, outX, outZ, (float) (Math.asin(Mth.clamp(least / length, -1.0F, 1.0F)) - Math.asin(Mth.clamp(corners[tip + 1] / length, -1.0F, 1.0F))));
				turn.premul(by);
				turned(by);
				if (lain != null) {
					lain.now.premul(by).normalize();
				}
			}
			int lowest = end(0.0F, -1.0F);
			float low = lowest < 0 ? 0.0F : corners[lowest + 1] - least;
			if (Math.abs(turn.w) < 1.0F || low < 0.0F) {
				AT.translationRotate(x, y - Math.min(0.0F, low), z, turn).translate(-x, -y, -z).mul(at, at);
				pose.last().normal().rotateLocal(turn);
			}
		} finally {
			Scratch.close(used);
		}
	}

	/** {@code to}: what the hand, turned {@code hand}, holds when that lies flat on the ground {@code high} under the grip, along {@link Lain#way}. */
	private static void flat(Lain lain, Quaternionf hand, float longest, float x, float y, float z, float high, float outX, float outZ, Quaternionf to) {
		if (lain.corners != count || Math.abs(lain.length - longest) > 0.01F * longest) {
			shape(lain, hand, longest);
		}
		Vector3f along = lain.now.transform(Scratch.vec(lain.along));
		if (Float.isNaN(lain.way)) {
			// (one that stands on end falls away from the body)
			float away = Math.max(0.0F, STRAIGHT - (float) Math.sqrt(along.x * along.x + along.z * along.z));
			lain.way = (float) Math.atan2(along.z + outZ * away, along.x + outX * away);
		}
		float dips = (float) Math.asin(Mth.clamp(high / longest, -1.0F, 1.0F));
		dips = Math.min(dips, DIPS);
		if (in(lain.way, longest, x, y, z, dips) > TOUCHES) {
			float best = Float.MAX_VALUE, from = lain.way;
			for (int i = 0; i < WAYS; i++) {
				float turn = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * Mth.TWO_PI / WAYS, in = in(from + turn, longest, x, y, z, dips) + Math.abs(turn) / Mth.PI * ROUND;
				if (in < best) {
					best = in;
					lain.way = from + turn;
				}
			}
		}
		float cos = (float) Math.cos(dips), sin = (float) Math.sin(dips), wayX = (float) Math.cos(lain.way), wayZ = (float) Math.sin(lain.way);
		Vector3f down = Scratch.vec(wayX * cos, -sin, wayZ * cos), up = Scratch.vec(wayX * sin, cos, wayZ * sin);
		// (from how it is now, the shortest way round to lie on the one or the other of its flat sides)
		Quaternionf by = Scratch.turn().rotationTo(along, down);
		Vector3f thin = by.transform(lain.now.transform(Scratch.vec(lain.thin)));
		if (thin.dot(up) < 0.0F) {
			up.negate();
		}
		float over = (float) Math.atan2(Scratch.vec(thin).cross(up).dot(down), thin.dot(up));
		to.set(Scratch.turn().rotationAxis(over, down)).mul(by).mul(lain.now).normalize();
	}

	/** How deep in the body a thing so long lies {@code way} along the ground, all its length counted (blocks). */
	private static float in(float way, float longest, float x, float y, float z, float dips) {
		float cos = (float) Math.cos(dips), dx = (float) Math.cos(way) * cos * longest, dy = -(float) Math.sin(dips) * longest, dz = (float) Math.sin(way) * cos * longest, in = 0.0F;
		for (int n = 0; n < lines * 7; n += 7) {
			float ax = BODY[n], ay = BODY[n + 1], az = BODY[n + 2], bx = BODY[n + 3] - ax, by = BODY[n + 4] - ay, bz = BODY[n + 5] - az, long2 = Math.max(1.0E-6F, bx * bx + by * by + bz * bz);
			for (int i = 2; i <= 8; i++) {
				float px = x + dx * i / 8.0F - ax, py = y + dy * i / 8.0F - ay, pz = z + dz * i / 8.0F - az, t = Mth.clamp((px * bx + py * by + pz * bz) / long2, 0.0F, 1.0F);
				px -= bx * t;
				py -= by * t;
				pz -= bz * t;
				in += Math.max(0.0F, BODY[n + 6] - (float) Math.sqrt(px * px + py * py + pz * pz));
			}
		}
		return in;
	}

	/** Finds which way the thing held is long and which way it's flat, once. */
	private static void shape(Lain lain, Quaternionf hand, float longest) {
		Vector3f along = lain.along.zero(), thin = lain.thin.zero();
		int far = end(longest * 0.999F, 1.0F);
		for (int c = 0; c < count; c += 3) {
			if (length(c) >= longest * ENDS && corners[c] * corners[far] + corners[c + 1] * corners[far + 1] + corners[c + 2] * corners[far + 2] > 0.0F) {
				along.add(corners[c], corners[c + 1], corners[c + 2]);
			}
		}
		along.normalize();
		Vector3f side = Math.abs(along.y) < 0.9F ? Scratch.vec(0.0F, 1.0F, 0.0F) : Scratch.vec(1.0F, 0.0F, 0.0F), across = Scratch.vec();
		side.cross(along).normalize();
		float least = Float.MAX_VALUE;
		for (int i = 0; i < WAYS; i++) {
			across.set(side).rotateAxis(Mth.PI * i / WAYS, along.x, along.y, along.z);
			float from = Float.MAX_VALUE, to = -Float.MAX_VALUE;
			for (int c = 0; c < count; c += 3) {
				float at = corners[c] * across.x + corners[c + 1] * across.y + corners[c + 2] * across.z;
				from = Math.min(from, at);
				to = Math.max(to, at);
			}
			if (to - from < least) {
				least = to - from;
				thin.set(across);
			}
		}
		Quaternionf back = Scratch.turn(hand).conjugate();
		back.transform(along);
		back.transform(thin);
		lain.corners = count;
		lain.length = longest;
	}

	private static void turned(Quaternionf by) {
		for (int c = 0; c < count; c += 3) {
			by.transform(CORNER.set(corners[c], corners[c + 1], corners[c + 2]));
			corners[c] = CORNER.x;
			corners[c + 1] = CORNER.y;
			corners[c + 2] = CORNER.z;
		}
	}

	private static void add(Vector3fc corner) {
		if (count + 3 > corners.length) {
			corners = Arrays.copyOf(corners, corners.length * 2);
		}
		AT.transformPosition(corner, CORNER);
		corners[count++] = CORNER.x;
		corners[count++] = CORNER.y;
		corners[count++] = CORNER.z;
	}

	/** The turn that lifts (or, less than nothing, lowers) corner {@code c} by {@code angle}, out to the side if it's straight over or under the grip. */
	private static void tip(Quaternionf by, int c, float outX, float outZ, float angle) {
		float cx = corners[c], cz = corners[c + 2], away = Math.max(0.0F, STRAIGHT * length(c) - (float) Math.sqrt(cx * cx + cz * cz));
		float fx = cx + outX * away, fz = cz + outZ * away, f = (float) Math.sqrt(fx * fx + fz * fz);
		if (f < 1.0E-5F) {
			by.identity();
		} else {
			by.rotationAxis(angle, -fz / f, 0.0F, fx / f);
		}
	}

	/** How far corner {@code c} is from the grip (blocks). */
	private static float length(int c) {
		return (float) Math.sqrt(corners[c] * corners[c] + corners[c + 1] * corners[c + 1] + corners[c + 2] * corners[c + 2]);
	}

	/** How far its furthest corner is. */
	private static float longest() {
		float most = 0.0F;
		for (int c = 0; c < count; c += 3) {
			most = Math.max(most, length(c));
		}
		return most;
	}

	/** Of the corners at least so {@code far} from the grip, the highest ({@code way} 1) or the lowest (-1); -1 for none. */
	private static int end(float far, float way) {
		int at = -1;
		for (int c = 0; c < count; c += 3) {
			if ((at < 0 || corners[c + 1] * way > corners[at + 1] * way) && length(c) >= far) {
				at = c;
			}
		}
		return at;
	}
}
