package com.jaymospowers.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;

/**
 * Karma feeds corruption (Andy's pick D1, 2026-12-03, after inFAMOUS: "we really dont have a good way of corrupting
 * powers"). Jaymo's Kingdoms keeps a hidden Karma (light, blood, malice); every time it moves, Kingdoms calls
 * {@link #karma} (through its PowersCompat, by reflection, so neither mod needs the other). Blood and malice push the
 * power's corruption meter ({@link Fate#addCorruption}) up, light eases it back down while it isn't full:
 * <ul>
 * <li>a murder (Kingdoms' Justice, 12 blood) is about a tenth of the meter ({@link #PER_BLOOD});</li>
 * <li>a lie or a cruelty (3 malice) about a fiftieth ({@link #PER_MALICE});</li>
 * <li>light eases it the same way ({@link #PER_LIGHT}).</li>
 * </ul>
 * Like {@link DarkFeed}, Karma alone stops at {@link #CEILING}, short of the top: the last of it is the power's own
 * doing (Smog, the Storm, the Void Arsenal, Cryokinesis' kills, the Z Fighter's lessons, the darkness). Unlike the
 * darkness it can start a clean meter: a murderer's power begins to turn from the first one. Corrupted or purified
 * powers don't move, as with everything else on the meter.
 */
public final class KarmaFeed {
	/** Kingdoms' Karma weights, as it passes them. */
	public static final int LIGHT = 0, BLOOD = 1, MALICE = 2;
	/** Meter points per Karma point of blood, of malice; eased per point of light. */
	static final float PER_BLOOD = 0.85F, PER_MALICE = 0.67F, PER_LIGHT = 0.67F;
	/** The most Karma alone takes the meter to. */
	public static final int CEILING = DarkFeed.CEILING;

	/** What's left over under a whole meter point, each player (signed: up for the dark, down for light). Not kept. */
	private static final Map<UUID, Float> OWED = new HashMap<>();

	private KarmaFeed() {
	}

	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OWED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> OWED.clear());
	}

	/** (Kingdoms' Karma, by reflection) {@code player}'s Karma moved: {@code amount} of {@code weight} ({@link #LIGHT}, {@link #BLOOD}, {@link #MALICE}). */
	public static void karma(ServerPlayer player, int weight, float amount) {
		if (amount <= 0.0F || player.isCreative() || !Fate.canCorrupt(player)) {
			return;
		}
		float by = switch (weight) {
			case BLOOD -> amount * PER_BLOOD;
			case MALICE -> amount * PER_MALICE;
			case LIGHT -> -amount * PER_LIGHT;
			default -> 0.0F;
		};
		float owed = OWED.getOrDefault(player.getUUID(), 0.0F) + by;
		int whole = (int)owed;
		OWED.put(player.getUUID(), owed - whole);
		if (whole == 0) {
			return;
		}
		int meter = Fate.corruption(player);
		if (whole > 0) {
			// (Karma alone never fills it)
			whole = Math.min(whole, CEILING - meter);
			if (whole <= 0) {
				return;
			}
		}
		Fate.addCorruption(player, whole);
	}
}
