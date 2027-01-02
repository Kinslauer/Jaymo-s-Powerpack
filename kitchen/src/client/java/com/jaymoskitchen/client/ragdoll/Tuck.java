package com.jaymoskitchen.client.ragdoll;

import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Where a body's two free arms are as they come out of the pair folded on its chest ({@link BalanceDraw#tuck}). Only the body's own
 * model has the pair; what else is posed from the same state and has arms (armour, the player's model under an illager-born's) goes
 * by what the body's said last, so sleeves and what a hand holds come off the chest with the arm.
 */
final class Tuck {
	/** Whether the body had its arms folded, and whether it's known where. */
	private boolean folded, known;
	private final Vector3f[] at = {new Vector3f(), new Vector3f()};
	private final Quaternionf[] turn = {new Quaternionf(), new Quaternionf()};

	/** As {@link RagdollPose#unfoldArms}, or for a model that has no pair but goes with one ({@code tuck}): whether its arms come out of the fold. */
	static boolean opens(ModelPart root, @Nullable Tuck tuck) {
		if (RagdollPose.pair(root) == null) {
			return tuck != null && tuck.folded && tuck.known && root.hasChild("right_arm") && root.hasChild("left_arm");
		}
		boolean folded = RagdollPose.unfoldArms(root);
		if (tuck != null) {
			tuck.folded = folded;
		}
		return folded;
	}

	/** Where the right arm or the left is in the fold, of a model whose arms {@link #opens}. */
	static void of(ModelPart root, boolean right, @Nullable Tuck tuck, Vector3f at, Quaternionf turn) {
		int i = right ? 0 : 1;
		if (RagdollPose.pair(root) != null) {
			BalanceDraw.tuck(root, right, at, turn);
			if (tuck != null) {
				tuck.at[i].set(at);
				tuck.turn[i].set(turn);
				tuck.known |= !right;
			}
		} else if (tuck != null) {
			at.set(tuck.at[i]);
			turn.set(tuck.turn[i]);
		}
	}
}
