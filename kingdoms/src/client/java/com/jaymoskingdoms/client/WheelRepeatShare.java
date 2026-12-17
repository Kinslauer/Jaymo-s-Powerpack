package com.jaymoskingdoms.client;

import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Hands a pick made in one of our wheels that Jaymo's Powers' ] wheel opens (the horse and dog wheels) to Powers, so a tap of
 * ] makes it again (Andy, 2026-12-10: a tap "should always get you the last action"). Without Powers it does nothing.
 */
public final class WheelRepeatShare {
	/** Powers' {@code WheelRepeat.SHARE}: a {@code BiConsumer<String, Runnable>} of the ] wheel slot's name and the pick. */
	private static final String SHARE = "jaymospowers:wheel_repeat";

	private WheelRepeatShare() {
	}

	/** Powers' {@code WheelRepeat.ARM_SHARE}: a {@code Predicate<Object[]>} of the slot's name, the pick's name, the pick and "from the wheel". */
	private static final String ARM_SHARE = "jaymospowers:wheel_arm";

	/**
	 * (Andy, 2026-12-17: "When selecting anything from the ] wheel, it should tell you what is selected, then your next press
	 * of ] or control activates it... you can't ready a spell") {@code pick} (called {@code name}) was chosen in the menu the ]
	 * wheel's slot {@code slot} opens: if the ] wheel opened that menu ({@code fromWheel}, or Powers saw it open it), Powers
	 * readies it for the next press of ] or its Wheel pick key and says so (true: don't make it now). Else it's remembered for
	 * a tap of ] as {@link #remember} does, and false: make it now. Without Powers, false.
	 */
	@SuppressWarnings("unchecked")
	public static boolean arm(String slot, net.minecraft.network.chat.Component name, Runnable pick, boolean fromWheel) {
		if (FabricLoader.getInstance().getObjectShare().get(ARM_SHARE) instanceof java.util.function.Predicate<?> share) {
			return ((java.util.function.Predicate<Object[]>)share).test(new Object[] {slot, name, pick, fromWheel});
		}
		remember(slot, pick);
		return false;
	}

	/** {@code pick} was made in the menu the ] wheel's slot {@code slot} ({@code "horse"}, {@code "dog"}) opens. */
	@SuppressWarnings("unchecked")
	public static void remember(String slot, Runnable pick) {
		if (FabricLoader.getInstance().getObjectShare().get(SHARE) instanceof BiConsumer<?, ?> share) {
			((BiConsumer<String, Runnable>)share).accept(slot, pick);
		}
	}
}
