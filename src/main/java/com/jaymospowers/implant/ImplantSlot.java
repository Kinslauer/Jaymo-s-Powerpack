package com.jaymospowers.implant;

import com.jaymospowers.core.Dismember;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Dege's pick (2026-12-13, "slots: six"): where a part sits in the body. Eyes, each arm, legs, chest and spine. An arm or
 * leg slot takes an implant on top of the limb, or a whole prosthetic ({@link com.jaymospowers.core.Prosthetics}) in place
 * of a lost one; the chest holds the Reactor Implant ({@link com.jaymospowers.rig.RigImplant}).
 */
public enum ImplantSlot {
	EYES(0), RIGHT_ARM(Dismember.RIGHT_ARM), LEFT_ARM(Dismember.LEFT_ARM), LEGS(Dismember.LEGS), CHEST(0), SPINE(0);

	/** The {@link Dismember} bits of the limb under it (0 for none). */
	public final int limb;

	ImplantSlot(int limb) {
		this.limb = limb;
	}

	/** Its name in saves and lang keys. */
	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public Component label() {
		return Component.translatable("implant.jaymospowers.slot." + key());
	}

	public boolean arm() {
		return this == RIGHT_ARM || this == LEFT_ARM;
	}

	public static @Nullable ImplantSlot byKey(String key) {
		for (ImplantSlot slot : values()) {
			if (slot.key().equals(key)) {
				return slot;
			}
		}
		return null;
	}

	public static @Nullable ImplantSlot byIndex(int index) {
		return index >= 0 && index < values().length ? values()[index] : null;
	}
}
