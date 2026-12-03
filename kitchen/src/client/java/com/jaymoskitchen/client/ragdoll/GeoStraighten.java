package com.jaymoskitchen.client.ragdoll;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * A GeckoLib body laid on a ragdoll (see {@link RagdollPose#geo}). GeckoLib draws each bone at the turn it was modelled
 * with plus whatever is set on it, so a body modelled hunched (a grave-gnawer bent double, a hag stooped, a drowned
 * slumped forward) kept its hunch on the ground and its limbs went off at the modelled angle on top of the physics'.
 */
public final class GeoStraighten {
	private GeoStraighten() {
	}

	/** A bone turned outright to {@code x, y, z} (radians, GeckoLib's way round), not on top of its modelled turn; no animated shift. */
	public static void set(BoneSnapshot bone, float x, float y, float z) {
		GeoBone b = bone.getBone();
		bone.setRotation(x - b.baseRotX(), y - b.baseRotY(), z - b.baseRotZ()).setTranslation(0.0F, 0.0F, 0.0F);
	}

	/**
	 * Everything {@code limbs} hang from (null ones skipped) stood straight: no pitch or roll (a modelled yaw kept), no
	 * animated shift. {@code person}: limbs in {@link RagdollPose}'s humanoid order (head, arms, legs); then the whole
	 * body is shifted front to back so the line from its shoulders to its hips runs through its middle, as the ragdoll's
	 * torso does, and a deep-chested body doesn't sink its back into the ground.
	 */
	public static void spine(BoneSnapshots bones, BoneSnapshot[] limbs, boolean person) {
		// Kept by identity: GeoBone's own hashCode hashes its parent and its children, which hash it back, so a HashSet of
		// bones overflows the stack the moment it hashes one.
		Set<GeoBone> done = Collections.newSetFromMap(new IdentityHashMap<>());
		Set<GeoBone> tops = Collections.newSetFromMap(new IdentityHashMap<>());
		for (BoneSnapshot limb : limbs) {
			if (limb == null) {
				continue;
			}
			for (GeoBone p = limb.getBone().parent(); p != null && done.add(p); p = p.parent()) {
				bones.get(p).setRotation(-p.baseRotX(), 0.0F, -p.baseRotZ()).setTranslation(0.0F, 0.0F, 0.0F);
				if (p.parent() == null) {
					tops.add(p);
				}
			}
		}
		if (!person || tops.isEmpty()) {
			return;
		}
		float z = 0.0F;
		int n = 0;
		for (int l = 1; l < limbs.length; l++) {
			if (limbs[l] != null) {
				z += limbs[l].getBone().pivotZ();
				n++;
			}
		}
		if (n == 0) {
			return;
		}
		float shift = -z / n;
		for (GeoBone top : tops) {
			bones.get(top).setTranslateZ(shift);
		}
	}
}
