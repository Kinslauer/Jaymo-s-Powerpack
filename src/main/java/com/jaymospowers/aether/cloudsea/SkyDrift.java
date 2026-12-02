package com.jaymospowers.aether.cloudsea;

import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.FlightRoll;
import com.jaymospowers.freerun.moves.SkyDive;
import com.jaymospowers.power.wind.aether.WindAether;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * (Evenfall patch 2, Andy: "i like the cloud layer and slow falling", "drift no potion") The drift. Step off an Aether
 * island, or fall anywhere in the Cloud Sea, with open air under you for {@link #DRIFT_DEPTH} blocks, and the fall eases
 * into a slow drift down, "slowly, the way a leaf falls": gravity as light as Slow Falling's ({@link #GRAVITY}), the speed
 * you already had brought down to {@link #DRIFT_SPEED} over a second or so, and no fall damage. No effect, no icon, and milk
 * has nothing to clear. Once it starts it lasts until you land, reach water, take to the air some other way, or drop out of
 * the sky's bands into the Overworld's own sky (where {@code WindAether} gives its Slow Falling as before). So a drift that
 * ends on an island's grass never hurts, and one that reaches the overcast sinks into its cloud as any slow fall does.
 * <p>
 * Where: the Aether and the Cloud Sea bands of a stacked world ({@link Stacked}), and the Aether as a dimension of its own.
 * Elytra, creative flight, the powers' flights ({@link FlightRoll#flying}), riding, climbing and a chosen sky dive
 * ({@link SkyDive}) are left alone. The wind and the sway that go with it are the client's ({@code client/aether/CloudSeaWind}).
 * <p>
 * Both sides run it from the player's own tick ({@code mixin/SkyDriftMixin}): the client's player moves itself, so its speed
 * is eased there; the server only clears the fall distance, so the landing does no harm.
 */
public final class SkyDrift {
	// ---- tuning ----
	/** Open air (no block at all, cloud included) for this many blocks under your feet before a fall becomes a drift. */
	public static final int DRIFT_DEPTH = 10;
	/** Gravity while drifting (blocks a tick, each tick): Slow Falling's. */
	public static final double GRAVITY = 0.01;
	/** The drift's own falling speed (blocks a tick, about 8 blocks a second); faster falls are eased down to it. */
	public static final double DRIFT_SPEED = 0.4;
	/** How much of the gap to {@link #DRIFT_SPEED} each tick closes (0.12: most of it inside a second). */
	public static final double EASE = 0.12;

	/** Who is drifting now: the server's players, and the client's own (one set each, so a single-player world keeps them apart). */
	private static final Set<UUID> SERVER = ConcurrentHashMap.newKeySet(), CLIENT = ConcurrentHashMap.newKeySet();

	private SkyDrift() {
	}

	/** Whether this player is drifting (either side; on the client, only its own player is ever marked). */
	public static boolean drifting(Player player) {
		return (player.level().isClientSide() ? CLIENT : SERVER).contains(player.getUUID());
	}

	/** Every player's tick, both sides ({@code mixin/SkyDriftMixin}). */
	public static void tick(Player player) {
		boolean client = player.level().isClientSide();
		if (client && !player.isLocalPlayer()) {
			return;
		}
		Set<UUID> marked = client ? CLIENT : SERVER;
		UUID id = player.getUUID();
		boolean was = marked.contains(id);
		boolean now = free(player) && (was ? true : player.getDeltaMovement().y < 0.0 && openBelow(player));
		if (!now) {
			if (was) {
				marked.remove(id);
			}
			return;
		}
		if (!was) {
			marked.add(id);
		}
		player.resetFallDistance();
		if (client) {
			Vec3 v = player.getDeltaMovement();
			if (v.y < -DRIFT_SPEED) {
				player.setDeltaMovement(v.x, v.y + (-DRIFT_SPEED - v.y) * EASE, v.z);
			}
		}
	}

	/** Called from {@code JaymosPowers}: the server forgets a player who leaves. */
	public static void init() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SERVER.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SERVER.clear());
	}

	/** The client forgets its player (a new world, or none). */
	public static void forgetClient() {
		CLIENT.clear();
	}

	/** In the sky's bands, in the air, and not flying, gliding, riding, climbing, swimming or sky diving. */
	private static boolean free(Player player) {
		if (player.onGround() || !player.isAlive() || player.isSpectator() || player.getAbilities().flying || player.isFallFlying()
			|| player.isPassenger() || player.onClimbable() || player.isInLiquid() || player.isNoGravity()
			|| SkyDive.active(player) || FlightRoll.flying(player)) {
			return false;
		}
		ResourceKey<Level> realm = Stacked.realm(player);
		return realm == WindAether.AETHER || realm == CloudSea.REALM;
	}

	/** No block at all under the player's feet for {@link #DRIFT_DEPTH} blocks. */
	private static boolean openBelow(Player player) {
		Level level = player.level();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int x = player.getBlockX(), z = player.getBlockZ(), feet = player.getBlockY();
		for (int dy = 0; dy <= DRIFT_DEPTH; dy++) {
			at.set(x, feet - dy, z);
			if (!level.getBlockState(at).isAir()) {
				return false;
			}
		}
		return true;
	}
}
