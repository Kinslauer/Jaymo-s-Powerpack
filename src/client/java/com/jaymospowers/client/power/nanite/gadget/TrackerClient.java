package com.jaymospowers.client.power.nanite.gadget;

import com.jaymospowers.power.nanite.gadget.Trackers;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** On your screen: the creatures (and players) you've tagged show through walls with a cyan outline. */
public final class TrackerClient {
	private TrackerClient() {
	}

	/** The tag outline's color: nanite cyan. */
	public static final int COLOR = 0xBB45FF;

	/** Tagged by you, now? */
	public static boolean tagged(final Entity entity) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || entity == minecraft.player) {
			return false;
		}
		return Trackers.taggedBy(entity, minecraft.player.getUUID(), minecraft.level.getGameTime());
	}
}
