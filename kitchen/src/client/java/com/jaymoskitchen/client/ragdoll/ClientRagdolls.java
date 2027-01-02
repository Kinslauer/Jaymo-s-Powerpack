package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollNet;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollSnapshot;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Iterator;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.1) Every ragdoll this client knows, by entity id: the last two sets of points it was sent (or simulated itself,
 * for its own limp player), so a frame can be drawn between them. Bodies not heard from in a tick hold still; bodies
 * whose entity is gone are dropped.
 */
public final class ClientRagdolls {
	/** A body unheard of this long (ticks) while its entity is gone is forgotten. */
	private static final int FORGET_TICKS = 40;
	/** A body unheard of longer than this (ticks) jumps to its next points instead of gliding there. */
	private static final int GAP_TICKS = 2;
	/** Mob ids whose ragdoll was already logged as drawn far from the mob ({@link com.jaymoskitchen.ragdoll.GrabDebug}). */
	private static final it.unimi.dsi.fastutil.ints.IntSet FAR_SAID = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
	/**
	 * (0.5.16) A four-legged body moving slower than this (blocks a tick) is eased onto its side, this much a tick (see
	 * RagdollPose#of): its legs prop the physics belly down, sitting up like a dog, but a dead animal lies on its side.
	 * (0.5.19) Box bodies too, for a dead spider rolled onto its back.
	 */
	private static final double SIDE_SPEED = 0.06;
	private static final float SIDE_EASE = 0.12F;
	/** (0.5.72) Added around each part for the crosshair: the drawn limbs are a little thicker than the physics'. */
	private static final double BOUNDS_PAD = 0.08;
	/**
	 * A four-legged body that has just keeled over onto its side (see KeelOver) is drawn easing on onto it for this
	 * long (ticks) whether it's still or not: its physics then rolls it back onto its legs, and it would be drawn
	 * rolling belly down and back over onto its side again.
	 */
	private static final int KEEL_REST_TICKS = 40;
	/**
	 * A four-legged body whose own physics lies on its side (its right side this far from level, up or down) has its legs
	 * and head drawn as the physics lays them, not in the one laid-out pose every dead animal shared (Andy 2026-12-26:
	 * "most corpses sit flat where they died unless acted upon otherwise"); back to that pose once it tips under
	 * {@link #PHYSICS_SIDE_OFF} (propped belly down on its legs). Eased in and out this much a tick.
	 */
	private static final float PHYSICS_SIDE_ON = 0.65F, PHYSICS_SIDE_OFF = 0.45F, LOOSE_EASE = 0.1F;

	/** One body: its rig, and its points a tick ago and now (x, y, z each). */
	public static final class Track {
		public final RagdollRig rig;
		final double[] before, now;
		boolean fresh, asleep;
		int unseen;
		/** (0.5.16) How far onto its side it's drawn (0 as the physics has it, 1 on its side), and which side is up. */
		float side, sideBefore;
		int sideUp;
		/** How far its legs and head are drawn as its physics has them while it's drawn on its side ({@link #PHYSICS_SIDE_ON}). */
		float loose, looseBefore;
		boolean physicsOnSide;
		/** Seen keeling over, and how long it's still drawn settling onto its side since it went down. */
		boolean keeled;
		int keelRest;
		/** A pixel of its model as it's drawn (blocks); 0 until it's been asked for ({@link #pixel}). */
		private double pixel;

		private static final double PLAYER_PIXEL = 0.9375 / 16.0;

		/** That, of a person's model (0 for anything else): asked of its renderer once. {@code entity}: whose, null for a player. */
		public double pixel(net.minecraft.world.entity.@Nullable LivingEntity entity) {
			if (entity == null) {
				// (a dead player, as players are drawn)
				return rig.shape == RagdollRig.Shape.HUMANOID ? PLAYER_PIXEL : 0.0;
			}
			if (pixel == 0.0 && (rig.shape == RagdollRig.Shape.HUMANOID || rig.shape == RagdollRig.Shape.QUADRUPED)) {
				// (asking draws up a state of it, which comes by here again)
				pixel = 1.0E-9;
				pixel = BalanceDraw.pixel(entity, entity.getDimensions(net.minecraft.world.entity.Pose.STANDING).height());
			}
			return pixel > 1.0E-6 ? pixel : 0.0;
		}

		/** Its entity (for which side it lies on when neither is clearly up, see RagdollRig#tie). */
		final int id;
		/** Who it is, or was when alive if it's a corpse; null if that isn't known. */
		@Nullable UUID who;
		/**
		 * (Andy 2026-12-01: "sheep bodies should roll on the opposite axis") Times its corpse has been rolled over (-1 not seen
		 * yet), and a roll being drawn: ticks into it (-1 none) and the side that was up when it started.
		 */
		int rolls = -1, spinTicks = -1, spinFrom = 1;

		Track(RagdollRig rig, int id) {
			this.rig = rig;
			this.id = id;
			this.before = new double[rig.count * 3];
			this.now = new double[rig.count * 3];
			this.steady = new SteadyLimbs(rig);
			this.looked = new double[rig.count * 3];
		}

		/** How much of arms folded on the chest was in it as it went limp (0 to 1), when that was ({@link #clock}), and how long it takes to go (ticks). */
		private float tucked;
		private double tuckedAt;
		private static final float UNTUCKS = 6.0F;

		/** It begins to lie limp now, its arms that far in the fold, if it's one that folds them. */
		private void tucks(float much) {
			tucked = much;
			tuckedAt = clock;
		}

		/** How a balancing body's arms were turned against its trunk as it's taken over from, null if it's none; and how far the ragdoll's first were from that. */
		private org.joml.Quaternionf[] armsWere, armsOff;
		private org.joml.@Nullable Vector3f headWas;
		private double rolledAt;
		/** How long (ticks) that takes to go out of them. */
		private static final float ROLLS = 8.0F;

