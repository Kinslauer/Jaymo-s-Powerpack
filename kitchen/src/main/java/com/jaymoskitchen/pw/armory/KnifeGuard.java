package com.jaymoskitchen.pw.armory;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/** Stand-in for Powers' KnifeGuard in Kitchen's port: Vanilla+ has none of it. */
public final class KnifeGuard {
	private KnifeGuard() {}

	public static boolean guards(Item item) { return false; }
	public static boolean isKnife(Item item) { return false; }
	public static boolean ownUse(Item item) { return false; }
	public static InteractionResult raise(Player player, InteractionHand hand) { return InteractionResult.PASS; }
	public static InteractionResult use(Player player, InteractionHand hand) { return InteractionResult.PASS; }
}
