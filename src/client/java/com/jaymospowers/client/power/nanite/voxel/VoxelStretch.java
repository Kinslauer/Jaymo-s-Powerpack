package com.jaymospowers.client.power.nanite.voxel;

import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;

/**
 * The grapple arm reaching out: the arm unravels into a chain of its own cubes. The hand goes out to the spot and grips
 * it; the cubes nearest the wrist peel off first and string out behind it, two by two in a slow twist, so the farther it
 * reaches the more of the arm is out on the chain and the less is left at the shoulder. Every cube keeps its own size:
 * a chain of nanites, never long glassy rods. Reaching farther than the arm has cubes for, the chain thins out (gaps
 * open between its cubes).
 *
 * The other arm can be out at the same time, snatching up what a nano tool just dug (see GrabLook): that's the second
 * reach.
 */
public final class VoxelStretch {
	private VoxelStretch() {
	}

	/**
	 * @param parts the parts that stretch (an arm and everything over it, like the sleeve)
	 * @param length how far out the end of the hand is (model pixels from the arm's joint, along the arm)
	 * @param wave how much the chain still waves as it flies out (0 taut, 1 just thrown)
	 * @param clock a steady clock (seconds), for the wave and the twist
	 * @param firstPerson drawn out from the corner of your screen (cubes near your eyes are drawn smaller)
	 * @param thick a short, thick reach (the grabbing arm): four strands packed twice as close, so it reads as an arm
	 *        reaching out rather than a line
	 */
	public record Reach(Set<ModelPart> parts, float length, float wave, float clock, boolean firstPerson, boolean thick) {
	}

	/**
	 * In first person the arm's joint is right in front of your eyes: there the chain's cubes (and the hand, coming back)
	 * are drawn smaller the nearer they are, so the ones by your face don't fill the view.
	 */
	private static float nearEyes(final Reach reach, final float y) {
		if (!reach.firstPerson()) {
			return 1.0F;
		}
		if (reach.thick()) {
			// (the grabbing arm comes right back to the corner: there it's gone, back off the screen)
			return Math.min(1.0F, Math.max(0.0F, (y / 16.0F - 0.25F) / 0.9F));
		}
		return Math.min(1.0F, Math.max(0.12F, (y / 16.0F + 0.1F) / 1.4F));
	}

	/** The arm being stretched while a model is drawn (null: none): the grapple arm. */
	public static @Nullable Reach active;
	/** The other arm, out at the same time (null: none): the arm grabbing what a nano tool dug. */
	public static @Nullable Reach second;

	/** Before drawing a posed player model: which of its arms are out right now. */
	public static void begin(final net.minecraft.client.model.Model model, final Object state) {
		active = com.jaymospowers.client.power.nanite.look.GrappleLook.reach(model, state);
		second = com.jaymospowers.client.power.nanite.look.GrabLook.reach(model, state);
	}

	/** After drawing it. */
	public static void end() {
		active = null;
		second = null;
	}

	/** The hand at the end stays its normal size (model pixels of the arm's far end). */
	private static final float HAND = 3.0F;
	/** Cubes around the arm in each row (a 4 by 4 arm's four sides), for numbering them. */
	private static final int AROUND = 16;
	/** How closely the chain packs its cubes (cubes per model pixel of chain), at most. */
	private static final float DENSEST = 2.0F;
	/** The chain's cubes are a little smaller than the arm's, and twist this tightly around the line (turns per pixel). */
	private static final float LINK = 0.8F;
	private static final float TWIST = 0.09F;
	/** How far off the line the two strands of the chain sit (model pixels). */
	private static final float STRANDS = 0.55F;
	/** A thick reach (the grabbing arm): packed twice as close, its four strands farther out, its cubes a little bigger. */
	private static final float THICK_DENSEST = 4.0F;
	private static final float THICK_STRANDS = 0.95F;
	private static final float THICK_LINK = 0.9F;

	/**
	 * The grapple arm as an Octo arm (Andy's nanite pick D4): how many struts it telescopes out in, how near a joint (model
	 * pixels) its cubes gather into a knuckle and how big they are there, how tight and small they pack along a strut,
	 * and how far the elbow bows the arm out (a share of its length).
	 */
	private static final float OCTO_STRUTS = 3.0F, OCTO_KNUCKLE = 0.9F, OCTO_KNUCKLE_SIZE = 1.35F, OCTO_ROD = 0.55F, OCTO_ROD_SIZE = 0.85F,
		OCTO_BEND = 0.12F;
	/** Longer than this (model pixels), it bows out no further: a strand you're hanging from is pulled taut. */
	private static final float OCTO_BENT = 80.0F;

	/** How far the elbow bows the arm out, this far {@code along} a chain so long (model pixels). */
	public static float bow(final float along, final float chain, final float wave) {
		return OCTO_BEND * Math.min(chain, OCTO_BENT) * (float) Math.sin(Math.PI * along / chain) * (1.0F - wave);
	}

	public static boolean stretches(final ModelPart part) {
		return reachFor(part) != null;
	}