		/**
		 * The points say where an arm goes but not how it's rolled about its own length, which the balance and the ragdoll each
		 * settle their own way: it goes from the one to the other little by little. {@code right} and {@code left}: as they were drawn.
		 */
		void armsWere(org.joml.Quaternionf right, org.joml.Quaternionf left) {
			limbsWere(new org.joml.Quaternionf[] {null, right, left, null, null}, null);
		}

		/** The same of its head, arms and legs ({@code were}, null for one that's as its points say), and how far its head was off its neck. */
		void limbsWere(org.joml.Quaternionf[] were, org.joml.@Nullable Vector3f head) {
			armsWere = were;
			armsOff = new org.joml.Quaternionf[5];
			headWas = head;
			rolledAt = clock;
		}

		/** Which way it lies drawn on its side. */
		private RagdollPose.Lay lay = new RagdollPose.Lay();

		/** One on four legs, or another that's drawn on its side, as it's drawn this frame, about {@code (x, y, z)}. */
		public RagdollPose laid(float partialTicks, double x, double y, double z, boolean onBack, boolean bird, float spin) {
			return RagdollPose.of(rig, drawn(partialTicks, looked), x, y, z, side(partialTicks), sideUp(), onBack, bird, spin, loose(partialTicks),
				slope(partialTicks), onBack ? null : lay, partialTicks);
		}

		/** Its points as they're drawn. */
		private SteadyLimbs steady;
		/** Where this frame's points and bends are worked out. */
		private final double[] looked;
		private final float[] bendDrawn = new float[4];

		/** Its knees and elbows bent (radians) a tick ago and now (see RagdollBody#bends), null for straight limbs. */
		float[] bendBefore, bendNow;

		/** Takes in this tick's bends: {@code jump} starts there rather than easing from the last. */
		void bend(float[] bends, boolean jump) {
			bendBefore = jump ? bends : bendNow;
			bendNow = jump ? bends : eased(bendNow, bends);
		}

		/** A knee or elbow bends and straightens by no more than this a tick (radians). */
		private static final float BENDS = 0.25F;

		/**
		 * {@code to}, as near to it as the limbs bent {@code from} come in a tick: on the ticks a body strikes the ground the physics
		 * bends one right over or straight at once. Its hand or foot is where it is however far it's bent (RagdollPose#bend).
		 */
		static float[] eased(float[] from, float[] to) {
			if (from == null || to == null || from.length != to.length) {
				return to;
			}
			float[] out = new float[to.length];
			for (int i = 0; i < out.length; i++) {
				out[i] = from[i] + Math.max(-BENDS, Math.min(BENDS, to[i] - from[i]));
			}
			return out;
		}

		/**
		 * Andy's pick from Ragdoll Deaths (2026-12-10): how far each knee and elbow is bent between the last two ticks
		 * (radians: right arm, left arm, right leg, left leg), or null for limbs drawn straight.
		 */
		public float[] bends(float partialTicks) {
			return bendNow == null ? null : bends(partialTicks, new float[bendNow.length]);
		}

		private float[] bends(float partialTicks, float[] out) {
			for (int i = 0; i < out.length; i++) {
				float from = bendBefore != null && bendBefore.length == out.length ? bendBefore[i] : 0.0F;
				out[i] = from + (bendNow[i] - from) * partialTicks;
			}
			return out;
		}

		/**
		 * Taking over from a body that was catching its balance ({@link BalanceClient#leaving}): how far each point was from
		 * the ragdoll's first ones and how fast it was going (blocks, blocks a tick), and its limbs' bends. Drawn only: the
		 * ragdoll's own points are what everything else reads.
		 */
		private double[] from, going;
		private final float[] bentBy = new float[4];
		/** What the points can't say of the pose of one on four legs; null for a person. */
		private BeastDraw.Leaves leaves;
		/** When the body was where it's taken over from ({@link #clock}), or under 0 if that's the first frame drawn. */
		private double started;
		/** Only the ragdoll's first points have come: how it moves isn't known yet, so it goes on as it was going. */
		private boolean alone;
		/** When it was seen to move, its way off the ragdoll is measured again, and goes out over the rest of the time. */
		private double over;
		/** The ragdoll's first points. */
		private double[] origin;
		/** How long (ticks) the balance's pose takes to go out of it; longer for a beast, whose legs fold up under it far further. */
		private static final double HAND_OVER = 5.0, BEAST_HAND_OVER = 8.0;

