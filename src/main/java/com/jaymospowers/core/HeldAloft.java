package com.jaymospowers.core;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * Gravity a move switched off to hold someone up: Time Stop's pin, the web whip, Skyfall and the lash's heave. Each
 * move turns it back on when it lets go, but only for whoever is still there: a player who logs out while held (saved
 * with no gravity), a creature saved with its chunk, or anyone saved when the server stops or crashes mid-hold, used to
 * float for good, since gravity is saved with them and nothing ever turned it back on.
 *
 * <p>So a hold is marked with an entity tag (saved with them too), and the mark comes off, with gravity back on, when a
 * held player logs out (before they're saved), when a marked player joins, and when a marked creature is loaded. A move
 * that catches them again puts its own mark back. Gravity that was already off before the hold (another power's, a
 * command's, a mob's own) is never marked, so it's left as it was.
 */
public final class HeldAloft {
	/** Set on whoever a move is holding up with gravity off that was on. */
	public static final String TAG = "jaymospowers.held_aloft";

	private HeldAloft() {
	}

	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> drop(handler.player));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> drop(handler.player));
		// players are seen to on join (a held player crossing dimensions keeps their hold)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof Player)) {
				drop(entity);
			}
		});
	}

	/** Holds {@code entity} up: gravity off, and marked if it was on. */
	public static void lift(Entity entity) {
		if (!entity.isNoGravity()) {
			entity.addTag(TAG);
		}
		entity.setNoGravity(true);
	}

	/** Lets go: gravity back on, the mark off. */
	public static void release(Entity entity) {
		restore(entity, false);
	}

	/** Lets go, putting gravity back as it was before the hold ({@code noGravity}). */
	public static void restore(Entity entity, boolean noGravity) {
		entity.removeTag(TAG);
		entity.setNoGravity(noGravity);
	}

	/** A hold nobody is keeping any more: if marked, gravity back on. */
	private static void drop(Entity entity) {
		if (entity.entityTags().contains(TAG)) {
			entity.removeTag(TAG);
			entity.setNoGravity(false);
		}
	}
}
