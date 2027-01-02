package com.jaymospowers.client.fight;

import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.mixin.ItemLayerAccessor;
import com.jaymospowers.client.mixin.ItemStateLayersAccessor;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.fight.anim.BodyRig;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * How a shield on the arm is drawn: raised, lowered and moved from one stance to another without a jump, clear of the body,
 * and with the fighter's own blade beside it instead of through it.
 * <ul>
 * <li><b>The arm</b> ({@link #arm}) has one pose behind a raised shield and another with the shield down, and the switch is at
 * once. What the last drawn pose was away from the new one fades over {@link #TICKS}.
 * Before that it's swung out of the chest and the head, if it's in them ({@link ArmClear}).</li>
 * <li><b>The shield in the hand</b> ({@link #turned}) has two holds of its own, one for blocking, and the game changes them
 * at once as well: it turns from one to the other over the same time, about its handle.</li>
 * <li><b>The body</b> ({@link #offBody}): the handle sticks out of the inside of the arm, so the shield is carried just that much further out.</li>
 * <li><b>The blade</b> ({@link #besideShield}): turned in the fist, the shortest way past the shield and the body behind it.</li>
 * </ul>
 * Drawing only: what a shield stops ({@link Shields}) and where a blow lands (the server's own {@link BodyRig}) never look here.
 */
final class ShieldDraw {
	/** How long the arm and the shield take from one hold to the next (ticks). */
	static final float TICKS = 4.0F;
	/** Not seen for this long (ticks), a body starts afresh. */
	private static final float LOST = 3.0F;
	private static final int MOST = 256;
	/** This deep (pixels) touches and no more. */
	private static final float GRAZE = 0.2F;
	/** The furthest a shield is moved out in the hand (pixels), and how finely that's looked for. */
	private static final float OUT = 3.0F, STEP = 0.25F;
	/** The furthest a blade is turned aside, how finely that's looked for (degrees), and to how many sides. */
	private static final int ASIDE = 60, LOOK = 4, WAYS = 12;
	/** What a pixel of a blade in something is worth in degrees of turning it, and a degree to another side than it had. */
	private static final float DEEP = 40.0F, OTHER = 0.5F;
	/** How much thicker the shield's plate is taken to be for that (pixels). */
	private static final float THROUGH = 10.0F;
	/** How long the blade takes to most of a new turn (ticks). */
	private static final float FOLLOW = 0.45F;
	/** Half a blade's width and its thickness, and where past the grip it's clear of the fist (pixels). */
	private static final float WIDE = 1.4F, THICK = 0.45F, FIST = 3.0F;
	/** The game's shield, a plate and a handle, and a chest: least x, y, z, most x, y, z (pixels). */
	static final float[] PLATE = {-6, -11, -2, 6, 11, -1}, HANDLE = {-1, -3, -1, 1, 3, 5}, CHEST = {-4, 0, -2, 4, 12, 2}, HEAD = {-4, -8, -4, 4, 0, 4};

	/** A hold in the hand: whose transform it is, how the shield was drawn last, and how that was from it. */
	static final class Hold {
		@Nullable Object of;
		float seen = Float.NaN, since;
		final Matrix4f drawn = new Matrix4f();
		final Quaternionf turned = new Quaternionf();
		final Vector3f moved = new Vector3f();
		/** How far it's carried out to clear the body (the hand's frame, blocks), and when that was last asked. */
		final Vector3f out = new Vector3f();
		float outAt;
		boolean easing;
	}

	/** An arm: which pose it has, how it was drawn last, and how that was from the pose. */
	static final class Arm {
		int pose;
		float seen = Float.NaN, since;
		final Quaternionf turn = new Quaternionf(), turned = new Quaternionf();
		final Vector3f at = new Vector3f(), moved = new Vector3f();
		boolean easing;
	}

	/** A blade: how far it's turned off where its clip has it, and where that's going. */
	static final class Blade {
		float seen = Float.NaN;
		final Quaternionf turned = new Quaternionf(), to = new Quaternionf();
	}

	private record Body(Arm right, Arm left, Hold rightHold, Hold leftHold, Blade blade) {
	}

	private static final Map<Integer, Body> BODIES = new HashMap<>();
	// (worked on by the render thread, for every body it draws)
	private static final Matrix4f HOLD = new Matrix4f(), HELD = new Matrix4f(), HAND = new Matrix4f(), SHIELD = new Matrix4f(), TRUNK = new Matrix4f(), TRIED = new Matrix4f(), BACK = new Matrix4f();
	private static final Matrix4f[] AT = {null, null, new Matrix4f(), new Matrix4f(), new Matrix4f()};
	private static final float[][] THINGS = {PLATE.clone(), HANDLE, HEAD, CHEST, new float[6]};
	private static final TurnedBox[] IN = {new TurnedBox(), new TurnedBox(), new TurnedBox(), new TurnedBox(), new TurnedBox()};
	private static final TurnedBox ONE = new TurnedBox(), OTHER_ONE = new TurnedBox();
	private static final float[] EDGE = {-WIDE, -THICK, 0.0F, WIDE, THICK, -FIST};
	private static final Quaternionf OWN = new Quaternionf(), SHARE = new Quaternionf(), BEST = new Quaternionf(), ROUND = new Quaternionf(), TRY = new Quaternionf();
	private static final Vector3f ANGLES = new Vector3f(), AHEAD = new Vector3f(), CARRIED = new Vector3f(), AWAY = new Vector3f(), SOME = new Vector3f(), GRIP = new Vector3f();
	private static final Vector3f[] ABOUT = new Vector3f[WAYS];
	private static final PoseStack HOLDING = new PoseStack();

	static {
		for (int way = 0; way < WAYS; way++) {
			ABOUT[way] = new Vector3f();
		}
	}

	private ShieldDraw() {
	}

	private static @Nullable Body body(Object state) {
		Integer id = state instanceof AvatarRenderState avatar ? Integer.valueOf(avatar.id)
			: state instanceof LivingEntityRenderState mob ? mob.getData(PoseTakeover.MOB_ID) : null;
		if (id == null) {
			return null;
		}
		if (BODIES.size() > MOST) {
			BODIES.clear();
		}
		return BODIES.computeIfAbsent(id, i -> new Body(new Arm(), new Arm(), new Hold(), new Hold(), new Blade()));
	}

	/** How much of a change {@code since} ticks ago is still to go. */
	private static float left(float since) {
		float e = Mth.clamp(since / TICKS, 0.0F, 1.0F);
		return 1.0F - e * e * (3.0F - 2.0F * e);
	}

	/** After {@code rig} has laid the whole body: the shield's arm and the weapon. */
	static void lay(HumanoidRenderState state, SwingPose.Posed posed) {
		if (posed.ownView || posed.rig.second != null) {
			return;
		}
		boolean offhand = state.mainArm == HumanoidArm.RIGHT;
		boolean inRight = HeldKinds.shield(state.rightHandItemStack), inLeft = HeldKinds.shield(state.leftHandItemStack);
		Body body = inRight || inLeft ? body(state) : null;
		if (body == null) {
			return;
		}
		// (the off hand's first, as in Shields.hand)
		boolean right = inRight && !(inLeft && offhand);
		int side = right ? -1 : 1;
		BodyRig.Part arm = right ? posed.rig.rightArm : posed.rig.leftArm;
		int pose = posed.shieldSide == side && posed.shieldStance != null ? 1 + posed.shieldStance.ordinal() : 0;
		if (pose != 0) {
			clear(posed.rig, arm, side, posed.slim);
		}
		arm(right ? body.right : body.left, arm, pose, state.ageInTicks);
		ItemStackRenderState item = right ? state.rightHandItemState : state.leftHandItemState;
		Matrix4f hold = hold(item);
		if (hold == null) {
			return;
		}
		Matrix4f held = HELD.set(hold);
		Hold track = right ? body.rightHold : body.leftHold;
		turned(track, transform(item), held, state.ageInTicks);
		track.out.zero();
		track.outAt = state.ageInTicks;
		boolean plain = special(item);
		if (plain) {
			offBody(arm, posed.rig.body, held, side, posed.slim, track.out);
		}
		if (posed.mainWeapon && plain) {
			if (pose != 0) {
				ahead(posed.rig, -side, posed.slim);
			}
			// (looked for once a frame, however many models the body is drawn in)
			float reach = body.blade.seen == state.ageInTicks ? 0.0F : posed.sprite ? SPRITE : reach(state.getMainHandItemState());
			besideShield(body.blade, posed.rig, reach, inHand(arm, side, posed.slim, HAND).mul(held),
				side, posed.slim, state.ageInTicks);
		}
	}

	/** Before a hand's item is drawn, its hand's place on the stack: a shield between two holds turned to where it is by now. */
	static void turn(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack poses) {
		Body body = HeldKinds.shield(stack) ? body(state) : null;
		Matrix4f hold = body == null ? null : hold(item);
		if (hold == null) {
			return;
		}
		Matrix4f held = HELD.set(hold);
		Hold track = arm == HumanoidArm.RIGHT ? body.rightHold : body.leftHold;
		// (a fight's pose that has let go of the arm asks no more: what it was carried out by fades)
		Vector3f out = CARRIED.set(track.out).mul(Math.abs(state.ageInTicks - track.outAt) <= LOST + TICKS ? left(state.ageInTicks - track.outAt) : 0.0F);
		if (turned(track, transform(item), held, state.ageInTicks) || out.lengthSquared() > 0.0F) {
			poses.mulPose(held.translateLocal(out).mul(hold.invert()));
		}
	}

	private static final ArmClear CLEAR = new ArmClear();
	private static final ArmClear.Limb LIMB = new ArmClear.Limb();

	/** A raised shield's arm reaches across in front of its own chest: swung clear of it. */
	static void clear(BodyRig rig, BodyRig.Part arm, int side, boolean slim) {
		CLEAR.part(0, CHEST, rig.body.x, rig.body.y, rig.body.z, read(rig.body, OWN));
		CLEAR.part(1, HEAD, rig.head.x, rig.head.y, rig.head.z, read(rig.head, OWN));
		LIMB.set(ArmClear.arm(side, slim), side, arm.x, arm.y, arm.z, read(arm, OWN), 0.0F);
		if (CLEAR.swing(LIMB)) {
			turn(arm, LIMB.turn);
		}
	}

	/** The weapon's arm behind a raised shield, clear of the chest with what it holds, before the blade looks for its way past the shield. */
	static void ahead(BodyRig rig, int side, boolean slim) {
		BodyRig.Part arm = side < 0 ? rig.rightArm : rig.leftArm;
		CLEAR.part(0, CHEST, rig.body.x, rig.body.y, rig.body.z, read(rig.body, OWN));
		CLEAR.part(1, HEAD, rig.head.x, rig.head.y, rig.head.z, read(rig.head, OWN));
		LIMB.set(ArmClear.arm(side, slim), side, arm.x, arm.y, arm.z, read(arm, OWN), 0.0F);
		Vector3f way = read(rig.body, OWN).transform(AHEAD.set(0.0F, 0.0F, -1.0F));
		float by = CLEAR.ahead(LIMB, null, way, ArmClear.SHOULDER);
		if (by > 0.0F) {
			rig.grip.fma(by, way);
			arm.x = LIMB.x;
			arm.y = LIMB.y;
			arm.z = LIMB.z;
			turn(arm, LIMB.turn);
		}
	}

	// ---- the arm --------------------------------------------------------------------------------------------------------

	static void arm(Arm track, BodyRig.Part arm, int pose, float now) {
		Quaternionf turn = read(arm, OWN);
		float passed = now - track.seen;
		if (!(Math.abs(passed) <= LOST)) {
			track.pose = pose;
			track.easing = false;
		}
		if (pose != track.pose) {
			track.pose = pose;
			track.since = track.seen;
			track.turned.set(track.turn).mul(new Quaternionf(turn).conjugate());
			track.moved.set(track.at).sub(arm.x, arm.y, arm.z);
			track.easing = true;
		}
		float left = track.easing ? left(now - track.since) : 0.0F;
		if (left > 0.0F) {
			turn(arm, SHARE.identity().slerp(track.turned, left).mul(turn));
			arm.x += track.moved.x * left;
			arm.y += track.moved.y * left;
			arm.z += track.moved.z * left;
		} else {
			track.easing = false;
		}
		read(arm, track.turn);
		track.at.set(arm.x, arm.y, arm.z);
		track.seen = now;
	}

	// ---- the shield in the hand --------------------------------------------------------------------------------------------

	private static ItemLayerAccessor layer(ItemStackRenderState item) {
		return (ItemLayerAccessor) ((ItemStateLayersAccessor) item).jaymospowers$layers()[0];
	}

	private static ItemTransform transform(ItemStackRenderState item) {
		return layer(item).jaymospowers$transform();
	}

	/** Whether the item is drawn by code of its own, as the game's shield is (a pack's shield made of boxes isn't measured). */
	private static boolean special(ItemStackRenderState item) {
		return (Object) layer(item).jaymospowers$special() instanceof net.minecraft.client.renderer.special.ShieldSpecialRenderer;
	}

	/** An item's own hold: from its model to the hand that has it. The same matrix every time. */
	private static @Nullable Matrix4f hold(ItemStackRenderState item) {
		if (item.isEmpty()) {
			return null;
		}
		PoseStack stack = HOLDING;
		stack.setIdentity();
		transform(item).apply(((ItemStateLayersAccessor) item).jaymospowers$context().leftHand(), stack.last());
		return HOLD.set(stack.last().pose()).mul(layer(item).jaymospowers$local());
	}

	private static final Matrix4f EASING = new Matrix4f();
	private static final Quaternionf EASED = new Quaternionf();

	/** Turns {@code hold} back toward the one before while it's new; whether it did. {@code of}: what tells one hold from the other. */
	static boolean turned(Hold track, Object of, Matrix4f hold, float now) {
		float passed = now - track.seen;
		if (!(Math.abs(passed) <= LOST)) {
			track.of = of;
			track.easing = false;
		}
		if (!of.equals(track.of)) {
			track.of = of;
			track.since = track.seen;
			new Matrix4f(track.drawn).mul(new Matrix4f(hold).invert()).get3x3(new Matrix3f()).getNormalizedRotation(track.turned);
			track.drawn.getTranslation(track.moved).sub(hold.m30(), hold.m31(), hold.m32());
			track.easing = true;
		}
		float left = track.easing ? left(now - track.since) : 0.0F;
		if (left > 0.0F) {
			float x = hold.m30() + track.moved.x * left, y = hold.m31() + track.moved.y * left, z = hold.m32() + track.moved.z * left;
			hold.setTranslation(0.0F, 0.0F, 0.0F);
			EASING.rotation(EASED.identity().slerp(track.turned, left)).mul(hold, hold);
			hold.setTranslation(x, y, z);
		} else {
			track.easing = false;
		}
		track.drawn.set(hold);
		track.seen = now;
		return left > 0.0F;
	}

	/** Where a hand holds things, in the model's space (blocks), as the game's own layer puts it there. */
	static Matrix4f inHand(BodyRig.Part arm, int side, boolean slim, Matrix4f into) {
		return inHand(arm.x, arm.y, arm.z, read(arm, OWN), side, slim, into);
	}

	static Matrix4f inHand(float x, float y, float z, Quaternionf turn, int side, boolean slim, Matrix4f into) {
		return into.translation((x - (slim ? side * 0.5F : 0.0F)) / 16.0F, y / 16.0F, z / 16.0F).rotate(turn).rotateX(-Mth.HALF_PI).rotateY(Mth.PI).translate(-side / 16.0F, 0.125F, -0.625F);
	}

	// ---- clear of the body ---------------------------------------------------------------------------------------------------

	/** Moves {@code held} straight out from the chest, in the hand, till it's clear; by how much into {@code out} (the hand's frame, blocks). */
	static void offBody(BodyRig.Part arm, BodyRig.Part chest, Matrix4f held, int side, boolean slim, Vector3f out) {
		Matrix4f body = at(chest, TRUNK);
		if (deep(arm, body, held, side, slim) <= GRAZE) {
			return;
		}
		Vector3f away = inHand(arm, side, slim, BACK).invert().transformDirection(body.transformDirection(AWAY.set(side, 0.0F, 0.0F))).normalize();
		float by = 0.0F;
		do {
			by += STEP;
		} while (by < OUT && deep(arm, body, TRIED.set(held).translateLocal(SOME.set(away).mul(by / 16.0F)), side, slim) > GRAZE);
		held.translateLocal(away.mul(by / 16.0F, out));
	}

	private static float deep(BodyRig.Part arm, Matrix4f body, Matrix4f held, int side, boolean slim) {
		Matrix4f shield = inHand(arm, side, slim, SHIELD).mul(held);
		return Math.max(deep(shield, PLATE, body, CHEST), deep(shield, HANDLE, body, CHEST));
	}

	/** How far two boxes would have to be moved apart to part (pixels), 0 when they don't meet. */
	static float deep(Matrix4f a, float[] ofA, Matrix4f b, float[] ofB) {
		return TurnedBox.into(ONE.set(ofA, a), OTHER_ONE.set(ofB, b));
	}

	// ---- the blade beside the shield ------------------------------------------------------------------------------------------

	/** How far past its grip the greatsword's own sprite reaches, and any weapon that can't be asked (pixels). */
	private static final float SPRITE = 34.0F, GUESS = 15.0F;

	/** How far past the hand a weapon reaches (pixels), held upright as its model is in a hand. */
	private static float reach(ItemStackRenderState item) {
		float[] most = {0.0F};
		item.visitExtents(p -> most[0] = Math.max(most[0], p.length()));
		return most[0] <= 0.0F ? GUESS : Math.min(most[0] * 16.0F, 48.0F);
	}

	/** Turns the rig's blade about its grip so {@code reach} pixels of it miss the shield, and the body on {@code side} that holds it. */
	static void besideShield(Blade track, BodyRig rig, float reach, Matrix4f shield, int side, boolean slim, float now) {
		float passed = now - track.seen;
		if (passed != 0.0F) {
			boolean anew = !(Math.abs(passed) <= LOST);
			BodyRig.Part arm = side < 0 ? rig.rightArm : rig.leftArm;
			float hand = slim ? 2.0F : 3.0F;
			float[] limb = THINGS[4];
			limb[0] = side < 0 ? -hand : -1.0F;
			limb[1] = limb[2] = -2.0F;
			limb[3] = side < 0 ? 1.0F : hand;
			limb[4] = 10.0F;
			limb[5] = 2.0F;
			// (the plate taken for a thick one, away from the hand: the blade stays on the hand's side of it, and never changes sides in a bash)
			boolean behind = BACK.set(shield).invert().transformPosition(GRIP.set(rig.grip).div(16.0F)).z * 16.0F >= (PLATE[2] + PLATE[5]) * 0.5F;
			float[] plate = THINGS[0];
			plate[2] = PLATE[2] - (behind ? THROUGH : 0.0F);
			plate[5] = PLATE[5] + (behind ? 0.0F : THROUGH);
			AT[0] = AT[1] = shield;
			at(rig.head, AT[2]);
			at(rig.body, AT[3]);
			at(arm, AT[4]);
			track.to.set(aside(anew ? null : track.to, rig.grip, rig.blade, reach, AT, THINGS));
			track.turned.slerp(track.to, anew ? 1.0F : 1.0F - (float) Math.exp(-Math.abs(passed) / FOLLOW));
			track.seen = now;
		}
		rig.blade.premul(track.turned);
	}

	/**
	 * The turn that costs least: none where the blade's clear as it is. {@code had}: the one it had, if any. Small turns are tried
	 * first, to every side, so one that's clear ends the search: nothing further round could cost less.
	 */
	private static Quaternionf aside(@Nullable Quaternionf had, Vector3f grip, Quaternionf blade, float reach, Matrix4f[] at, float[][] boxes) {
		Quaternionf best = BEST.identity();
		TurnedBox[] in = IN;
		for (int i = 0; i < in.length; i++) {
			in[i].set(boxes[i], at[i]);
		}
		TurnedBox held = ONE;
		float[] box = EDGE;
		box[2] = -reach;
		float least = into(held.set(box, grip.x, grip.y, grip.z, blade), in, Float.MAX_VALUE) * DEEP;
		if (least <= 0.0F) {
			return best;
		}
		Vector3f[] about = ABOUT;
		for (int way = 0; way < WAYS; way++) {
			float round = way * Mth.TWO_PI / WAYS;
			blade.transform(about[way].set(Mth.cos(round), Mth.sin(round), 0.0F));
		}
		Quaternionf turn = ROUND, turned = TRY;
		for (int by = LOOK; by <= ASIDE && by < least; by += LOOK) {
			for (int way = 0; way < WAYS; way++) {
				turn.rotationAxis(by * Mth.DEG_TO_RAD, about[way]);
				float cost = by + across(had, turn) * OTHER;
				if (cost < least) {
					cost += into(held.set(box, grip.x, grip.y, grip.z, turn.mul(blade, turned)), in, (least - cost) / DEEP) * DEEP;
				}
				if (cost < least) {
					least = cost;
					best.set(turn);
				}
			}
		}
		return best;
	}

	/** How far {@code turn} goes to another side than {@code had} did (degrees): nothing for more or less of the same. */
	private static float across(@Nullable Quaternionf had, Quaternionf turn) {
		if (had == null) {
			return 0.0F;
		}
		float sign = had.w < 0.0F ? -1.0F : 1.0F;
		float long1 = Mth.sqrt(had.x * had.x + had.y * had.y + had.z * had.z), long2 = Mth.sqrt(turn.x * turn.x + turn.y * turn.y + turn.z * turn.z);
		float dot = (had.x * turn.x + had.y * turn.y + had.z * turn.z) * sign;
		return long1 < 1.0E-3F ? 0.0F : Math.min(long1, long2) * (1.0F - dot / (long1 * long2)) * 2.0F * Mth.RAD_TO_DEG;
	}

	/** How deep a blade is in all of {@code in} together (pixels), past what only touches; once it's over {@code most}, that's enough to know. */
	private static float into(TurnedBox blade, TurnedBox[] in, float most) {
		float sum = 0.0F;
		for (int i = 0; i < in.length && sum < most; i++) {
			sum += Math.max(0.0F, TurnedBox.into(in[i], blade) - GRAZE);
		}
		return sum;
	}

	private static Matrix4f at(BodyRig.Part part, Matrix4f into) {
		return into.translation(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F).rotateZYX(part.zRot, part.yRot, part.xRot);
	}

	private static Quaternionf read(BodyRig.Part part, Quaternionf into) {
		return into.rotationZYX(part.zRot, part.yRot, part.xRot);
	}

	private static void turn(BodyRig.Part part, Quaternionf to) {
		Vector3f angles = to.normalize().getEulerAnglesZYX(ANGLES);
		part.xRot = angles.x;
		part.yRot = angles.y;
		part.zRot = angles.z;
	}
}
