package com.jaymospowers.core;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.wounds.Exhaustion;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;

/**
 * Andy's picks D4 and D5 (2026-12-03, after inFAMOUS): a power laid on someone downed. Jaymo's Kingdoms puts the three on
 * the body menu (its {@code PowerTouch}: mend, bind, drain) and keeps the Karma, the knots and the law; this is Powers' half,
 * called by reflection, so neither mod needs the other:
 * <ul>
 * <li>{@link #has}: whether a player has a power to lay on anyone;</li>
 * <li>{@link #drained}: draining someone pulls the power's reserve back out of them. Powers run on cooldowns, not a bar,
 * so every cooldown the power has running ends ({@link Power#refresh}), the items' too (an ender pearl, a shield), and
 * exhaustion eases a step ({@link Exhaustion#ease}).</li>
 * </ul>
 */
public final class PowerTouch {
	private PowerTouch() {
	}

	/** Whether {@code player} has a power. */
	public static boolean has(Player player) {
		return Powers.of(player) != null;
	}

	/** The power's colour (0xRRGGBB), for the touch's light; white without one. */
	public static int colour(Player player) {
		Power power = Powers.of(player);
		return power == null ? 0xFFFFFF : power.color() & 0xFFFFFF;
	}

	/** {@code player} drained someone: the power's cooldowns end, the items' too, and exhaustion eases a step. */
	public static void drained(ServerPlayer player) {
		Power power = Powers.of(player);
		if (power != null) {
			power.refresh(player);
		}
		ItemCooldowns items = player.getCooldowns();
		Set<Identifier> groups = new HashSet<>();
		for (ItemStack stack : player.getInventory()) {
			if (!stack.isEmpty() && items.isOnCooldown(stack)) {
				groups.add(items.getCooldownGroup(stack));
			}
		}
		groups.forEach(items::removeCooldown);
		Exhaustion.ease(player);
	}
}
