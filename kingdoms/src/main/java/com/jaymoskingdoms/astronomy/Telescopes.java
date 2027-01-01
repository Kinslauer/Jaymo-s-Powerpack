package com.jaymoskingdoms.astronomy;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Who has their eye to a telescope on its stand ({@link TelescopeBlock}). Using one puts your eye to it: the view is a spyglass's till you use it
 * again, sneak, step away or are hurt, and the telescope turns to where you look, for everyone to see. Whatever a spyglass finds in the sky
 * this finds too (Jaymo's Powers' {@code PodScope} asks {@link #at} by name).
 */
public final class Telescopes {
	/** Step this far from where you stood (blocks) and you've left it. */
	private static final double STEP = 0.6;
	/** How often it's turned after your eye (ticks). */
	private static final int TURN_EVERY = 2;

	private record Eye(ResourceKey<Level> level, BlockPos pos, Vec3 stood) {
	}

	/** Server to player: your eye is to the telescope there; or, with nothing, it's left it. */
	public record Look(Optional<BlockPos> pos) implements CustomPacketPayload {
		public static final Type<Look> TYPE = new Type<>(JaymosKingdoms.id("telescope_look"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Look> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Look::pos, Look::new);

		@Override
		public Type<Look> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Eye> AT = new HashMap<>();

	private Telescopes() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Look.TYPE, Look.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Telescopes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> AT.clear());
	}

	/** Whether {@code player} has their eye to one. */
	public static boolean at(ServerPlayer player) {
		return AT.containsKey(player.getUUID());
	}

	/** {@code player} puts their eye to the telescope at {@code pos}, or takes it away. True if it's there now. */
	static boolean use(ServerPlayer player, BlockPos pos) {
		if (AT.remove(player.getUUID()) != null) {
			tell(player, Optional.empty());
			return false;
		}
		AT.put(player.getUUID(), new Eye(player.level().dimension(), pos.immutable(), player.position()));
		tell(player, Optional.of(pos));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.telescope.look"));
		return true;
	}

	private static void tell(ServerPlayer player, Optional<BlockPos> pos) {
		if (ServerPlayNetworking.canSend(player, Look.TYPE)) {
			ServerPlayNetworking.send(player, new Look(pos));
		}
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Eye>> it = AT.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Eye> e = it.next();
			Eye eye = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			boolean stays = player.isAlive() && !player.isSpectator() && !player.isShiftKeyDown() && player.hurtTime == 0 && player.level().dimension() == eye.level
				&& player.position().distanceToSqr(eye.stood) <= STEP * STEP;
			if (!stays || !(player.level().getBlockEntity(eye.pos) instanceof TelescopeBlockEntity telescope)) {
				it.remove();
				tell(player, Optional.empty());
			} else if (server.getTickCount() % TURN_EVERY == 0) {
				telescope.aim(player.getYRot(), player.getXRot());
			}
		}
	}
}
