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
	private static final int TRIES = 8;
	/**
	 * A limp hand doesn't wield what's in it: on the ground that stays as it lies, however the arm twists over it. It comes round to how the hand
	 * would have it by this much in a tick with the grip on the ground, and by this much with that so high over it (radians; blocks).
	 */
	private static final float LYING = 0.05F, LIFTED = 0.52F, HIGH = 0.9F;
	/** With the grip nearer to the ground than this (blocks) it falls flat, by so much in a tick at the most (radians). */
	private static final float FALLS_FROM = 0.45F, FALLS = 0.15F;
	/** What's no further from the grip than this, of its length, doesn't tip it: a pommel or a guard on the ground holds it up a little instead. And it's never turned by more than so much in a tick (radians). */
	private static final float SHORT = 0.35F, GOES = 0.6F;
	/** Its ends are what's further from the grip than this (of its length). */
	private static final float ENDS = 0.8F;
	/** Not drawn for this long (ticks), it's as the hand has it. */
	private static final float FORGOTTEN = 5.0F;

	/** How what a hand holds was last drawn: a moment ago and now, and when. */
	private static final class Lain {
		private final Quaternionf before = new Quaternionf(), now = new Quaternionf();
		private float time = Float.NaN, since;
	}

	private static final Map<SteadyLimbs, Lain[]> LAIN = new WeakHashMap<>();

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
		return true;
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
			gone = 1.0F;
		}
		if (gone > 0.0F) {
			lain.before.set(lain.now);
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
			Quaternionf turn = Scratch.turn(), by = Scratch.turn(), best = Scratch.turn(), hand = at.getNormalizedRotation(Scratch.turn());
			Lain lain = lain(state, limp, rise, right, hand);
			float longest = longest(), goes = Float.MAX_VALUE;
			if (lain != null) {
				float high = Mth.clamp((y - floor) / HIGH, 0.0F, 1.0F), most = Mth.lerp(high * high * (3.0F - 2.0F * high), LYING, LIFTED) * lain.since;
				float off = 2.0F * (float) Math.acos(Math.min(Math.abs(lain.before.dot(hand)), 1.0F));
				if (off > most) {
					turn.set(lain.before).slerp(hand, most / off).mul(by.set(hand).conjugate()).normalize();
					turned(turn);
				}
				goes = Math.max(most, GOES * lain.since);
			}
			float over = -Float.MAX_VALUE;
			float out = (float) Math.sqrt(outX * outX + outZ * outZ), low = 0.0F;
			outX = out > 1.0E-3F ? outX / out : 1.0F;
			outZ = out > 1.0E-3F ? outZ / out : 0.0F;
			float falls = lain == null ? 0.0F : FALLS * lain.since * (1.0F - BalanceDraw.smooth((y - floor) / FALLS_FROM));
			int end = falls > 0.0F ? end(longest * ENDS, 1.0F) : -1;
			if (end >= 0 && corners[end + 1] > 0.0F) {
				tip(by, end, outX, outZ, -Math.min(falls, (float) Math.asin(Mth.clamp(corners[end + 1] / length(end), 0.0F, 1.0F))));
				turn.premul(by);
				turned(by);
			}
			for (int i = 0; i <= TRIES; i++) {
				int lowest = end(longest * SHORT, -1.0F);
				low = lowest < 0 ? 0.0F : corners[lowest + 1] - least;
				if (low > over) {
					over = low;
					best.set(turn);
				}
				if (low >= -1.0E-4F || i == TRIES) {
					break;
				}
				float length = length(lowest);
				if (length < 1.0E-5F) {
					break;
				}
				tip(by, lowest, outX, outZ, (float) (Math.asin(Mth.clamp(least / length, -1.0F, 1.0F)) - Math.asin(Mth.clamp(corners[lowest + 1] / length, -1.0F, 1.0F))));
				turn.premul(by);
				turned(by);
			}
			// (one that can't lie clear at both ends lies as well as it can, and only then a little over the hand)
			turned(by.set(best).mul(turn.conjugate()));
			turn.set(best);
			if (lain != null) {
				float off = 2.0F * (float) Math.acos(Math.min(Math.abs(by.set(turn).mul(hand).normalize().dot(lain.before)), 1.0F));
				if (off > goes) {
					// (that isn't all done in one go: it's lifted clear meanwhile)
					best.set(lain.before).slerp(by, goes / off).mul(by.set(hand).conjugate()).normalize();
					turned(by.set(best).mul(turn.conjugate()));
					turn.set(best);
				}
			}
			int lowest = end(0.0F, -1.0F);
			low = lowest < 0 ? 0.0F : corners[lowest + 1] - least;
			if (lain != null) {
				lain.now.set(turn).mul(hand).normalize();
			}
			if (Math.abs(turn.w) < 1.0F || low < 0.0F) {
				AT.translationRotate(x, y - Math.min(0.0F, low), z, turn).translate(-x, -y, -z).mul(at, at);
				pose.last().normal().rotateLocal(turn);
			}
		} finally {
			Scratch.close(used);
		}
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
