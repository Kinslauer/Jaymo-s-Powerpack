package com.jaymospowers.client.power.nanite.gadget;

import com.jaymospowers.power.nanite.gadget.Trackers;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * On your screen: the creatures (and players) you've tagged show through walls with an amethyst outline, and your quarry
 * (a hunt leader's marked beast, a Ranger's tracked favoured foe) with an amber one.
 */
public final class TrackerClient {
	private TrackerClient() {
	}

	/** The tag outline's color: nanite amethyst; a quarry's: hunter's amber. */
	public static final int COLOR = 0xBB45FF, QUARRY_COLOR = 0xE8A23C;

	/** Tagged by you, now? */
	public static boolean tagged(final Entity entity) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || entity == minecraft.player) {
			return false;
		}
		return Trackers.taggedBy(entity, minecraft.player.getUUID(), minecraft.level.getGameTime());
	}

	/** Your quarry, now? */
	public static boolean quarry(final Entity entity) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || entity == minecraft.player) {
			return false;
		}
		return Trackers.quarryOf(entity, minecraft.player.getUUID(), minecraft.level.getGameTime());
	}

	/** Shows through walls on your screen (tagged or your quarry)? */
	public static boolean shows(final Entity entity) {
		return tagged(entity) || quarry(entity);
	}

	/** Its outline color, if it {@link #shows}: a tag's amethyst over a quarry's amber. */
	public static int color(final Entity entity) {
		return tagged(entity) ? COLOR : QUARRY_COLOR;
	}
}
