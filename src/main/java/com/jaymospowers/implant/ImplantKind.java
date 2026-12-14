package com.jaymospowers.implant;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Dege's picks (2026-12-13, "imps"): the five brass implants, steam town takes on the Cyberpunk 2077 mod's best-known
 * ones (ideas only: that mod is all rights reserved). Each has the slot it goes in and the strain it adds
 * ({@link Implants#strain}).
 */
public enum ImplantKind {
	/** Blades that snap out of the forearm (the mod's mantis blades). */
	BLADES("spring_blades", Place.ARM, 2),
	/** Zoom, marks on foes looked at, a villager's mood before you speak (the mod's optics). */
	EYEPIECE("brass_eyepiece", Place.EYES, 1),
	/** Fires the powder bombs you carry from the forearm (the mod's projectile launcher). */
	MORTAR("wrist_mortar", Place.ARM, 2),
	/** A few seconds where the world slows round you (the mod's Sandevistan). */
	ESCAPEMENT("escapement", Place.SPINE, 3),
	/** Jams a clockwork golem, a gun or an airship engine you look at (the mod's quickhacks, kept to machines). */
	KEY("tuning_key", Place.ARM, 1),
	/**
	 * (Andy's tail fighting picks, 2026-12-14) A steel tail grafted to the base of the spine, with a spring blade in its
	 * tip: the Cogtail's own (Kingdoms' {@code Cogtails}), and how anyone else gets a tail to fight with
	 * ({@code combat.tail.TailFighters}). Cut out, it's gone: it never grows back, it's fitted again.
	 */
	TAIL_GRAFT("tail_graft", Place.SPINE, 2);

	/** Where a kind can go. */
	public enum Place {
		ARM, EYES, SPINE
	}

	/** Its item's id (in this mod's namespace). */
	public final String id;
	public final Place place;
	/** How much strain it adds while fitted. */
	public final int strain;

	ImplantKind(String id, Place place, int strain) {
		this.id = id;
		this.place = place;
		this.strain = strain;
	}

	/** Whether it can go in {@code slot}. */
	public boolean fits(ImplantSlot slot) {
		return switch (this.place) {
			case ARM -> slot.arm();
			case EYES -> slot == ImplantSlot.EYES;
			case SPINE -> slot == ImplantSlot.SPINE;
		};
	}

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static @Nullable ImplantKind byKey(String key) {
		for (ImplantKind kind : values()) {
			if (kind.key().equals(key) || kind.id.equals(key)) {
				return kind;
			}
		}
		return null;
	}

	public static @Nullable ImplantKind byIndex(int index) {
		return index >= 0 && index < values().length ? values()[index] : null;
	}
}
