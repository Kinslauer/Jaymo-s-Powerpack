package com.jaymospowers.client.dino;

import com.jaymoskitchen.client.ragdoll.RagdollPose;
import com.jaymospowers.dino.rig.DinoAnimIn;
import com.jaymospowers.dino.rig.Pose;
import com.jaymospowers.dino.rig.Skeleton;
import java.util.EnumMap;
import java.util.Map;
import org.joml.Matrix4f;

/**
 * Andy (2026-12-01): "the raptor had it's own issue that the dinos have across the board right now, of no ragdoll". A
 * dinosaur is drawn from its own skeleton, not the game's model parts, so Jaymo's Kitchen's ragdoll (which turns a
 * model's legs and head by their vanilla names) laid its body down but left it standing stiff inside it: legs out
 * straight, tail and neck rigid. Here a dinosaur's corpse, or one knocked limp, poses its own bones from the ragdoll:
 * <ul>
 * <li>legs (and a four-legged one's arms) swing where the ragdoll's legs swing, its neck and head where its head lolls;</li>
 * <li>lying still on its side it settles into the dead lie its death animation ends in ({@link
 * com.jaymospowers.dino.rig.DinoAnim}'s, mirrored when it lies on its other side), legs folded, neck and tail curled;</li>
 * <li>its tail and neck sag toward the ground, whichever way it lies or is held; its jaw hangs slack.</li>
 * </ul>
 */
final class DinoLimp {
	/** How far each neck and tail bone sags toward the ground (radians). */
	private static final float NECK_SAG = 0.08F, TAIL_SAG = 0.07F;
	/** The most its head and neck turn from the way the ragdoll's head lolls (radians), as the ragdoll's own head cone. */
	private static final float HEAD_REACH = 1.0F;
	/** Its death animation's time well past the fall: fully down, no settling bounce. */
	private static final float DEAD = 2.0F;

	private static final Map<com.jaymospowers.dino.entity.Species, DinoLimp> BY_SPECIES =
		new EnumMap<>(com.jaymospowers.dino.entity.Species.class);

	private final DinoModels.Entry entry;
	private final Skeleton sk;
	private final int body, head;
	private final int[] neck, tail;
	/** Each bone's partner on the other side (thigh_l and thigh_r), or itself. */
	private final int[] mirror;
	/** The bones the ragdoll's legs swing, in RagdollPose's limb order (right front, left front, right hind, left hind). */
	private final int[] legRoots = new int[5];
	/** Each of those legs' way as it stands (pivot to its lowest joint), x, y, z. */
	private final float[] legRest = new float[15];
	private final float restHeadPitch;
	private final float[] dead, physical;
	private final DinoAnimIn in = new DinoAnimIn();

	private DinoLimp(DinoModels.Entry entry) {
		this.entry = entry;
		this.sk = entry.model.skeleton;
		int n = sk.size();
		this.body = sk.index("body");
		this.head = sk.index("head");
		this.neck = sk.chain("neck");
		this.tail = sk.chain("tail");
		this.mirror = new int[n];
		for (int i = 0; i < n; i++) {
			String name = sk.names[i];
			int other = name.endsWith("_l") ? sk.index(name.substring(0, name.length() - 2) + "_r")
				: name.endsWith("_r") ? sk.index(name.substring(0, name.length() - 2) + "_l") : -1;
			this.mirror[i] = other >= 0 ? other : i;
		}
		java.util.Arrays.fill(legRoots, -1);
		leg(RagdollPose.RIGHT_FRONT, "arm_r", "hand_r", "forearm_r");
		leg(RagdollPose.LEFT_FRONT, "arm_l", "hand_l", "forearm_l");
		leg(RagdollPose.RIGHT_HIND, "thigh_r", "foot_r", "ankle_r", "shin_r");
		leg(RagdollPose.LEFT_HIND, "thigh_l", "foot_l", "ankle_l", "shin_l");
		// the ragdoll's head stands out level from its neck, lifted a little (RagdollRig's quadruped: snout to muzzle)
		com.jaymospowers.dino.entity.Species s = entry.species;
		this.restHeadPitch = (float) Math.atan2(0.2F * s.height, 2.2F * Math.min(s.width, s.height));
		this.dead = new float[n * 9];
		this.physical = new float[n * 9];
	}

