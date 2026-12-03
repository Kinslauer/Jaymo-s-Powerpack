package com.jaymospowers.power.arsenal;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Powers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The Arsenal's own energy in the weapons it holds (Andy, 2026-12-03: "arsenal's weapons should now get a portal overlay
 * in either portal color/pattern ... only weapons in close stance, any ranged weapon in far ... only in hand while the
 * user has it and in third person, it is the user imbuing it with his energy"). Which light a held stack gets; the
 * client draws it in place of the enchantment shine ({@code client.fx.ImbuedItems}), and only on the hands, so a weapon
 * set down or dropped is a plain one again.
 * <p>
 * The colour follows the rifts' rule: the nether-portal swirl, or the End's stars for a corrupted Arsenal
 * ({@link ArsenalVoid}).
 */
public final class ArsenalImbue {
	public static final int NONE = 0, PORTAL = 1, VOID = 2;

	private ArsenalImbue() {
	}

	/** The light {@code player}'s held {@code stack} carries: Close's close weapons, Far's ranged ones, nothing otherwise. */
	public static int mode(Player player, ItemStack stack) {
		if (stack.isEmpty() || !Powers.has(player, ArsenalPower.INSTANCE) || !player.isAlive()) {
			return NONE;
		}
		boolean fits = switch (ArsenalLeaning.of(player)) {
			case ArsenalLeaning.CLOSE -> close(stack);
			case ArsenalLeaning.FAR -> ArsenalAirGuns.gun(stack);
			default -> false;
		};
		if (!fits) {
			return NONE;
		}
		return Fate.isCorrupted(player) ? VOID : PORTAL;
	}

	/** A close weapon: a blade, an axe, a spear or polearm, or a shield (the Grand Shield is one); never a gun or a bow. */
	static boolean close(ItemStack stack) {
		if (ArsenalAirGuns.gun(stack)) {
			return false;
		}
		BodyWeapons.Kind kind = BodyWeapons.kind(stack);
		return kind == BodyWeapons.Kind.BLADE || kind == BodyWeapons.Kind.AXE || kind == BodyWeapons.Kind.LONG || kind == BodyWeapons.Kind.SHIELD;
	}
}
