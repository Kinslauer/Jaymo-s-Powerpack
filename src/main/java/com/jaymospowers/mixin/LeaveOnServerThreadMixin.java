package com.jaymospowers.mixin;

import com.jaymospowers.JaymosPowers;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.fabricmc.fabric.impl.networking.AbstractNetworkAddon;
import net.fabricmc.fabric.impl.networking.server.ServerPlayNetworkAddon;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Fabric fires {@code ServerPlayConnectionEvents.DISCONNECT} from {@code Connection.channelInactive}, on the Netty IO
 * thread, as soon as a player's socket closes. Every "player left" handler then ran off the server thread, racing the
 * server tick: the wake of one who logged out while downed hurt them there, a hit sound's {@code level.random} threw
 * "ThreadLocalRandom accessed from a different thread", and they were never woken.
 * <p>
 * Here a play connection's disconnect is let through only on the server thread. Fabric fires it again from
 * {@code Connection.handleDisconnection}, which the server runs on its own thread (its connection tick, or a kick's
 * {@code executeBlocking}) just before the player is taken out of the world and saved. So every leave handler runs there,
 * still sees the player in the world, and what it changes is saved with them.
 * <p>
 * On the server thread a handler that throws is logged, not let through: there it would take the server down, where on the
 * Netty thread it only cost that connection.
 */
@Mixin(value = AbstractNetworkAddon.class, remap = false)
abstract class LeaveOnServerThreadMixin {
	@WrapMethod(method = "handleDisconnect")
	private void jaymospowers$onServerThread(Operation<Void> original) {
		if (!((Object) this instanceof ServerPlayNetworkAddon play)) {
			original.call();
			return;
		}
		MinecraftServer server = ((ServerPlayNetworkAddonAccessor) (Object) play).jaymospowers$server();
		if (server != null && !server.isSameThread()) {
			return;
		}
		try {
			original.call();
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.error("A player-left handler failed", e);
		}
	}
}
