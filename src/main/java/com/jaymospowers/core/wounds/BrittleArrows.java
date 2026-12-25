package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymoskitchen.archery.StuckArrows;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;

/**
 * Arrows stuck in a player that always snap when they're pulled out ({@link TakenCare#pullOwn}): those tagged with no chance
 * to come out whole ({@link #TAG}), as Jaymo's Kingdoms tags what a skeleton shoots from its quiver (Andy, 2026-12-25: "quiver
 * skeleton arrows should always break"). The game only counts the arrows in a body, so how many of them are these is kept
 * beside its count; when some of each are in, these come out first.
 */
public final class BrittleArrows {
	/** Kitchen's tag for an arrow's chance to come out of a body whole, at none. */
	public static final String TAG = StuckArrows.SALVAGE_TAG + "0";

	/** How many of the arrows in a player always snap. Saved, not synced. */
	static final AttachmentType<Integer> IN = AttachmentRegistry.create(JaymosPowers.id("brittle_arrows"),
		builder -> builder.persistent(Codec.INT));

	private BrittleArrows() {
	}

	/** {@code arrow} has just stuck in {@code player} (the game has counted it already). From {@code BrittleArrowMixin}. */
	public static void wentIn(Player player, AbstractArrow arrow) {
		// (arrows work loose by themselves: never more of these than were in before this one)
		int before = Math.min(player.getAttachedOrElse(IN, 0), Math.max(0, player.getArrowCount() - 1));
		set(player, before + (arrow.entityTags().contains(TAG) ? 1 : 0));
	}

	/** One arrow is coming out of {@code player} (still counted): whether it's one that always snaps, counted off if so. */
	static boolean takeOne(Player player) {
		int in = Math.min(player.getAttachedOrElse(IN, 0), player.getArrowCount());
		set(player, in - 1);
		return in > 0;
	}

	private static void set(Player player, int in) {
		if (in > 0) {
			player.setAttached(IN, in);
		} else {
			player.removeAttached(IN);
		}
	}
}