		/**
		 * {@code loose}: the balancing body as a ragdoll of this rig, in its last pose, which was the one to be drawn at
		 * {@code when} ({@link #clock}); {@code share}: how much of it was showing; {@code leaves}: the rest of a beast's pose.
		 */
		void handOver(RagdollBody loose, float share, double when, BeastDraw.Leaves leaves) {
			if (loose.rig.count != rig.count || !(share > 0.0F)) {
				return;
			}
			double[] off = new double[now.length], speed = new double[now.length];
			double raised = 0.0;
			for (int i = 0; i < rig.count; i++) {
				// (a ragdoll stands on its points' thickness, so it's that much over where its body was drawn)
				raised = Math.max(raised, rig.radius[i] - rig.restY[i]);
			}
			for (int i = 0; i < rig.count; i++) {
				off[i * 3] = (loose.x[i] - now[i * 3]) * share;
				off[i * 3 + 1] = (loose.y[i] - now[i * 3 + 1]) * share - raised;
				off[i * 3 + 2] = (loose.z[i] - now[i * 3 + 2]) * share;
				speed[i * 3] = loose.x[i] - loose.px[i];
				speed[i * 3 + 1] = loose.y[i] - loose.py[i];
				speed[i * 3 + 2] = loose.z[i] - loose.pz[i];
			}
			for (int i = 0; i < off.length; i++) {
				if (!Double.isFinite(off[i] + speed[i])) {
					return;
				}
			}
			for (int i = 0; i < 4 && rig.shape == RagdollRig.Shape.HUMANOID; i++) {
				// two equal halves, so a hand this near its shoulder is an elbow bent this far: forward, a knee back
				int root = (i < 2 ? RagdollRig.R_SHOULDER : RagdollRig.R_HIP) + i % 2, tip = (i < 2 ? RagdollRig.R_HAND : RagdollRig.R_FOOT) + i % 2;
				double whole = Math.hypot(Math.hypot(rig.restX[tip] - rig.restX[root], rig.restY[tip] - rig.restY[root]), rig.restZ[tip] - rig.restZ[root]);
				double near = Math.hypot(Math.hypot(loose.x[tip] - loose.x[root], loose.y[tip] - loose.y[root]), loose.z[tip] - loose.z[root]);
				double bend = whole > 1.0E-4 ? 2.0 * Math.acos(Math.min(1.0, near / whole)) : 0.0;
				bentBy[i] = (float) ((i < 2 ? -bend : bend) - (bendNow == null || bendNow.length < 4 ? 0.0F : bendNow[i])) * share;
			}
			for (int i = 0; i < 5 && leaves != null; i++) {
				// (a beast's legs and head are turned out of it, not carried: see BeastDraw#leave)
				int root = i < 4 ? RagdollRig.FRONT_RIGHT + i : RagdollRig.SNOUT, tip = i < 4 ? RagdollRig.FR_FOOT + i : RagdollRig.MUZZLE;
				System.arraycopy(off, root * 3, off, tip * 3, 3);
				System.arraycopy(speed, root * 3, speed, tip * 3, 3);
			}
			from = off;
			going = speed;
			this.leaves = leaves;
			origin = now.clone();
			alone = true;
			moved = false;
			over = leaves == null ? HAND_OVER : BEAST_HAND_OVER;
			// (long ago, it has been drawn some other way since)
			started = clock - when > 1.0 ? -1.0 : when;
		}

		/** How much of the balance's pose is left this frame (1 to 0). */
		private double handed(float partialTicks) {
			if (from == null) {
				return 0.0;
			}
			double time = clock + partialTicks;
			if (started < 0.0) {
				started = time;
			}
			if (alone) {
				return 1.0;
			}
			double u = Math.max(0.0, (time - started) / over);
			if (u >= 1.0) {
				from = going = null;
				leaves = null;
				return 0.0;
			}
			return (2.0 * u - 3.0) * u * u + 1.0;
		}

		/** Its ragdoll has moved: from this frame on it eases from where it's drawn, going as it goes, onto that. */
		private void met(float partialTicks) {
			double time = clock + partialTicks, on = coasted(time);
			for (int i = 0; i < from.length; i++) {
				double moves = steady.now[i] - steady.before[i];
				from[i] += origin[i] + going[i] * on - steady.before[i] - moves * partialTicks;
				going[i] -= moves;
			}
			over = Math.max(over - Math.max(0.0, on), 3.0);
			started = time;
			alone = false;
		}

		/** How long it has gone on by itself (ticks). */
		private double coasted(double time) {
			return Math.max(-1.0, Math.min(COASTS, time - started));
		}

		/** The ragdoll's second points are in: the next frame drawn measures it against them. */
		private boolean moved;
		/** The longest it goes on by itself, its ragdoll not heard of again (ticks). */
		private static final double COASTS = 2.0;

		/** Every point as it's drawn: {@link SteadyLimbs}', out of the balance it fell from over its first moments. */
		public double[] drawn(float partialTicks) {
			return drawn(partialTicks, new double[now.length]);
		}

		private double[] drawn(float partialTicks, double[] out) {
			steady.points(partialTicks, out);
			if (from != null && alone) {
				double time = clock + partialTicks;
				if (started < 0.0) {
					started = time;
				}
				// (or nothing more has come: it lies still, and is eased onto that)
				if (moved || time - started >= COASTS) {
					met(partialTicks);
				}
			}
			double left = handed(partialTicks);
			if (left > 0.0) {
				// starts where the body was, moving as it moved, and ends on the ragdoll
				double time = clock + partialTicks, u = (time - started) / over;
				double on = alone ? coasted(time) : u <= 0.0 ? 0.0 : ((u - 2.0) * u + 1.0) * u * over;
				for (int i = 0; i < out.length; i++) {
					out[i] += from[i] * left + going[i] * on;
				}
			}
			return out;
		}

		/** How far its limbs are settled onto its points ({@link RagdollPose#settle}): not yet as it takes over from a balance. */
		public float settles(float partialTicks) {
			return (1.0F - (float) handed(partialTicks)) * (nearBefore + (near - nearBefore) * partialTicks);
		}

		/**
		 * Setting a body's limbs right costs the most of all it takes to draw it, and is a matter of a few pixels of it: from
		 * {@code FAR_FROM} to {@code FAR} blocks from the camera less and less of it is done, and beyond that none.
		 */
		private static final double FAR_FROM = 40.0, FAR = 48.0;
		private float nearBefore = 1.0F, near = 1.0F;

		/** A tick on, seen from {@code camera}. */
		private void seenFrom(net.minecraft.world.phys.Vec3 camera) {
			double away = camera.distanceTo(new net.minecraft.world.phys.Vec3(now[0], now[1], now[2]));
			nearBefore = near;
			near = (float) Math.max(0.0, Math.min(1.0, (FAR - away) / (FAR - FAR_FROM)));
		}

