package com.jaymospowers.freerun.moves;

import com.jaymospowers.combat.Bash;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.power.web.WebWallRun;
import com.jaymospowers.stamina.Feathers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The wall hang (Andy's movement picks, 2026-12-14): on a wall run or a cling, or just off one, drawing a bow or
 * crossbow, or readying a spear or trident ({@link Bash#drawing}), holds you on the wall for up to {@link #TICKS} so
 * you can aim. Each wall face once till you land; it costs {@link #COST} feathers. Letting go of the draw, Sneak or
 * Jump (a kick off it, with Freerunner 2) ends it.
 * <p>The client holds the body ({@code FreerunClient}); here it checks the wall, pays and stops the fall.
 */
public final class WallHang {
	// ===== the knobs ================================================================================================
	/** A hang lasts at most this long (ticks). */
	public static final int TICKS = 60;
	/** Feathers a hang costs. */
	public static final int COST = 1;
	/** Client: a draw this soon (ticks) after leaving a wall run or a cling still catches that wall. */
	public static final int AFTER_TICKS = 6;
	/** Server: the wall must be this close (blocks), and hangs no closer together than this (ticks). */
	static final double REACH = 0.8;
	static final int GAP_TICKS = 10;
	// ================================================================================================================

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private WallHang() {
	}

	static void forget() {
		LAST.clear();
	}

	static void hung(ServerPlayer player, int face) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (face < 0 || face > 3 || last != null && now - last < GAP_TICKS || player.onGround() || !Bash.drawing(player) || !Freerun.canMove(player)) {
			return;
		}
		Direction side = Direction.from2DDataValue(face);
		if (!WebWallRun.wallAt(player.level(), player, side, REACH) || !Feathers.spend(player, COST)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		if (LAST.size() > 256) {
			LAST.entrySet().removeIf(e -> now - e.getValue() > 1200L);
		}
		player.resetFallDistance();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 0.8F);
		player.addTag(Freerun.XP_TAG);
	}
}
