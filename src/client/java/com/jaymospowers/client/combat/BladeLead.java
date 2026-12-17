package com.jaymospowers.client.combat;

import com.jaymospowers.client.mixin.ItemLayerRenderStateAccessor;
import com.jaymospowers.client.mixin.ItemStackRenderStateAccessor;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.combat.Blows;
import com.jaymospowers.combat.WeaponKind;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A blade's swing leads with its point (Andy, 2026-12-17: "the weapons arent swinging correctly, the point should lead";
 * his pick s1: every slash and chop turned so the blade points out along the swing, tip first, ahead of the hand through
 * the arc, crossing the target at the hit; thrusts straight out tip first). The swings' clips move the arms but most
 * leave the held weapon as a resting hand holds it, square across the forearm, so through a cut the blade stood up
 * off the arm and the flat or the hilt went first.
 * <p>
 * While a melee swing plays (Better Combat's or ours, on you, everyone else, the Within editor's figures and the
 * pack's NPCs) the held blade is turned in the hand, as it's drawn, so that it runs out from the fist in line with the
 * forearm, its point tipped {@link #LEAD} ahead into the way the arm is sweeping (by how fast: none when still) and its
 * edge, not its flat, facing that way. A thrust's arm sweeps little, so its blade goes straight out along the arm. It
 * eases in as the swing starts and back out after ({@link #EASE_IN}, {@link #EASE_OUT}), so the guard between swings
 * is as it was. A clip that turns the weapon itself (a twirl, a flip, a reversed grip) is left alone, and so is anything
 * without a blade ({@link Blows#blade}: maces, hammers and staves crush, whichever way they face).
 * <p>
 * Only the drawing changes: where a blow lands is the server's ({@code combat.Blows#edge}). The blade is taken to lie
 * along its item picture's diagonal, handle low and point high, as every flat weapon picture in Minecraft does, turned
 * by its model's own hold for the hand; a weapon whose model is built otherwise may sit off the line.
 */
public final class BladeLead {
	// ===== the knobs ================================================================================================
	/** How far ahead of the forearm's line the point leads at a full sweep (radians). */
	static final float LEAD = (float) Math.toRadians(20.0);
	/** A sweep this fast (radians a second, the forearm's turn) leads by the whole {@link #LEAD}; slower, by its share. */
	static final float FULL_SWEEP = 7.0F;
	/** How quickly the turn comes in as a swing starts, and goes as it ends (shares a second). */
	static final float EASE_IN = 12.0F, EASE_OUT = 6.0F;
	/** How quickly the sweep's direction is followed (a second's share kept each second): smooths a frame's jitter. */
	static final float FOLLOW = 25.0F;
	// ================================================================================================================

	/** On a render state: a melee swing is playing on this body and leaves its held weapon's turn to us. */
	private static final RenderStateDataKey<Boolean> SWINGING = RenderStateDataKey.create(() -> "jaymospowers:blade_lead");
	/** On a render state: the body's entity id, to follow its forearm from frame to frame. */
	private static final RenderStateDataKey<Integer> BODY = RenderStateDataKey.create(() -> "jaymospowers:blade_lead_body");

	/** Each swinging body's arm, followed from frame to frame, by entity id and hand. */
	private static final Map<Long, Track> TRACKS = new HashMap<>();
	/** The last frame's time (nanoseconds), to let go of bodies no longer drawn. */
	private static long lastSweep;

	private static final class Track {
		/** The forearm's line last frame (drawing space), the sweep's direction followed, and the edge's. */
		final Vector3f forearm = new Vector3f();
		final Vector3f sweep = new Vector3f();
		final Vector3f edge = new Vector3f();
		boolean started;
		boolean hasEdge;
		float speed;
		/** How far the turn has come in (0 none, 1 whole). */
		float weight;
		long seen;
	}

	private BladeLead() {
	}

	/** (from ArmedAvatarRendererMixin) A player, or a copy of one, swinging a melee attack that leaves its weapon's turn to us. */
	public static void extract(Avatar entity, AvatarRenderState state) {
		boolean swinging = CombatAnimCompat.attack(entity) != null
			&& !CombatAnimCompat.itemTurned(entity, false) && !CombatAnimCompat.itemTurned(entity, true);
		mark(state, entity.getId(), swinging);
	}

	/**
	 * (Jaymo's Kingdoms, by reflection, as its NPCs are posed) Whether the mob {@code entityId} drawn on {@code state} is
	 * swinging a melee attack now. Its clips never turn the held item, so the blade is ours to lead.
	 */
	public static void mark(Object state, int entityId, boolean swinging) {
		if (state instanceof net.minecraft.client.renderer.entity.state.EntityRenderState render) {
			render.setData(SWINGING, swinging ? Boolean.TRUE : null);
			render.setData(BODY, entityId);
		}
	}

	/**
	 * (from ItemInHandLayer, just before the held item is drawn) Turns the blade in {@code arm}'s hand to lead the swing,
	 * as above; {@code pose} is the hand's, as the layer leaves it for the item.
	 */
	public static void turn(ArmedEntityRenderState state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose) {
		Integer body = state.getData(BODY);
		if (body == null || stack.isEmpty()) {
			return;
		}
		long key = ((long) body << 1) | (arm == HumanoidArm.LEFT ? 1L : 0L);
		boolean swinging = Boolean.TRUE.equals(state.getData(SWINGING));
		Track track = TRACKS.get(key);
		if (track == null && !swinging) {
			return;
		}
		WeaponKind kind = WeaponKind.of(stack);
		if (kind == null || Blows.blade(kind) == null) {
			return;
		}
		long now = System.nanoTime();
		forget(now);
		if (track == null) {
			track = new Track();
			TRACKS.put(key, track);
		}
		float seconds = track.seen == 0L ? 0.0F : Math.min(0.1F, (now - track.seen) / 1.0E9F);
		track.seen = now;
		// the turn eases in as the swing starts and out after it
		track.weight = swinging ? Math.min(1.0F, track.weight + seconds * EASE_IN) : Math.max(0.0F, track.weight - seconds * EASE_OUT);
		if (!swinging && track.weight <= 0.0F) {
			TRACKS.remove(key);
			return;
		}
		Vector3f bladeHeld = bladeInHand(item, arm);
		if (bladeHeld == null) {
			return;
		}
		Matrix3f drawn = new Matrix3f(pose.last().pose());
		Matrix3f back = new Matrix3f(drawn);
		if (Math.abs(back.determinant()) < 1.0E-9F) {
			return;
		}
		back.invert();
		// the forearm runs along the hand's own Y; the layer turned the item's frame (X -90, then Y 180) before this
		Vector3f forearm = drawn.transform(new Vector3f(0.0F, 0.0F, -1.0F)).normalize();
		follow(track, forearm, seconds);
		// where the point goes: out along the forearm, tipped ahead into the sweep by how fast it sweeps
		float lead = LEAD * Math.min(1.0F, track.speed / FULL_SWEEP);
		Vector3f aim = new Vector3f(forearm);
		if (track.hasEdge) {
			aim.add(new Vector3f(track.sweep).mul((float) Math.tan(lead)));
		}
		aim.normalize();
		// into the item's frame, as drawn now
		Vector3f aimHeld = back.transform(new Vector3f(aim)).normalize();
		Quaternionf turnTo = new Quaternionf().rotationTo(bladeHeld, aimHeld);
		if (track.hasEdge) {
			// then spun about the blade so its edge, not its flat, meets the way it sweeps
			Vector3f flatHeld = flatInHand(item, arm);
			Vector3f edgeWant = back.transform(new Vector3f(track.edge));
			edgeWant.sub(new Vector3f(aimHeld).mul(edgeWant.dot(aimHeld)));
			if (flatHeld != null && edgeWant.lengthSquared() > 1.0E-6F) {
				edgeWant.normalize();
				Vector3f edgeNow = turnTo.transform(new Vector3f(bladeHeld).cross(flatHeld)).normalize();
				// (a blade has two edges: whichever is nearer meets it)
				if (edgeNow.dot(edgeWant) < 0.0F) {
					edgeWant.negate();
				}
				float spin = (float) Math.atan2(new Vector3f(edgeNow).cross(edgeWant).dot(aimHeld), edgeNow.dot(edgeWant));
				turnTo.premul(new Quaternionf().fromAxisAngleRad(aimHeld, spin));
			}
		}
		pose.last().rotate(new Quaternionf().slerp(turnTo, smooth(track.weight)));
	}

	/** Follows the forearm's sweep: its direction across the forearm (smoothed) and how fast it turns. */
	private static void follow(Track track, Vector3f forearm, float seconds) {
		if (!track.started || seconds <= 0.0F) {
			track.forearm.set(forearm);
			track.started = true;
			return;
		}
		Vector3f moved = new Vector3f(forearm).sub(track.forearm).div(seconds);
		track.forearm.set(forearm);
		// (only the part across the forearm sweeps the point; along it the arm only reaches)
		moved.sub(new Vector3f(forearm).mul(moved.dot(forearm)));
		float speed = moved.length();
		float keep = (float) Math.exp(-FOLLOW * seconds);
		track.speed = track.speed * keep + speed * (1.0F - keep);
		if (speed > 0.5F) {
			Vector3f way = moved.normalize();
			if (track.hasEdge) {
				track.sweep.mul(keep).add(way.mul(1.0F - keep));
				track.sweep.sub(new Vector3f(forearm).mul(track.sweep.dot(forearm)));
				if (track.sweep.lengthSquared() > 1.0E-6F) {
					track.sweep.normalize();
				}
			} else {
				track.sweep.set(way);
				track.hasEdge = true;
			}
			track.edge.set(track.sweep);
		}
	}

	/** The blade's line in the hand's item frame (as drawn, before its model's hold): handle low, point high, turned by the hold. */
	private static @Nullable Vector3f bladeInHand(ItemStackRenderState item, HumanoidArm arm) {
		ItemTransform hold = hold(item);
		return hold == null ? null : held(hold, arm, new Vector3f(1.0F, 1.0F, 0.0F).normalize());
	}

	/** The flat of the blade's face (the item picture's own face), in the same frame. */
	private static @Nullable Vector3f flatInHand(ItemStackRenderState item, HumanoidArm arm) {
		ItemTransform hold = hold(item);
		return hold == null ? null : held(hold, arm, new Vector3f(0.0F, 0.0F, 1.0F));
	}

	private static @Nullable ItemTransform hold(ItemStackRenderState item) {
		ItemStackRenderState.LayerRenderState[] layers = ((ItemStackRenderStateAccessor) item).jaymospowers$layers();
		if (((ItemStackRenderStateAccessor) item).jaymospowers$activeLayerCount() <= 0 || layers == null || layers.length == 0 || layers[0] == null) {
			return null;
		}
		return ((ItemLayerRenderStateAccessor) layers[0]).jaymospowers$itemTransform();
	}

	/**
	 * {@code v} turned as the model's hold turns it (degrees, X then Y then Z, as ItemTransform applies them; a left
	 * hand's hold mirrored, its Y and Z turns the other way, as ItemTransform mirrors it).
	 */
	private static Vector3f held(ItemTransform hold, HumanoidArm arm, Vector3f v) {
		org.joml.Vector3fc r = hold.rotation();
		float flip = arm == HumanoidArm.LEFT ? -1.0F : 1.0F;
		Quaternionf q = new Quaternionf().rotationXYZ((float) Math.toRadians(r.x()), (float) Math.toRadians(flip * r.y()),
			(float) Math.toRadians(flip * r.z()));
		return q.transform(v);
	}

	/** Eases a share in and out, so the turn neither snaps on nor off. */
	private static float smooth(float share) {
		return share * share * (3.0F - 2.0F * share);
	}

	/** Lets go of bodies no longer drawn (a second unseen). */
	private static void forget(long now) {
		if (now - lastSweep < 1_000_000_000L) {
			return;
		}
		lastSweep = now;
		TRACKS.values().removeIf(track -> now - track.seen > 1_000_000_000L);
	}
}