		/** {@code pose} of it is the one for this frame: it's set right from how the last one was. */
		void steadies(RagdollPose pose, float partialTicks) {
			pose.steady = steady;
			pose.time = clock + partialTicks;
			float rolls = armsWere == null ? 0.0F : 1.0F - BalanceDraw.smooth((float) (pose.time - rolledAt) / ROLLS);
			if (rolls > 0.0F) {
				pose.armsWere = armsWere;
				pose.armsOff = armsOff;
				pose.headWas = headWas;
				pose.rolls = rolls;
			} else {
				armsWere = armsOff = null;
				headWas = null;
			}
			pose.tucked = tucked * (1.0F - BalanceDraw.smooth((float) (pose.time - tuckedAt) / UNTUCKS));
		}

		/** What is left of the rest of the balance's pose, for a body on four legs. */
		void leaves(RagdollPose pose, float partialTicks) {
			float left = leaves == null ? 0.0F : (float) handed(partialTicks);
			if (left > 0.0F) {
				pose.leaves = leaves;
				pose.left = left;
			}
		}

		/** {@link #bends} as they're drawn, likewise. Good until it's asked for again. */
		public float[] drawnBends(float partialTicks) {
			float[] out = bendNow != null && bendNow.length == bendDrawn.length ? bends(partialTicks, bendDrawn) : bends(partialTicks);
			double left = handed(partialTicks);
			if (left > 0.0 && rig.shape == RagdollRig.Shape.HUMANOID) {
				if (out == null || out.length < 4) {
					out = bendDrawn;
					java.util.Arrays.fill(out, 0.0F);
				}
				for (int i = 0; i < 4; i++) {
					out[i] += bentBy[i] * (float) left;
				}
			}
			return out;
		}

		/** Point {@code i} between the last two ticks, into {@code out} at {@code o}. */
		public void point(int i, float partialTicks, double[] out, int o) {
			for (int k = 0; k < 3; k++) {
				out[o + k] = before[i * 3 + k] + (now[i * 3 + k] - before[i * 3 + k]) * partialTicks;
			}
		}

		/** Every point between the last two ticks: x, y, z each. */
		public double[] points(float partialTicks) {
			double[] out = new double[now.length];
			for (int i = 0; i < rig.count; i++) {
				point(i, partialTicks, out, i * 3);
			}
			return out;
		}

		public boolean asleep() {
			return asleep;
		}

		/** (0.5.72) The box the body fills now, its parts' thickness and a little more: min x y z, max x y z. */
		public double[] bounds() {
			double[] out = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE,
				-Double.MAX_VALUE};
			for (int i = 0; i < rig.count; i++) {
				double r = rig.radius[i] + BOUNDS_PAD;
				for (int k = 0; k < 3; k++) {
					double v = now[i * 3 + k];
					out[k] = Math.min(out[k], v - r);
					out[k + 3] = Math.max(out[k + 3], v + r);
				}
			}
			return out;
		}

		public float slope(float partialTicks) {
			return slopeBefore + (slope - slopeBefore) * partialTicks;
		}

		/** How steeply the ground it lies on rises toward its head ({@link RagdollPose#slope}), a tick ago and now, and how much that changes in a tick. */
		private float slopeBefore, slope;
		private static final float SLOPES = 0.1F;

		/** (0.5.16) How far onto its side a four-legged body is drawn, between the last two ticks. */
		public float side(float partialTicks) {
			return sideBefore + (side - sideBefore) * partialTicks;
		}

		/** How far a four-legged body's legs and head are drawn as its physics has them while on its side, between the last two ticks. */
		public float loose(float partialTicks) {
			return looseBefore + (loose - looseBefore) * partialTicks;
		}

		/** (0.5.16) Which side is up as it lies (1 its right, -1 its left). */
		public int sideUp() {
			return sideUp == 0 ? 1 : sideUp;
		}

		/**
		 * How far it's turned over (radians, about the way it lies, over its back) in a roll from the body menu being drawn,
		 * between the last two ticks; 0 when it isn't being rolled. RagdollPose#of turns it from lying on {@link #sideUp}.
		 */
		public float spin(float partialTicks) {
			if (spinTicks < 0) {
				return 0.0F;
			}
			float done = Math.min(1.0F, (spinTicks + partialTicks) / com.jaymoskitchen.corpse.CorpseEntity.ROLL_TICKS);
			// eased in and out: it's heaved over, then flops down
			done = done * done * (3.0F - 2.0F * done);
			return -spinFrom * (float) Math.PI * done;
		}

		/**
		 * Its corpse was rolled over ({@code rolls} times now): drawn turning over its back onto its other side, if it lies
		 * drawn on a side now (moving, it's drawn as the physics has it, and that rolls it).
		 */
		void rolled(int rolls) {
			boolean fresh = this.rolls < 0;
			int before = this.rolls;
			this.rolls = rolls;
			if (fresh || rolls == before || rig.shape == RagdollRig.Shape.HUMANOID || side < 0.5F) {
				return;
			}
			spinFrom = sideUp();
			sideUp = spinFrom;
			spinTicks = 0;
		}

		/** Already lying still when first seen (come into view): drawn on its side from the start. */
		void onSide() {
			if (rig.shape != RagdollRig.Shape.HUMANOID && !RagdollRig.flat(rig.width, rig.height)) {
				pickSide();
				side = sideBefore = 1.0F;
				lay.tick(frameNow(), false);
				if (rig.shape == RagdollRig.Shape.QUADRUPED && Math.abs(frameNow()[1]) >= PHYSICS_SIDE_ON) {
					physicsOnSide = true;
					loose = looseBefore = 1.0F;
				}
			}
		}

		private boolean begun;
		/** So much of its other side up (the sine), it has rolled over. */
		private static final float OTHER_SIDE = 0.5F;

