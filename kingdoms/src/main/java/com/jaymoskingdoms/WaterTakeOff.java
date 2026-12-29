package com.jaymoskingdoms;

import com.google.common.collect.MapMaker;
import java.util.Map;
import net.minecraft.world.entity.player.Player;

/**
 * Taking off from the water (Andy, 2026-12-29: "im unable to take flight from the water with any power it seems"). A flight
 * ends when its flyer goes into the water, and that same rule used to refuse one begun there. A flight begun in the water
 * calls {@link #begin}: the water doesn't end it until it has been out of it for {@link #DRY_TICKS}, and from then on going
 * back in ends it as ever. Each side keeps its own. (Powers has the same for its flights.)
 */
public final class WaterTakeOff {
	/** Out of the water this long (ticks), the take-off is over (long enough that bobbing at the surface doesn't end it). */
	public static final int DRY_TICKS = 10;

	/** The last tick each one taking off was in the water. (Keyed by the very player: in a single player game both sides' have one id.) */
	private static final Map<Player, Integer> WET = new MapMaker().weakKeys().makeMap();

	private WaterTakeOff() {
	}

	/** {@code player} starts to fly: if that's in the water, it lets them. */
	public static void begin(Player player) {
		if (player.isInWater()) {
			WET.put(player, player.tickCount);
		} else {
			WET.remove(player);
		}
	}

	/** Whether {@code player} is still on the way out of the water they took off from. Asked every tick of a flight (left unasked, it lapses). */
	public static boolean rising(Player player) {
		Integer last = WET.get(player);
		if (last == null) {
			return false;
		}
		int since = player.tickCount - last;
		if (since < 0 || since > DRY_TICKS) {
			WET.remove(player);
			return false;
		}
		if (player.isInWater()) {
			WET.put(player, player.tickCount);
		}
		return true;
	}

	/** Whether the water {@code player} is in ends a flight: they're in it, and didn't take off from it. */
	public static boolean ends(Player player) {
		boolean rising = rising(player);
		return player.isInWater() && !rising;
	}
}