	static DinoLimp of(DinoModels.Entry entry) {
		return BY_SPECIES.computeIfAbsent(entry.species, s -> new DinoLimp(entry));
	}

	/** Leg {@code limb} hinges at {@code root} and points to the first of {@code tips} the skeleton has. */
	private void leg(int limb, String root, String... tips) {
		int r = sk.index(root);
		if (r < 0) {
			return;
		}
		for (String tip : tips) {
			int t = sk.index(tip);
			if (t < 0) {
				continue;
			}
			float dx = sk.pivotX[t] - sk.pivotX[r], dy = sk.pivotY[t] - sk.pivotY[r], dz = sk.pivotZ[t] - sk.pivotZ[r];
			float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (l < 1.0E-4F) {
				continue;
			}
			legRoots[limb] = r;
			legRest[limb * 3] = dx / l;
			legRest[limb * 3 + 1] = dy / l;
			legRest[limb * 3 + 2] = dz / l;
			return;
		}
	}

	/** The bones (as DinoRenderer draws them) of a dinosaur lying as {@code rag} has it, into {@code out} if it fits. */
	float[] solve(RagdollPose rag, boolean saddled, boolean baby, float seed, float[] out) {
		Pose p = entry.pose;
		int n = sk.size();
		// the dead lie its death animation ends in, the body itself left level (the ragdoll lays the body down)
		in.reset();
		in.death = DEAD;
		in.saddled = saddled;
		in.baby = baby;
		in.seed = seed;
		entry.anim.apply(in, p);
		if (body >= 0) {
			p.rx[body] = p.ry[body] = p.rz[body] = 0.0F;
			p.tx[body] = p.ty[body] = p.tz[body] = 0.0F;
		}
		// it was animated rolled onto its left side (its left up): lying on its right side up, the other way round
		Matrix4f m = rag.body;
		boolean rightUp = m.m01() < 0.0F;
		for (int i = 0; i < n; i++) {
			int from = rightUp ? mirror[i] : i;
			float flip = rightUp ? -1.0F : 1.0F;
			int o = i * 9;
			dead[o] = p.rx[from];
			dead[o + 1] = p.ry[from] * flip;
			dead[o + 2] = p.rz[from] * flip;
			dead[o + 3] = p.tx[from] * flip;
			dead[o + 4] = p.ty[from];
			dead[o + 5] = p.tz[from];
			dead[o + 6] = p.sx[from];
			dead[o + 7] = p.sy[from];
			dead[o + 8] = p.sz[from];
		}
		// as the physics swings it: legs and head where the ragdoll's are, the rest as it stands
		java.util.Arrays.fill(physical, 0.0F);
		float[] d = new float[3], e = new float[3];
		for (int limb = RagdollPose.RIGHT_FRONT; limb <= RagdollPose.LEFT_HIND; limb++) {
			int bone = legRoots[limb];
			if (bone >= 0 && rag.limbDirection(limb, d)) {
				eulerTo(legRest[limb * 3], legRest[limb * 3 + 1], legRest[limb * 3 + 2], d[0], d[1], d[2], e);
				physical[bone * 9] = e[0];
				physical[bone * 9 + 1] = e[1];
				physical[bone * 9 + 2] = e[2];
			}
		}
		float lift = 0.0F, turn = 0.0F;
		if (rag.limbDirection(RagdollPose.HEAD, d)) {
			lift = clamp((float) Math.asin(Math.max(-1.0F, Math.min(1.0F, d[1]))) - restHeadPitch, HEAD_REACH);
			turn = clamp((float) Math.atan2(d[0], d[2]), HEAD_REACH);
		}
		// lying still on its side it lies as the dead do; moving (shoved, dragged, falling) the physics swings it
		float lie = rag.lying();
		p.reset();
		for (int i = 0; i < n; i++) {
			int o = i * 9;
			p.rx[i] = physical[o] + (dead[o] - physical[o]) * lie;
			p.ry[i] = physical[o + 1] + (dead[o + 1] - physical[o + 1]) * lie;
			p.rz[i] = physical[o + 2] + (dead[o + 2] - physical[o + 2]) * lie;
			p.tx[i] = dead[o + 3] * lie;
			p.ty[i] = dead[o + 4] * lie;
			p.tz[i] = dead[o + 5] * lie;
			// slack jaw, a hidden saddle, a baby's big head: as dead, however it lies
			p.sx[i] = dead[o + 6];
			p.sy[i] = dead[o + 7];
			p.sz[i] = dead[o + 8];
		}
		int jaw = sk.index("jaw");
		if (jaw >= 0) {
			p.rx[jaw] = dead[jaw * 9];
		}
		// its neck and head share the ragdoll's loll (raising it is a turn the other way about x)
		int shares = neck.length + (head >= 0 ? 1 : 0);
		float keep = 1.0F - lie;
		if (shares > 0) {
			for (int bone : neck) {
				p.rot(bone, -lift / shares * keep, turn / shares * keep, 0.0F);
			}
			p.rot(head, -lift / shares * keep, turn / shares * keep, 0.0F);
		}
		// neck and tail sag toward the ground: which way that is in the body, as the ragdoll holds it
		float gx = -m.m01(), gy = -m.m11();
		for (int bone : neck) {
			p.rot(bone, -NECK_SAG * gy, NECK_SAG * gx, 0.0F);
		}
		for (int bone : tail) {
			p.rot(bone, TAIL_SAG * gy, -TAIL_SAG * gx, 0.0F);
		}
		return entry.solveInto(out);
	}

