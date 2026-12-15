package com.jaymospowers.freerun.moves;

import com.jaymospowers.combat.Bash;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.stamina.Feathers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The aimed glide (Andy's movement picks, 2026-12-14): in the air, drawing a bow or crossbow, or readying a spear or
 * trident ({@link Bash#drawing}), slows the fall to {@link #FALL_SPEED} and keeps the speed you had, for up to
 * {@link #TICKS} each time you're off the ground. It's for those who can bullet jump ({@link BulletJump#source}), to
 * carry a launch into a shot from above.
 * <p>The client holds the body ({@code AimGlideClient}); every {@link #COST_TICKS} it asks here, and this pays
 * {@link #COST} feather and takes the fall so far (the glide has caught it).
 */
public final class AimGlide {
	// ===== the knobs ================================================================================================
	/** A glide lasts at most this long (ticks) each time you're off the ground. */
	public static final int TICKS = 30;
	/** Gliding you fall no faster than this (blocks a tick). */
	public static final double FALL_SPEED = 0.05;
	/** Each tick of the glide keeps this share of the speed it began with (the air's own drag would keep 0.91). */
	public static final double KEEP = 0.985;
	/** Feathers it costs, and how often (ticks) while it lasts. */
	public static final int COST = 1, COST_TICKS = 10;
	/** Server: a glide tick no sooner than this after the last (ticks). */
	static final int GAP_TICKS = COST_TICKS - 2;
	// ================================================================================================================

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private AimGlide() {
	}

	static void forget() {
		LAST.clear();
	}

	/** Whether {@code player} can glide now (either side): off the ground, aiming, one who can bullet jump. */
	public static boolean allowed(Player player) {
		return !player.onGround() && !player.isInWater() && !player.isFallFlying() && !player.getAbilities().flying && Bash.drawing(player)
			&& BulletJump.source(player) >= 0 && Freerun.canMove(player);
	}

	static void glided(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < GAP_TICKS || !allowed(player) || !Feathers.spend(player, COST)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		if (LAST.size() > 256) {
			LAST.entrySet().removeIf(e -> now - e.getValue() > 1200L);
		}
		player.resetFallDistance();
		player.addTag(Freerun.XP_TAG);
	}
}
