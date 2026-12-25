package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.nest.LatticeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Riding the Lattice (Andy's pick g2): as the scout swarm, jump while you touch Lattice and you stream into it, and along it: 30 blocks a
 * second down any line of joined Lattice, up and down too, round a nest's spire or along roads of it you've built.
 * Where it forks you take the way nearest where you look; at the end of a line you pop out past it; crouch to drop out
 * anywhere. Getting on takes 1 energy (the swarm's own upkeep goes on as you ride). It stops
 * where the world isn't loaded.
 *
 * Your own game moves you (see the client's LatticeRide); the world says when you're riding, and while you are, both
 * let you through Lattice (see LatticeBlock's collision).
 */
public final class LatticeRideRules {
	private LatticeRideRules() {
	}

	/** Blocks a tick at full speed (30 a second). */
	public static final double SPEED = 1.5;
	/** Getting on. */
	public static final float BOARD = 1.0F;

	public static boolean lattice(final Level level, final BlockPos pos) {
		return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof LatticeBlock;
	}

	/** The Lattice block you're in or touching (the nearest), within this much of your box; null if none. */
	public static @Nullable BlockPos touching(final Player player, final double slack) {
		final AABB box = player.getBoundingBox().inflate(slack);
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (lattice(player.level(), p)) {
				final double d = net.minecraft.world.phys.Vec3.atCenterOf(p).distanceToSqr(box.getCenter());
				if (d < bestDistance) {
					bestDistance = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}

	/** Could this player get on now (the scout swarm, flying, not chilled, not The Unbound)? */
	public static boolean mayRide(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return SwarmRules.flying(player) && !state.chilled() && !com.jaymospowers.power.nanite.unbound.Unbound.on(player);
	}

	/** Asked to get on: the world checks (as the scout swarm, touching Lattice, the energy). */
	public static void board(final ServerPlayer player) {
		if (NanoAttachments.latticeRiding(player) || !mayRide(player) || touching(player, 1.0) == null) {
			return;
		}
		if (!com.jaymospowers.power.nanite.server.NanoServer.spend(player, BOARD)) {
			return;
		}
		player.setAttached(NanoAttachments.LATTICE_RIDE, true);
		AWAY.remove(player.getUUID());
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), com.jaymospowers.power.nanite.NanoSounds.LATTICE_CRACKLE, SoundSource.PLAYERS, 0.8F, 1.3F);
		com.jaymospowers.power.nanite.server.NaniteDeeds.award(player, "lattice_road");
	}

	public static void off(final ServerPlayer player) {
		if (NanoAttachments.latticeRiding(player)) {
			player.setAttached(NanoAttachments.LATTICE_RIDE, false);
		}
		AWAY.remove(player.getUUID());
	}

	/** Ticks in a row a rider hasn't touched any Lattice; gone when they get off or log out. */
	private static final java.util.Map<java.util.UUID, Integer> AWAY = new java.util.HashMap<>();

	/** Every tick, for a rider: still the scout swarm, still on Lattice (otherwise off). */
	public static void tick(final ServerPlayer player) {
		if (!NanoAttachments.latticeRiding(player)) {
			return;
		}
		if (!mayRide(player)) {
			off(player);
			return;
		}
		if (touching(player, 0.6) == null) {
			final int away = AWAY.merge(player.getUUID(), 1, Integer::sum);
			if (away > 10) {
				off(player);
			}
		} else {
			AWAY.remove(player.getUUID());
		}
	}
}