	/** The reach this part is stretched by, or null. */
	public static @Nullable Reach reachFor(final ModelPart part) {
		if (active != null && active.parts().contains(part)) {
			return active;
		}
		return second != null && second.parts().contains(part) ? second : null;
	}

	/**
	 * Moves one cube of a stretched part. {@code cube} holds its middle (model pixels) on the way in, and on the way
	 * out its new middle followed by how much to size it along each axis.
	 *
	 * @param box the part's box: its middle, then its half size (model pixels)
	 * @param fill how much of its slot a cube normally fills
	 */
	public static void place(final Reach reach, final float[] box, final float fill, final float[] cube) {
		final float length = reach.length();
		final float top = box[1] - box[4];
		final float bottom = box[1] + box[4];
		final float hand = Math.min(HAND, box[4]);
		final float handStart = bottom - hand;
		cube[3] = 1.0F;
		cube[4] = 1.0F;
		cube[5] = 1.0F;
		final float chain = length - bottom;
		if (cube[1] > handStart) {
			// the hand: carried out to the end as it is, gripping the spot
			cube[1] += Math.max(0.0F, chain);
			final float near = nearEyes(reach, cube[1]);
			cube[3] = near;
			cube[4] = near;
			cube[5] = near;
			return;
		}
		if (chain <= 0.0F) {
			if (reach.firstPerson()) {
				final float near = nearEyes(reach, cube[1]);
				cube[3] = near;
				cube[4] = near;
				cube[5] = near;
			}
			return;
		}
		// which link of the chain this cube is: the rows nearest the wrist go out first, each row all the way round
		final int row = (int) Math.floor(handStart - cube[1]);
		final double angle = Math.atan2(cube[2] - box[2], cube[0] - box[0]);
		final int around = ((int) Math.floor((angle / (Math.PI * 2.0) + 0.5) * AROUND)) & (AROUND - 1);
		// (the sleeve is the arm's box grown by a quarter pixel each way: its cubes take the links in between)
		final boolean outer = Math.round(box[3] * 4.0F) % 2 == 1;
		final int slot = (row * AROUND + around) * 2 + (outer ? 1 : 0);
		final int slots = (int) Math.ceil(handStart - top) * AROUND * 2;
		final float density = Math.min(reach.thick() ? THICK_DENSEST : DENSEST, slots / chain);
		final float along = slot / density;
		if (along > chain) {
			// not needed out on the chain: still part of what's left of the arm (in first person, by your eyes: smaller)
			if (reach.firstPerson()) {
				final float near = nearEyes(reach, cube[1]);
				cube[3] = near;
				cube[4] = near;
				cube[5] = near;
			}
			return;
		}
		// out on the chain: back from the hand by its place along it, in a slow twist of two strands (four, thick)
		final float turn = reach.thick()
			? (float) (along * TWIST * Math.PI * 2.0) + (slot & 3) * (float) (Math.PI * 0.5)
			: (float) (along * TWIST * Math.PI * 2.0) + ((slot & 1) == 0 ? 0.0F : (float) Math.PI);
		final float strands = reach.thick() ? THICK_STRANDS : STRANDS;
		float sideX = (float) Math.cos(turn) * strands;
		float sideZ = (float) Math.sin(turn) * strands;
		if (reach.wave() > 0.0F) {
			// thrown out, it whips: a wave runs down the chain and dies away as it pulls taut
			final float swing = reach.wave() * Math.min(1.0F, along / 6.0F) * Math.min(1.0F, (chain - along) / 6.0F);
			sideX += swing * 2.2F * (float) Math.sin(along * 0.22F - reach.clock() * 26.0F);
			sideZ += swing * 1.2F * (float) Math.cos(along * 0.17F - reach.clock() * 21.0F);
		}
		float joint = 1.0F;
		if (!reach.thick()) {
			// (Andy's nanite pick D4) the grapple arm reaches like an Octo Core arm: struts of tightly packed cubes between
			// knuckled joints, telescoping out, and the whole arm bowed out in an elbow's bend once it pulls taut
			final float strut = chain / OCTO_STRUTS;
			final float into = along % strut;
			final boolean knuckle = into < OCTO_KNUCKLE || strut - into < OCTO_KNUCKLE;
			sideX *= knuckle ? 1.0F : OCTO_ROD;
			sideZ *= knuckle ? 1.0F : OCTO_ROD;
			joint = knuckle ? OCTO_KNUCKLE_SIZE : OCTO_ROD_SIZE;
			final float outward = box[0] < 0.0F ? -1.0F : 1.0F;
			sideX += outward * bow(along, chain, reach.wave());
		}
		cube[0] = box[0] + sideX;
		cube[1] = handStart + chain - along;
		cube[2] = box[2] + sideZ;
		final float size = (reach.thick() ? THICK_LINK : LINK) * joint * nearEyes(reach, cube[1]);
		cube[3] = size;
		cube[4] = size;
		cube[5] = size;
	}
}
