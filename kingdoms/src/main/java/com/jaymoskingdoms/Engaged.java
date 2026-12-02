package com.jaymoskingdoms;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Andy (2026-12-02), after Grigory swung at him, greeted him with "well met, traveller" and opened his trade screen
 * mid-fight: "in direct combat, there shouldnt be menus opening", and "if hostile they should stay hostile, until defeated,
 * disarmed or if they are unable to get to you". Direct combat between someone and a player: a scrap of
 * {@link Retaliation}'s between them, or blows traded either way within {@link #FRESH}. While it lasts no talk menu, trade
 * screen or greeting opens on them ({@link TalkBusy#refuse}, {@code McaCombatHushMixin}), the player's social wheel offers
 * nothing to say to them ({@link Hails#acts}), and they don't chatter at the player ({@link Quips}).
 */
public final class Engaged {
	/** A blow this recent, either way, means you're still fighting. */
	static final int FRESH = 20 * 10;

	private Engaged() {
	}

	/** {@code who} and {@code player} are in direct combat just now. Server side only (false on the client). */
	public static boolean with(LivingEntity who, Player player) {
		if (!(player instanceof ServerPlayer sp) || who == player || !who.isAlive()) {
			return false;
		}
		return Retaliation.brawlingWith(who, sp) || struck(who, player) || struck(player, who);
	}

	/** {@code by} hurt {@code hurt} within {@link #FRESH}. */
	private static boolean struck(LivingEntity hurt, LivingEntity by) {
		return hurt.getLastHurtByMob() == by && hurt.tickCount - hurt.getLastHurtByMobTimestamp() <= FRESH;
	}
}
