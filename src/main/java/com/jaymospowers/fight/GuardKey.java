package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * Who holds the guard key (F, {@code client.fight.GuardKeyClient}), for a guard that isn't held in the hands: Jaymo's
 * Kingdoms' mana spirits and its Reaper put theirs up while it's down ({@code SpiritStance}, which asks {@link #held} by
 * reflection). Your own guard ({@link Guard.Hold}) and the powers' send words of their own. Where a power has the key for
 * itself the client never says it's held.
 */
public final class GuardKey {
	/** Who holds it now (the server's thread only). */
	private static final Set<UUID> HELD = new HashSet<>();

	/** Client to server: the guard key went down or up, where it acts. */
	public record Held(boolean down) implements CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosPowers.id("guard_key"));
		public static final StreamCodec<ByteBuf, Held> CODEC = ByteBufCodecs.BOOL.map(Held::new, Held::down);

		@Override
		public Type<Held> type() {
			return TYPE;
		}
	}

	private GuardKey() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Held.TYPE, Held.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Held.TYPE, (payload, context) -> hold(context.player(), payload.down()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> HELD.remove(handler.player.getUUID())));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
	}

	static void hold(Player player, boolean down) {
		if (down) {
			HELD.add(player.getUUID());
		} else {
			HELD.remove(player.getUUID());
		}
	}

	/** Whether {@code player} holds the guard key in combat mode (the server's word: always false on a client). */
	public static boolean held(Player player) {
		return !player.level().isClientSide() && FightMode.on(player) && HELD.contains(player.getUUID());
	}
}
