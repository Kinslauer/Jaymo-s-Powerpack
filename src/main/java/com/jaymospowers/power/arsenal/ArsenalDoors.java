package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.Powers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Through each other's doors (stylish combat, Andy's pick {@code through-doors}): "Darktide's step can come out of an ally
 * Arsenal's open rift or gate." The open rifts of the Arsenals on a player's side, for Darktide's Undertow to surface out
 * of ({@code DarktideMoves}): their standing portals ({@link ArsenalStanding}) and Void Gates ({@link ArsenalGates}).
 */
public final class ArsenalDoors {
	// ===== the knobs ================================================================================================
	/** How far a door can be seen, and how near the aim must pass to it (blocks). */
	public static final double RANGE = 48.0, AIM = 1.6;
	// ================================================================================================================

	private ArsenalDoors() {
	}

	/**
	 * The ally Arsenal's door {@code player} is looking at, in sight within {@link #RANGE}: where to stand coming out of it
	 * (just in front of it); else null.
	 */
	public static @Nullable Vec3 aimed(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 best = null;
		double bestAlong = Double.MAX_VALUE;
		for (Vec3 door : doors(player)) {
			Vec3 mid = door.add(0.0, 1.0, 0.0);
			Vec3 to = mid.subtract(eye);
			double along = to.dot(look);
			if (along <= 0.0 || along > RANGE || to.subtract(look.scale(along)).length() > AIM || along >= bestAlong) {
				continue;
			}
			if (level.clip(new ClipContext(eye, mid, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) {
				continue;
			}
			// out of the door's near side, toward you
			Vec3 back = eye.subtract(mid).multiply(1.0, 0.0, 1.0);
			Vec3 spot = door.add(back.lengthSqr() < 1.0E-4 ? Vec3.ZERO : back.normalize().scale(0.8));
			if (level.noCollision(player, player.getDimensions(player.getPose()).makeBoundingBox(spot))) {
				best = spot;
				bestAlong = along;
			}
		}
		return best;
	}

	/** The doors (their bases) open by the Arsenals on {@code player}'s side in this dimension (their own too). */
	private static List<Vec3> doors(ServerPlayer player) {
		List<Vec3> out = new ArrayList<>();
		ServerLevel level = player.level();
		for (ServerPlayer other : level.getServer().getPlayerList().getPlayers()) {
			if (!Powers.has(other, ArsenalPower.INSTANCE) || other != player && !player.isAlliedTo(other)
				&& !com.jaymospowers.core.TeamTime.allied(player, other)) {
				continue;
			}
			for (ArsenalGates.Gate gate : ArsenalGates.gates(other)) {
				if (gate.dimension() == level.dimension()) {
					out.add(gate.pos());
				}
			}
		}
		for (ArsenalStanding.Pair pair : ArsenalStanding.pairs(level.getServer())) {
			ServerPlayer owner = level.getServer().getPlayerList().getPlayer(pair.owner());
			if (owner == null || owner != player && !player.isAlliedTo(owner) && !com.jaymospowers.core.TeamTime.allied(player, owner)) {
				continue;
			}
			for (ArsenalStanding.End end : new ArsenalStanding.End[] {pair.a(), pair.b()}) {
				if (end.dimension() == level.dimension()) {
					out.add(end.pos());
				}
			}
		}
		return out;
	}
}
