package com.jaymospowers.client.power.nanite.cloud;

import com.jaymospowers.client.power.nanite.look.TileTextures;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EntityDimensions;

/**
 * Notices when players change form (on your screen), so that:
 *  - hitboxes and eye height on your side update right away (your movement is worked out on your side), and
 *  - a player who changed while out of sight shows up already in their form instead of replaying the change.
 */
public final class FormClock {
	private FormClock() {
	}

	private static final class Seen {
		NanoForm form;
		long changedNanos;

		Seen(final NanoForm form, final long changedNanos) {
			this.form = form;
			this.changedNanos = changedNanos;
		}
	}

	private static final Map<Integer, Seen> SEEN = new HashMap<>();
	/** When each player last switched between normal and nanite body (0 = not seen switching). */
	private static final Map<Integer, Long> LOOK_CHANGED = new HashMap<>();
	private static final Map<Integer, Boolean> LOOK = new HashMap<>();
	/** The player's own age (ticks) when they last switched, so effects can be timed in game time. */
	private static final Map<Integer, Integer> LOOK_CHANGED_AGE = new HashMap<>();

	/** Every client tick: check every player in the world. */
	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null) {
			SEEN.clear();
			LOOK.clear();
			LOOK_CHANGED.clear();
			LOOK_CHANGED_AGE.clear();
			CloudRegistry.clear();
			com.jaymospowers.client.power.nanite.look.DecoyStream.clear();
			com.jaymospowers.client.power.nanite.look.NaniteTail.clear();
			com.jaymospowers.client.power.nanite.look.LegPalette.clear();
			TextureAlpha.clear();
			com.jaymospowers.client.power.nanite.voxel.VoxelCube.clearTextured();
			TileTextures.clear();
			return;
		}
		final Set<Integer> present = new HashSet<>();
		for (AbstractClientPlayer player : minecraft.level.players()) {
			present.add(player.getId());
			observe(player.getId(), NanoAttachments.get(player).form());
			final boolean cubes = NanoLook.cubes(player);
			final Boolean before = LOOK.put(player.getId(), cubes);
			if (before != null && before != cubes) {
				LOOK_CHANGED.put(player.getId(), System.nanoTime());
				LOOK_CHANGED_AGE.put(player.getId(), player.tickCount);
			}
			// The hitbox size comes from the form; if it doesn't match yet, resize it now.
			final EntityDimensions expected = player.getDimensions(player.getPose());
			if (Math.abs(expected.width() - player.getBbWidth()) > 1.0E-4F || Math.abs(expected.height() - player.getBbHeight()) > 1.0E-4F) {
				player.refreshDimensions();
			}
		}
		SEEN.keySet().retainAll(present);
		LOOK.keySet().retainAll(present);
		LOOK_CHANGED.keySet().retainAll(present);
		LOOK_CHANGED_AGE.keySet().retainAll(present);
	}

	/** Seconds since this player switched to (or from) the nanite body, as seen on your screen. */
	public static float secondsSinceLookChange(final int entityId) {
		final Long changed = LOOK_CHANGED.get(entityId);
		return changed == null ? Float.MAX_VALUE : (System.nanoTime() - changed) / 1.0E9F;
	}

	/** Seconds of game time since this player switched to (or from) the nanite body, measured on their own clock. */
	public static float gameSecondsSinceLookChange(final int entityId, final float ageInTicks) {
		final Integer changed = LOOK_CHANGED_AGE.get(entityId);
		return changed == null ? Float.MAX_VALUE : (ageInTicks - changed) / 20.0F;
	}

	/** Records what form a player is in. Returns true if that's a change (or the first look). */
	public static boolean observe(final int entityId, final NanoForm form) {
		final Seen seen = SEEN.get(entityId);
		if (seen == null) {
			SEEN.put(entityId, new Seen(form, 0L));
			return true;
		}
		if (seen.form != form) {
			seen.form = form;
			seen.changedNanos = System.nanoTime();
			return true;
		}
		return false;
	}

	public static float secondsSinceChange(final int entityId) {
		final Seen seen = SEEN.get(entityId);
		if (seen == null || seen.changedNanos == 0L) {
			return Float.MAX_VALUE;
		}
		return (System.nanoTime() - seen.changedNanos) / 1.0E9F;
	}
}
