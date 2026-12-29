package com.jaymospowers.power.wind;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;

/** The flight states. Shared by both sides (the client drives the flight; the server follows and validates). */
public enum WindFlight {
	/** On the ground or falling normally. */
	NONE,
	/** Floating: slow WASD movement, Jump rises, Sneak sinks. */
	HOVER,
	/** Fast flight in the look direction (hold Sprint to accelerate). */
	CRUISE,
	/** Cruise at 80%+ of top speed. */
	SONIC,
	/**
	 * Lost control: a turn too sharp for the speed sent the flyer tumbling end over end. Not flying (gravity and
	 * momentum have them; falls count), until they recover into a hover.
	 */
	TUMBLE;

	private static final WindFlight[] VALUES = values();

	public static WindFlight byId(int id) {
		return id >= 0 && id < VALUES.length ? VALUES[id] : null;
	}

	public boolean flying() {
		return this != NONE && this != TUMBLE;
	}

	/** Cruise or sonic: the superman pose, the trail and the lock apply. */
	public boolean fast() {
		return this == CRUISE || this == SONIC;
	}

	/**
	 * Whether the player may be flying right now. Flight ends when the player dies, rides something, sleeps, goes
	 * under water (eyes submerged; not while they're still on the way out of the water they took off from,
	 * {@link com.jaymospowers.core.WaterTakeOff}), wades into lava past the knees, is picked up and carried, or (0.15.31)
	 * goes down (Wounds). Same rule on both sides; Z Fighter's flight and Smoke's vapour go by it too.
	 */
	public static boolean canFly(Player player) {
		boolean rising = com.jaymospowers.core.WaterTakeOff.rising(player);
		return canTakeOff(player) && (rising || !player.isEyeInFluid(FluidTags.WATER));
	}

	/**
	 * Whether the player may start to fly right now: {@link #canFly}, but from under water too. Whoever starts one calls
	 * {@link com.jaymospowers.core.WaterTakeOff#begin}.
	 */
	public static boolean canTakeOff(Player player) {
		return player.isAlive()
			&& !player.isSpectator()
			&& !player.isPassenger()
			&& !player.isSleeping()
			&& !com.jaymospowers.core.Carry.isCarried(player)
			&& !com.jaymospowers.core.wounds.Downed.isDowned(player)
			&& player.getFluidHeight(FluidTags.LAVA) < 0.4;
	}
}
