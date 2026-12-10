package com.jaymoskitchen.pw.core.jump;

import net.minecraft.world.entity.player.Player;

/** Stand-in for Powers' power jumps: none in Kitchen. */
public final class PowerJump {
	public static final byte NONE = 0;

	private PowerJump() {
	}

	public static byte kindOf(Player player) {
		return NONE;
	}
}