		/** It keeps lying on whichever side is already the higher. */
		private void pickSide() {
			sideUp = RagdollRig.sideUp(frameNow(), RagdollRig.tie(id, Math.max(rolls, 0)));
		}

		/** Its torso's frame as its points lie now (RagdollRig#frame). */
		private float[] frameNow() {
			float[] frame = new float[9];
			float[] x = new float[rig.count], y = new float[rig.count], z = new float[rig.count];
			for (int i = 0; i < rig.count; i++) {
				x[i] = (float) now[i * 3];
				y[i] = (float) now[i * 3 + 1];
				z[i] = (float) now[i * 3 + 2];
			}
			RagdollRig.frame(x, y, z, frame);
			return frame;
		}

		/**
		 * Whether its own physics lies on its side ({@link #PHYSICS_SIDE_ON}), and its legs and head eased toward being drawn
		 * as the physics has them if so. Kept as it is through a roll from the body menu (drawn turning over).
		 */
		private void loosen() {
			looseBefore = loose;
			if (rig.shape != RagdollRig.Shape.QUADRUPED || spinTicks >= 0) {
				return;
			}
			float level = Math.abs(frameNow()[1]);
			physicsOnSide = level >= PHYSICS_SIDE_ON || physicsOnSide && level > PHYSICS_SIDE_OFF;
			loose = Math.max(0.0F, Math.min(1.0F, loose + (physicsOnSide ? LOOSE_EASE : -LOOSE_EASE)));
		}

