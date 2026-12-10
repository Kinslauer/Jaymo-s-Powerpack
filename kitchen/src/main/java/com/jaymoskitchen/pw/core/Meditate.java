package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;

/** Stand-in for Powers' meditation: never set in Kitchen. */
public final class Meditate {
	public record State(long since, int kind, int combos, int pose, float seatYaw) {
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("freerun_meditating_unused"));

	private Meditate() {
	}
}