	private static float clamp(float v, float most) {
		return Math.max(-most, Math.min(most, v));
	}

	/**
	 * The bone turn (x, y, z, applied z then y then x as Pose turns bones) that takes direction {@code a} to {@code d}, the
	 * shortest way (as Kitchen's RagdollPose turns a vanilla limb, in the dinosaur's own space: y up, +z forward).
	 */
	static void eulerTo(float ax, float ay, float az, float dx, float dy, float dz, float[] out) {
		float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dl < 1.0E-6F) {
			out[0] = out[1] = out[2] = 0.0F;
			return;
		}
		dx /= dl;
		dy /= dl;
		dz /= dl;
		float cx = ay * dz - az * dy, cy = az * dx - ax * dz, cz = ax * dy - ay * dx;
		float w = 1.0F + ax * dx + ay * dy + az * dz;
		if (w < 1.0E-5F) {
			// opposite: half a turn about any axis square to a
			if (Math.abs(ax) < 0.9F) {
				cx = 0.0F;
				cy = -az;
				cz = ay;
			} else {
				cx = az;
				cy = 0.0F;
				cz = -ax;
			}
			w = 0.0F;
		}
		float ql = (float) Math.sqrt(cx * cx + cy * cy + cz * cz + w * w);
		float qx = cx / ql, qy = cy / ql, qz = cz / ql, qw = w / ql;
		float m00 = 1.0F - 2.0F * (qy * qy + qz * qz);
		float m10 = 2.0F * (qx * qy + qz * qw);
		float m20 = 2.0F * (qx * qz - qy * qw);
		float m21 = 2.0F * (qy * qz + qx * qw);
		float m22 = 1.0F - 2.0F * (qx * qx + qy * qy);
		out[1] = (float) Math.asin(Math.max(-1.0F, Math.min(1.0F, -m20)));
		out[0] = (float) Math.atan2(m21, m22);
		out[2] = (float) Math.atan2(m10, m00);
	}
}