		/**
		 * Eases a four-legged body toward its side while it's (nearly) still, back to the physics while it moves.
		 * (0.5.49) Never while it's held ({@code held}: dragged): a slow drag (you're slowed hauling it) read as lying
		 * still, so the body was drawn flat on its side on the ground and the leg left your hand. Andy: "dragging isnt
		 * tethered hand to animal, it still floats in space oddly".
		 */
		void settle(boolean held, boolean keeling) {
			sideBefore = side;
			slopeBefore = slope;
			slope += Math.max(-SLOPES, Math.min(SLOPES, RagdollPose.slope(rig, now) - slope));
			if (rig.shape == RagdollRig.Shape.HUMANOID || RagdollRig.flat(rig.width, rig.height)) {
				return;
			}
			loosen();
			lay.tick(frameNow(), side > 0.0F);
			if (spinTicks >= 0) {
				// rolled over: drawn on its side all the way, turning over onto the other; then kept there while its physics
				// is laid down on that side (a jump the drawing would otherwise read as moving)
				side = sideBefore = 1.0F;
				if (++spinTicks >= com.jaymoskitchen.corpse.CorpseEntity.ROLL_TICKS) {
					spinTicks = -1;
					sideUp = -spinFrom;
					keelRest = KEEL_REST_TICKS;
				}
				return;
			}
			if (keeling) {
				// its sway and tip onto its side are in its points: drawn as they are
				keeled = true;
				return;
			}
			if (keeled) {
				// down on its side: it stays drawn on that side, whichever way its physics rolls it now
				keeled = false;
				keelRest = KEEL_REST_TICKS;
				pickSide();
			}
			double fastest = 0;
			for (int i = 0; i < rig.count; i++) {
				double dx = now[i * 3] - before[i * 3], dy = now[i * 3 + 1] - before[i * 3 + 1], dz = now[i * 3 + 2] - before[i * 3 + 2];
				fastest = Math.max(fastest, dx * dx + dy * dy + dz * dz);
			}
			// (one just begun hasn't been seen to move yet)
			boolean still = !held && (begun || asleep) && Math.sqrt(fastest) < SIDE_SPEED || !held && keelRest > 0;
			begun = true;
			if (keelRest > 0) {
				keelRest--;
			}
			if (still && sideUp == 0) {
				pickSide();
			} else if (still && keelRest == 0 && side < 1.0F && frameNow()[1] * sideUp < -OTHER_SIDE) {
				// (come to rest again on its other side: it's let go of first, and then laid on that one)
				still = false;
			}
			side = Math.max(0.0F, Math.min(1.0F, side + (still ? SIDE_EASE : -SIDE_EASE)));
			if (side == 0.0F && !still) {
				sideUp = 0;
			}
		}
	}

	private static final Int2ObjectMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();
	/** Client ticks begun, for how long a hand-over has been drawn. */
	private static long clock;

	private ClientRagdolls() {
	}

	static long clock() {
		return clock;
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(RagdollNet.Pose.TYPE, (payload, ctx) -> put(payload.entity(), payload.snapshot()));
		ClientTickEvents.START_CLIENT_TICK.register(ClientRagdolls::tick);
		ClientTickEvents.END_CLIENT_TICK.register(ClientRagdolls::followBodies);
		// (0.5.72) a corpse's box takes in its whole drawn body, so the crosshair can find any part of it
		CorpseEntity.drawnBounds = corpse -> {
			// only while it's drawn from its points (see CorpseRenderer#extractRenderState): not held, pinned, slung or in a cart
			if (corpse.carrier() != null || corpse.pinned() >= 0 || corpse.isPassenger() || corpse.slungOn() != null) {
				return null;
			}
			Track track = TRACKS.get(corpse.getId());
			return track == null ? null : track.bounds();
		};
		// (Andy 2026-12-03, "can they ALL have collision?") a body worked out here (this client's own limp player, a body
		// being dragged) lies on the others as they're drawn
		com.jaymoskitchen.ragdoll.LevelRagdollWorld.setClientBodies(id -> {
			Track track = TRACKS.get(id);
			return track == null ? null : new com.jaymoskitchen.ragdoll.LevelRagdollWorld.Laid(track.rig, track.points(1.0F));
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TRACKS.clear();
			FAR_SAID.clear();
		});
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof net.minecraft.world.entity.Mob mob && (com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(mob) || TRACKS.containsKey(mob.getId()))) {
				com.jaymoskitchen.ragdoll.GrabDebug.LOG.info("[grab] client: limp {} unloaded here, reason {}, at {}",
					com.jaymoskitchen.ragdoll.GrabDebug.who(mob), mob.getRemovalReason(),
					com.jaymoskitchen.ragdoll.GrabDebug.at(mob.position()));
			}
		});
	}

	/** The body drawn for entity {@code id}, or null if it has none (not a ragdoll, or not heard of yet). */
	public static Track get(int id) {
		return TRACKS.get(id);
	}

	public static void forget(int id) {
		TRACKS.remove(id);
	}

	/** A body's points as sent. A body seen for the first time (or changed shape) starts there, not from nothing. */
	public static void put(int id, RagdollSnapshot snapshot) {
		if (DragSim.active(id)) {
			// (0.5.45) being dragged: this client works it out from the hand it draws
			return;
		}
		Track track = TRACKS.get(id);
		Entity mob = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(id);
		if (!(mob instanceof net.minecraft.world.entity.Mob)) {
			mob = null;
		}
		if (mob != null && (track == null || !snapshot.fits(track.rig) || track.unseen > GAP_TICKS)) {
			// a mob's ragdoll starting (or starting again): where it's drawn against where the mob is
			com.jaymoskitchen.ragdoll.GrabDebug.LOG.info("[grab] client: ragdoll pose starts for {} (limp here {}), mob at {}, body "
				+ "middle {} blocks from it, {} points", com.jaymoskitchen.ragdoll.GrabDebug.who(mob),
				com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(mob), com.jaymoskitchen.ragdoll.GrabDebug.at(mob.position()),
				com.jaymoskitchen.ragdoll.GrabDebug.blocks(middleFrom(snapshot, mob)), snapshot.count());
			FAR_SAID.remove(id);
		} else if (mob != null && middleFrom(snapshot, mob) > com.jaymoskitchen.ragdoll.GrabDebug.FAR && FAR_SAID.add(id)) {
			// said once per ragdoll, not every tick
			com.jaymoskitchen.ragdoll.GrabDebug.LOG.info("[grab] client: {} ragdoll drawn {} blocks from the mob at {}",
				com.jaymoskitchen.ragdoll.GrabDebug.who(mob), com.jaymoskitchen.ragdoll.GrabDebug.blocks(middleFrom(snapshot, mob)),
				com.jaymoskitchen.ragdoll.GrabDebug.at(mob.position()));
		}
		if (track == null || !snapshot.fits(track.rig)) {
			track = new Track(snapshot.rig(), id);
			track.who = who(id);
			if (Minecraft.getInstance().level != null && Minecraft.getInstance().level.getEntity(id) instanceof CorpseEntity corpse) {
				track.rolls = corpse.rolls();
			}
			if (track.rig.count != snapshot.count()) {
				if (mob != null) {
					com.jaymoskitchen.ragdoll.GrabDebug.LOG.info("[grab] client: ragdoll pose for {} dropped: its rig has {} points, the "
						+ "pose {}", com.jaymoskitchen.ragdoll.GrabDebug.who(mob), track.rig.count, snapshot.count());
				}
				return;
			}
			TRACKS.put(id, track);
			fill(track.now, snapshot);
			System.arraycopy(track.now, 0, track.before, 0, track.now.length);
			track.bend(snapshot.bendRadians(), true);
			track.steady.take(track.now, true);
			if (snapshot.asleep()) {
				track.onSide();
			}
			track.tucks(snapshot.asleep() ? 0.0F : 1.0F);
			if (!goesOn(track)) {
				handOver(id, track);
			}
		} else if (track.unseen > GAP_TICKS) {
			// silent a while (carried, asleep): it starts where it is now rather than sliding from where it was
			fill(track.now, snapshot);
			System.arraycopy(track.now, 0, track.before, 0, track.now.length);
			track.steady.take(track.now, true);
			track.bend(snapshot.bendRadians(), true);
			track.tucks(snapshot.asleep() ? 0.0F : 1.0F);
			handOver(id, track);
		} else {
			System.arraycopy(track.now, 0, track.before, 0, track.now.length);
			fill(track.now, snapshot);
			track.steady.take(track.now, false);
			track.moved = true;
			track.bend(snapshot.bendRadians(), false);
		}
		track.fresh = true;
		track.unseen = 0;
		track.asleep = snapshot.asleep();
	}

	/** A body this client simulates itself (its own player, limp): its points as they are now. */
	public static void put(int id, RagdollBody body) {
		Track track = TRACKS.get(id);
		if (track == null || track.rig.shape != body.rig.shape || track.rig.count != body.rig.count) {
			track = new Track(body.rig, id);
			track.who = who(id);
			TRACKS.put(id, track);
			copy(track.now, body);
			System.arraycopy(track.now, 0, track.before, 0, track.now.length);
			track.steady.take(track.now, true);
			track.bend(body.bends(), true);
			track.tucks(1.0F);
			handOver(id, track);
		} else {
			System.arraycopy(track.now, 0, track.before, 0, track.now.length);
			copy(track.now, body);
			track.steady.take(track.now, false);
			track.moved = true;
			track.bend(body.bends(), false);
		}
		track.fresh = true;
		track.unseen = 0;
		track.asleep = body.asleep();
	}

	/** No point of the same body is further than this from where it was the tick before (blocks). */
	private static final double SAME = 0.7;

	/** Whose body {@code id} is: its own, or that of the one a corpse was. */
	private static @Nullable UUID who(int id) {
		Minecraft minecraft = Minecraft.getInstance();
		Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(id);
		return entity instanceof CorpseEntity corpse ? (corpse.isPlayerCorpse() ? corpse.owner() : corpse.deadId()).orElse(null)
			: entity == null ? null : entity.getUUID();
	}

	/** A corpse of a body that died lying limp: it's drawn on from how that one was. False if {@code track} isn't one. */
	private static boolean goesOn(Track track) {
		Minecraft minecraft = Minecraft.getInstance();
		if (track.who == null || !corpse(track.id)) {
			return false;
		}
		for (Track was : TRACKS.values()) {
			if (was == track || !track.who.equals(was.who) || was.unseen > (was.asleep ? ASLEEP_GAP : GAP_TICKS) || was.rig.shape != track.rig.shape || was.rig.count != track.rig.count
				|| minecraft.level.getEntity(was.id) instanceof net.minecraft.world.entity.LivingEntity living && !living.isDeadOrDying()
				|| minecraft.level.getEntity(was.id) instanceof CorpseEntity || !near(was.now, track.now)) {
				continue;
			}
			track.steady = was.steady;
			track.tucked = was.tucked;
			track.tuckedAt = was.tuckedAt;
			track.armsWere = was.armsWere;
			track.armsOff = was.armsOff;
			track.headWas = was.headWas;
			track.rolledAt = was.rolledAt;
			track.lay = was.lay;
			track.begun = was.begun;
			track.side = was.side;
			track.sideBefore = was.sideBefore;
			track.sideUp = was.sideUp;
			track.loose = was.loose;
			track.looseBefore = was.looseBefore;
			track.slope = was.slope;
			track.slopeBefore = was.slopeBefore;
			track.steady.take(track.now, false);
			System.arraycopy(was.now, 0, track.before, 0, track.before.length);
			track.bendBefore = was.bendNow;
			track.bendNow = Track.eased(was.bendNow, track.bendNow);
			return true;
		}
		return false;
	}

	private static boolean near(double[] a, double[] b) {
		for (int i = 0; i < a.length; i += 3) {
			double x = a[i] - b[i], y = a[i + 1] - b[i + 1], z = a[i + 2] - b[i + 2];
			if (x * x + y * y + z * z > SAME * SAME) {
				return false;
			}
		}
		return true;
	}

	/** A ragdoll beginning: if its body was catching its balance as it went, it's drawn falling out of that pose. */
	private static void handOver(int id, Track track) {
		if (track.rig.shape == RagdollRig.Shape.QUADRUPED) {
			BeastClient.Track beast = BeastClient.leaving(id);
			if (beast == null && track.who != null && corpse(id)) {
				beast = BeastClient.died(track.who);
			}
			if (beast != null && !beast.useless) {
				float share = BeastDraw.shown(beast, 1.0F);
				track.handOver(beast.handover(track.rig), share, beast.until, beast.leaves(share));
			}
			return;
		}
		BalanceClient.Track balance = track.rig.shape == RagdollRig.Shape.HUMANOID ? BalanceClient.leaving(id) : null;
		if (balance == null && track.rig.shape == RagdollRig.Shape.HUMANOID && track.who != null && corpse(id)) {
			balance = BalanceClient.died(track.who);
		}
		LastLook look = track.rig.shape == RagdollRig.Shape.HUMANOID ? LastLook.of(id, track.who != null && corpse(id) ? track.who : null) : null;
		if (balance == null && look != null) {
			track.limbsWere(look.turns(), look.head());
			if (look.armed()) {
				// (an illager whose arms were out has none to take out of the fold)
				track.tucks(0.0F);
			}
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (balance == null || minecraft.getCameraEntity() != null && minecraft.getCameraEntity().getId() == balance.id
			&& minecraft.options.getCameraType().isFirstPerson()) {
			// (your own body in first person wasn't drawn with it)
			return;
		}
		track.tucks(1.0F - balance.opened());
		if (BalanceDraw.shown(balance, 1.0F) > 0.0F) {
			org.joml.Quaternionf right = BalanceDraw.armWas(balance, true), left = BalanceDraw.armWas(balance, false);
			if (look != null) {
				track.limbsWere(new org.joml.Quaternionf[] {look.turns()[0], right, left, null, null}, look.head());
			} else {
				track.armsWere(right, left);
			}
		}
		track.handOver(balance.body.handover(track.rig), BalanceDraw.shown(balance, 1.0F), balance.until, null);
	}

	private static boolean corpse(int id) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && minecraft.level.getEntity(id) instanceof CorpseEntity;
	}

	/**
	 * How body {@code id} lay when its ragdoll was last heard of, for the rise that began {@code age} ticks ago to start from
	 * ({@link RisePose}), about the spot it's drawn at; null if it had none up to then.
	 */
	static @Nullable RagdollPose lay(int id, float age, float partialTicks, double x, double y, double z) {
		Track track = TRACKS.get(id);
		if (track == null || track.unseen > age + LAY_GAP && !(track.asleep && track.unseen <= age + ASLEEP_GAP && near(track, x, y, z))) {
			return null;
		}
		return track.laid(partialTicks, x, y, z, false, false, 0.0F).bend(track.drawnBends(partialTicks)).sized(track.pixel, track.settles(partialTicks)).steadied(track, partialTicks);
	}

	/** How the limbs of body {@code id} have been drawn as a ragdoll, null if it was none. */
	static @Nullable SteadyLimbs steady(int id) {
		Track track = TRACKS.get(id);
		return track == null ? null : track.steady;
	}

	/** A ragdoll that went quiet this long (ticks) before a rise isn't what it rises from. */
	private static final float LAY_GAP = 5.0F;
	/** As {@link #LAY_GAP} for one at rest: the server sends those only every 40 ticks, and they lie as they lay. */
	private static final float ASLEEP_GAP = 40.0F + LAY_GAP;
	/** One at rest further than this (blocks) from where its mob rises was carried off since: it isn't risen from. */
	private static final double ASLEEP_NEAR = 1.5;

	/** Whether the middle of {@code track}'s points is still about {@code x}, {@code y}, {@code z}. */
	private static boolean near(Track track, double x, double y, double z) {
		double mx = 0.0, my = 0.0, mz = 0.0;
		int n = track.rig.count;
		for (int i = 0; i < n; i++) {
			mx += track.now[i * 3];
			my += track.now[i * 3 + 1];
			mz += track.now[i * 3 + 2];
		}
		mx = mx / n - x;
		my = my / n - y;
		mz = mz / n - z;
		return mx * mx + my * my + mz * mz < ASLEEP_NEAR * ASLEEP_NEAR;
	}

	/** How far the middle of a sent body's points is from {@code entity} (blocks). */
	private static double middleFrom(RagdollSnapshot snapshot, Entity entity) {
		int n = snapshot.count();
		if (n == 0) {
			return 0.0;
		}
		double x = 0.0, y = 0.0, z = 0.0;
		for (int i = 0; i < n; i++) {
			x += snapshot.pointX(i);
			y += snapshot.pointY(i);
			z += snapshot.pointZ(i);
		}
		return entity.position().distanceTo(new net.minecraft.world.phys.Vec3(x / n, y / n, z / n));
	}

	private static void fill(double[] into, RagdollSnapshot snapshot) {
		for (int i = 0; i < snapshot.count(); i++) {
			into[i * 3] = snapshot.pointX(i);
			into[i * 3 + 1] = snapshot.pointY(i);
			into[i * 3 + 2] = snapshot.pointZ(i);
		}
	}

	private static void copy(double[] into, RagdollBody body) {
		for (int i = 0; i < body.rig.count; i++) {
			into[i * 3] = body.x[i];
			into[i * 3 + 1] = body.y[i];
			into[i * 3 + 2] = body.z[i];
		}
	}

	/** A body on the ground may stand its mob this far over its lowest point (blocks): the server's lift onto a step. */
	private static final double STAND_LIFT = 0.6;

	/**
	 * End of each client tick (Andy's pick, 2026-12-19, after a juggle whose foe was drawn 3 blocks from its box): a limp
	 * mob's box goes where its body is drawn, as the server puts it (MobRagdolls#write: under the middle of its torso, on
	 * its lowest point), instead of trailing behind on the game's own position updates, which come every few ticks and are
	 * eased into. So the crosshair, the lock-on and an air combo's follow-up find it where it is seen. The game's easing
	 * toward the older position is dropped; between ticks the box glides from last tick's spot to this one.
	 */
	private static void followBodies(Minecraft minecraft) {
		if (minecraft.level == null || TRACKS.isEmpty()) {
			return;
		}
		for (Int2ObjectMap.Entry<Track> entry : TRACKS.int2ObjectEntrySet()) {
			Track track = entry.getValue();
			if (track.asleep || track.unseen > 0 || track.rig.count < 4 || DragSim.active(entry.getIntKey())
				|| !(minecraft.level.getEntity(entry.getIntKey()) instanceof net.minecraft.world.entity.Mob mob)
				|| !com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(mob) || mob.isPassenger()) {
				continue;
			}
			double mx = 0.0, mz = 0.0, low = Double.MAX_VALUE;
			for (int i = 0; i < 4; i++) {
				mx += track.now[i * 3];
				mz += track.now[i * 3 + 2];
			}
			for (int i = 0; i < track.rig.count; i++) {
				low = Math.min(low, track.now[i * 3 + 1] - track.rig.radius[i]);
			}
			// lying on the ground, the server may have stood it up on a step: its height is left as the server has it
			double y = mob.onGround() && mob.getY() >= low && mob.getY() <= low + STAND_LIFT ? mob.getY() : low;
			mob.getInterpolation().cancel();
			mob.setPos(mx / 4.0, y, mz / 4.0);
		}
	}

	/** Start of each client tick: bodies not heard from last tick stand still; gone ones are forgotten. */
	private static void tick(Minecraft minecraft) {
		clock++;
		if (minecraft.level == null) {
			TRACKS.clear();
			return;
		}
		Iterator<Int2ObjectMap.Entry<Track>> it = TRACKS.int2ObjectEntrySet().iterator();
		while (it.hasNext()) {
			Int2ObjectMap.Entry<Track> entry = it.next();
			Track track = entry.getValue();
			Entity entity = minecraft.level.getEntity(entry.getIntKey());
			if (entity instanceof CorpseEntity rolled) {
				track.rolled(rolled.rolls());
			}
			// (held up by a meat hook too: hung still, with its head on the floor, it was drawn lying flat on the ground)
			track.settle(DragSim.active(entry.getIntKey()) || entity instanceof CorpseEntity hung && hung.onHook(),
				entity instanceof CorpseEntity corpse && corpse.keeling());
			track.seenFrom(minecraft.gameRenderer.mainCamera().position());
			if (!track.fresh) {
				System.arraycopy(track.now, 0, track.before, 0, track.now.length);
				track.steady.take(track.now, false);
				track.bendBefore = track.bendNow;
				if (++track.unseen > FORGET_TICKS && minecraft.level.getEntity(entry.getIntKey()) == null) {
					it.remove();
				}
			}
			track.fresh = false;
		}
		for (Int2ObjectMap.Entry<Track> entry : TRACKS.int2ObjectEntrySet()) {
			if (minecraft.level.getEntity(entry.getIntKey()) instanceof CorpseEntity corpse) {
				corpse.refreshDrawnBox();
			}
		}
	}
}
