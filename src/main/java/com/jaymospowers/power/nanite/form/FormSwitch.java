package com.jaymospowers.power.nanite.form;

/**
 * Switching straight from one form into another. From most forms, another form's key or the power wheel takes you
 * straight into it, and so does its gesture, unless that gesture is one of your form's own controls (jump and crouch fly
 * the swarm and the thrusters up and down): there the form's own use wins, and only the key or the
 * wheel switches. The form you were in lets go on the way (a bridge pulls back in, a glide ends), and only once
 * the new form is sure to start: the world still checks room and energy (see NanoServer). Both sides ask this, so your
 * game and the world agree on what a press does. (The Unbound is its own thing: nothing here takes you out of it.)
 */
public final class FormSwitch {
	private FormSwitch() {
	}

	/** Forms that are as good as your own body here (the letters, the old landing splash): nothing to let go of on the way. */
	public static boolean own(final NanoForm form) {
		return form == NanoForm.HUMAN || form == NanoForm.CUSHION || form == NanoForm.SAY;
	}

	/**
	 * Up in the air on its own power: from these, only into something that also manages up there (the building platform
	 * counts: it comes in as you change, and you'd fall).
	 */
	private static boolean airborne(final NanoForm form) {
		return form == NanoForm.GLIDER || form == NanoForm.THRUST || form == NanoForm.GRAPPLE || form == NanoForm.PLATFORM;
	}

	/**
	 * Forms you can take on in mid-air without falling as something that can't fly or land softly: the thrusters, the
	 * glider, the swarm, the nanite legs (they take any fall), the grapple arm and the building platform.
	 */
	public static boolean airSafe(final NanoForm form) {
		return form == NanoForm.THRUST || form == NanoForm.GLIDER || form == NanoForm.SWARM || form == NanoForm.LEGS
			|| form == NanoForm.GRAPPLE || form == NanoForm.PLATFORM;
	}

	/**
	 * Can a power's key (or the power wheel) take you from this form into that one? Not out of a boat (the water decides
	 * that), not from the air into something that stands on the ground or copies something (you'd fall as it), and not
	 * between a bridge and the building platform (both are built of your blocks: let go of one first). Changing into the same form again
	 * is up to the power itself (another mob, another block, a new grapple hold, the letters again).
	 */
	public static boolean byKey(final NanoForm from, final NanoForm to) {
		if (from == to || from == NanoForm.BOAT) {
			return false;
		}
		if (own(from)) {
			return true;
		}
		if (airborne(from)) {
			return airSafe(to);
		}
		// (the bridge and the building platform are both blocks of you: one comes in before the other goes up)
		return !(from == NanoForm.BRIDGE && to == NanoForm.PLATFORM);
	}

	/** Crouch + jump, the swarm's gesture: not on thrusters (that's down and up), the grapple arm or the platform, nor in the legs form (its legs rise). */
	public static boolean swarmGesture(final NanoForm from) {
		return byKey(from, NanoForm.SWARM) && from != NanoForm.THRUST && from != NanoForm.GRAPPLE && from != NanoForm.PLATFORM
			&& !NanoArms.legsForm(from);
	}

	/**
	 * Two quick jumps, the thrusters' gesture: not as a swarm (jump flies it up), nor from the nanite legs, whose jumps are
	 * jumps. (Gliding, one
	 * jump lights them, and on them two jumps cut them: see NanoInput.)
	 */
	public static boolean thrustGesture(final NanoForm from) {
		return byKey(from, NanoForm.THRUST) && !NanoArms.legsForm(from) && from != NanoForm.SWARM && from != NanoForm.GLIDER
			&& from != NanoForm.PLATFORM;
	}

	/**
	 * Double-tap crouch, copying what you look at: not up in the air on your own power, and not where crouch is the form's
	 * own (see crouchIsOwn). As a block or a mob it's another mob, or changing back (see NanoInput.doubleTap).
	 */
	public static boolean copyGesture(final NanoForm from) {
		return from == NanoForm.BLOCK || from == NanoForm.MOB || byKey(from, NanoForm.MOB) && !crouchIsOwn(from);
	}

	/**
	 * Forms whose own controls include the crouch key: the swarm, the thrusters and the platform go down with it, up on the six
	 * legs you get lower with it, and the grapple arm lets out strand with it. A double tap there is two of those, not a copy.
	 */
	public static boolean crouchIsOwn(final NanoForm form) {
		return form == NanoForm.SWARM || form == NanoForm.THRUST || form == NanoForm.RISEN || form == NanoForm.GRAPPLE
			|| form == NanoForm.PLATFORM;
	}

	/** The copy key (or the wheel's copy): the gesture's forms, and the swarm too. */
	public static boolean copyKey(final NanoForm from) {
		return from == NanoForm.BLOCK || from == NanoForm.MOB || byKey(from, NanoForm.MOB);
	}
}
