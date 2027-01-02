package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.PoseTakeover;
import com.jaymoskitchen.pw.client.PosedCopy;
import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.illager.IllagerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.client.renderer.entity.state.SkeletonRenderState;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * No body jumps from one pose into another. Each of a person's poses (a weapon's stance, a guard, the game's own swing, a
 * grapple...) moves smoothly by itself, but where one leaves the body and the next takes it, head and limbs were somewhere
 * else from one frame to the next. Whenever that happens, how far the new pose is from the last one drawn is kept, and
 * let go over {@link #TICKS}: the new pose runs at its own pace from the start, and the difference fades away over it.
 * While one pose has the body nothing is changed, so no blow is softened.
 *
 * <p>Worked out when the model is posed for its layers, and laid on again the same when it's drawn, so that what the hands
 * hold stays in them, and worn models go along. A shove, a bash and a stagger come after it: they start and end at nothing.
 * It's only the drawing.
 */
public final class PoseEase {
	/** How long a change of pose takes (ticks). */
	static final float TICKS = 4.0F;
	/** And into a blow. */
	private static final float BLOW = 3.0F;
	/** How much lower the game draws a sneaking player, all at once (pixels). */
	private static final float SNEAKS = 2.0F / 0.9375F;
	/** Not seen for this long (ticks), a body starts afresh. */
	static final float LOST = 3.0F;
	private static final int PARTS = 6, LEGS = 4, MOST = 256;
	/** A leg's length, and how far out from under its hip a standing foot stays where it was (pixels): further, it'd hang over the ground. */
	private static final float LEG = 12.0F, OUT = 4.0F;

	/** A frame's share of the difference still to go, for its drawing. */
	private record Laid(float[][] moved, Quaternionf[] turned, float weight, float legs) {
	}

	private static final RenderStateDataKey<Laid> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:pose_ease");

	/** One body: whose pose it had and where its parts were drawn last, and how far that was from the pose after. */
	static final class Track {
		long owner;
		float seen, since, legsSince, low, ticks = TICKS;
		boolean drawn;
		/** Where each part was and its angles (x, y, z). */
		final float[][] at = new float[PARTS][6];
		float @Nullable [][] moved;
		Quaternionf @Nullable [] turned;
	}

	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
	// (worked on by the render thread, for every body it draws)
	private static final ModelPart[] FOUND = new ModelPart[PARTS];
	private static final float[] WEIGHT = new float[2];
	private static final Quaternionf SHARE = new Quaternionf(), OWN = new Quaternionf(), ONTO = new Quaternionf();
	private static final Vector3f ALONG = new Vector3f(), POSED = new Vector3f(), TO = new Vector3f();

	private PoseEase() {
	}

	/** Which poses have this body now, as bits. */
	private static long owner(LivingEntityRenderState state) {
		boolean striking = state.getData(BashPose.KEY) != null, reeling = state.getData(StaggerPose.KEY) != null;
		int owner = Boolean.TRUE.equals(state.getData(FieryCombatClient.SHOWN)) ? 1 : 0;
		owner |= state.getData(ParryPose.KEY) != null ? 2 : 0;
		owner |= state instanceof HumanoidRenderState sneaking && sneaking.isCrouching ? 64 : 0;
		owner |= ArmedPose.on(state) ? 4 : 0;
		owner |= AttentionPose.on(state) ? 8 : 0;
		if (!striking && !reeling) {
			owner |= (state instanceof AvatarRenderState avatar ? PoseTakeover.posedOtherwise(avatar) : PoseTakeover.mobPosedOtherwise(state)) ? 16 : 0;
		}
		if (state instanceof HumanoidRenderState person) {
			owner |= person.currentSwing != null ? 32 : 0;
			owner |= person.rightArmPose.ordinal() << 8 | person.leftArmPose.ordinal() << 16;
		}
		owner |= switch (state) {
			case IllagerRenderState illager -> illager.armPose.ordinal() << 24;
			case PiglinRenderState piglin -> piglin.armPose.ordinal() << 24;
			case ZombieRenderState zombie -> zombie.isAggressive ? 1 << 24 : 0;
			case SkeletonRenderState skeleton -> skeleton.isAggressive ? 1 << 24 : 0;
			default -> 0;
		};
		// (one clip gives way to another within a stance, too)
		return owner & 0xFFFFFFFFL | (long) (state instanceof AvatarRenderState avatar ? FieryCombatClient.playing(avatar.id) : 0) << 32;
	}

	private static final String[] BODY_PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};

	/** The head, body, right and left arm, right and left leg of a person or an illager, or null for any other model. The same array every time. */
	static ModelPart @Nullable [] parts(Model<?> model) {
		if (model instanceof HumanoidModel<?> person) {
			return PosedCopy.of(person) ? null : found(person.head, person.body, person.rightArm, person.leftArm, person.rightLeg, person.leftLeg);
		}
		if (model instanceof IllagerModel<?> illager) {
			ModelPart root = illager.root();
			// (what it wears may be a model without some of them)
			for (String part : BODY_PARTS) {
				if (!root.hasChild(part)) {
					return null;
				}
			}
			return found(root.getChild("head"), root.getChild("body"), root.getChild("right_arm"), root.getChild("left_arm"),
				root.getChild("right_leg"), root.getChild("left_leg"));
		}
		return null;
	}

	private static ModelPart[] found(ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg) {
		FOUND[0] = head;
		FOUND[1] = body;
		FOUND[2] = rightArm;
		FOUND[3] = leftArm;
		FOUND[4] = rightLeg;
		FOUND[5] = leftLeg;
		return FOUND;
	}

	/** The two arms an illager has besides its crossed ones (which are one piece), put where those are. */
	private static void unfold(IllagerModel<?> illager, ModelPart[] parts) {
		if (!illager.root().hasChild("arms")) {
			return;
		}
		ModelPart crossed = illager.root().getChild("arms");
		for (int i = 2; i <= 3; i++) {
			parts[i].x = crossed.x + (i == 2 ? -5.0F : 5.0F);
			parts[i].y = crossed.y;
			parts[i].z = crossed.z;
			parts[i].xRot = crossed.xRot;
			parts[i].yRot = crossed.yRot;
			parts[i].zRot = crossed.zRot;
		}
	}

	/** Those two drawn in the place of the crossed ones, while they come out of the fold or go back to it. */
	private static void shown(IllagerModel<?> illager, ModelPart[] parts) {
		if (illager.root().hasChild("arms")) {
			illager.root().getChild("arms").visible = false;
		}
		parts[2].visible = parts[3].visible = true;
	}

	/** After the stances, guards and holds, before a strike or a flinch. {@code layers}: posed for its layers, which comes first. */
	public static void apply(Model<?> model, Object renderState, boolean layers) {
		ModelPart[] parts = renderState instanceof LivingEntityRenderState ? parts(model) : null;
		if (parts == null) {
			return;
		}
		LivingEntityRenderState state = (LivingEntityRenderState) renderState;
		boolean folded = model instanceof IllagerModel<?> && !parts[2].visible;
		if (!layers) {
			Laid laid = state.getData(KEY);
			if (laid != null) {
				if (folded) {
					unfold((IllagerModel<?>) model, parts);
					shown((IllagerModel<?>) model, parts);
				}
				lay(parts, laid.moved, laid.turned, laid.weight, laid.legs);
			}
			return;
		}
		state.setData(KEY, null);
		Integer id = state instanceof AvatarRenderState avatar ? Integer.valueOf(avatar.id) : state.getData(PoseTakeover.MOB_ID);
		if (id == null || state.deathTime > 0.0F || CombatAnimCompat.firstPersonPass(state)) {
			return;
		}
		if (TRACKS.size() > MOST) {
			TRACKS.clear();
		}
		Track track = TRACKS.get(id.intValue());
		if (track == null) {
			TRACKS.put(id.intValue(), track = new Track());
		}
		if (folded) {
			unfold((IllagerModel<?>) model, parts);
		}
		float[] weight = step(track, parts, owner(state), state.ageInTicks,
			state.getData(BashPose.KEY) != null || state instanceof HumanoidRenderState swinging && swinging.currentSwing != null,
			state instanceof AvatarRenderState sneaking && sneaking.isCrouching ? SNEAKS : 0.0F);
		if (weight != null) {
			if (folded) {
				shown((IllagerModel<?>) model, parts);
			}
			state.setData(KEY, new Laid(track.moved, track.turned, weight[0], weight[1]));
		}
	}

	/**
	 * One frame of a body at {@code now} (ticks), {@code parts} the head, body, right and left arm, right and left leg as posed;
	 * the shares laid on (all but the legs, the legs), or null for none (the same array every time). {@code stand}: the legs keep what they have left of
	 * the last stance (a blow is thrown from it, on feet that don't shuffle out of it and back).
	 * {@code low}: how much lower than its parts say the body is drawn.
	 */
	static float @Nullable [] step(Track track, ModelPart[] parts, long owner, float now, boolean stand, float low) {
		float passed = now - track.seen;
		if (!track.drawn || passed > LOST || passed < -LOST) {
			track.moved = null;
			track.owner = owner;
		}
		if (owner != track.owner) {
			track.owner = owner;
			track.ticks = stand ? BLOW : TICKS;
			track.since = track.legsSince = track.seen;
			float[][] moved = new float[PARTS][];
			Quaternionf[] turned = new Quaternionf[PARTS];
			for (int i = 0; i < PARTS; i++) {
				ModelPart part = parts[i];
				moved[i] = new float[] {track.at[i][0] - part.x, track.at[i][1] + track.low - part.y - low, track.at[i][2] - part.z};
				turned[i] = new Quaternionf().rotationZYX(track.at[i][5], track.at[i][4], track.at[i][3]).mul(TrunkLean.turn(part).conjugate());
			}
			track.moved = moved;
			track.turned = turned;
		}
		if (stand && passed > 0.0F) {
			track.legsSince += passed;
		}
		float[] weight = null;
		if (track.moved != null) {
			float left = 1.0F - TrunkLean.smooth((now - track.since) / track.ticks), legs = 1.0F - TrunkLean.smooth((now - track.legsSince) / track.ticks);
			if (left <= 0.0F && legs <= 0.0F) {
				track.moved = null;
				track.turned = null;
			} else {
				weight = WEIGHT;
				weight[0] = left;
				weight[1] = legs;
				lay(parts, track.moved, track.turned, left, legs);
			}
		}
		for (int i = 0; i < PARTS; i++) {
			track.at[i][0] = parts[i].x;
			track.at[i][1] = parts[i].y;
			track.at[i][2] = parts[i].z;
			track.at[i][3] = parts[i].xRot;
			track.at[i][4] = parts[i].yRot;
			track.at[i][5] = parts[i].zRot;
		}
		track.drawn = true;
		track.low = low;
		track.seen = now;
		return weight;
	}

	private static void lay(ModelPart[] parts, float[][] moved, Quaternionf[] turned, float weight, float legs) {
		for (int i = 0; i < PARTS; i++) {
			if (i >= LEGS && legs != weight) {
				plant(parts[i], moved[i], turned[i], weight, legs);
				continue;
			}
			float w = weight;
			if (w <= 0.0F) {
				continue;
			}
			ModelPart part = parts[i];
			part.x += moved[i][0] * w;
			part.y += moved[i][1] * w;
			part.z += moved[i][2] * w;
			TrunkLean.turn(part, SHARE.identity().slerp(turned[i], w).mul(TrunkLean.read(part, OWN)));
		}
	}

	/** A leg that keeps its foot where it stood ({@code legs}) under a hip that goes along with the body ({@code weight}). */
	private static void plant(ModelPart leg, float[] moved, Quaternionf turned, float weight, float legs) {
		Quaternionf posed = TrunkLean.read(leg, OWN), stood = SHARE.identity().slerp(turned, legs).mul(posed);
		Vector3f along = stood.transform(ALONG.set(0.0F, LEG, 0.0F)), own = posed.transform(POSED.set(0.0F, LEG, 0.0F));
		float most = Math.max(OUT, Math.max((float) Math.hypot(along.x, along.z), (float) Math.hypot(own.x, own.z)));
		float off = legs - weight, x = along.x + moved[0] * off, z = along.z + moved[2] * off, out = (float) Math.hypot(x, z);
		if (along.y > 0.0F) {
			float share = out > most ? most / out : 1.0F;
			x *= share;
			z *= share;
			Vector3f to = TO.set(x, (float) Math.sqrt(Math.max(0.0F, LEG * LEG - x * x - z * z)), z);
			stood.premul(ONTO.rotationTo(along, to));
		}
		leg.x += moved[0] * weight;
		leg.y += moved[1] * weight;
		leg.z += moved[2] * weight;
		TrunkLean.turn(leg, stood);
	}
}
