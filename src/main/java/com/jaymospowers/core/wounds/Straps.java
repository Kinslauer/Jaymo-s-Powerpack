package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Strapped down where you woke: the Frostborn lab's table in the future ({@code FutureWakeups}), a necromancer's slab or a
 * vampire's cellar chain in the Overworld (Jaymo's Kingdoms' wakeups, by reflection). One strapped is kept on the spot and
 * heaves against the straps with the struggle keys (the client's {@code StrapStruggle} sends each press); enough heaves
 * and they're out, and whoever strapped them hears of it ({@link #strap}'s {@code free}).
 * <p>
 * The straps are kept over a log-out (where, and how many heaves it takes); what was to happen when they got free is not,
 * so a restart lets them out quietly. Leaving the world they were strapped in, or dying, lets them out too.
 */
public final class Straps {
	/** Heaves count at most once every this many ticks. */
	static final int HEAVE_GAP = 4;
	/** How many heaves the straps take when the strapper names none. */
	public static final int HEAVES = 12;

	/** Strapped down: where (packed), for the client to send heaves. */
	public static final AttachmentType<Long> STRAPPED = AttachmentRegistry.create(JaymosPowers.id("strapped"),
		builder -> builder.persistent(com.mojang.serialization.Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** How many heaves these straps take. */
	public static final AttachmentType<Integer> STRAP_HEAVES = AttachmentRegistry.create(JaymosPowers.id("strap_heaves"),
		builder -> builder.persistent(com.mojang.serialization.Codec.INT));

	/** The client's heave against the straps (the struggle keys). */
	public record Heave() implements CustomPacketPayload {
		public static final Type<Heave> TYPE = new Type<>(JaymosPowers.id("strap_heave"));
		public static final StreamCodec<ByteBuf, Heave> CODEC = StreamCodec.unit(new Heave());

		@Override
		public Type<Heave> type() {
			return TYPE;
		}
	}

	/** Heaves so far, and when the last counted. */
	private static final Map<UUID, long[]> HEAVED = new HashMap<>();
	/** What happens once they're out (not kept over a restart). */
	private static final Map<UUID, Consumer<ServerPlayer>> FREED = new HashMap<>();
	/** The world each was strapped in (not kept over a restart: then the one they're in). */
	private static final Map<UUID, ResourceKey<Level>> WORLD = new HashMap<>();

	private Straps() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Heave.TYPE, Heave.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Heave.TYPE, (payload, context) -> heave(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(Straps::hold);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			HEAVED.remove(id);
			FREED.remove(id);
			WORLD.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HEAVED.clear();
			FREED.clear();
			WORLD.clear();
		});
	}

	/**
	 * Straps {@code player} down at {@code at} (where they lie): {@code heaves} heaves of the struggle keys and they're out,
	 * and then {@code free} is run (null: nothing more). Strapping one already strapped moves the straps.
	 */
	public static void strap(ServerPlayer player, BlockPos at, int heaves, @Nullable Consumer<ServerPlayer> free) {
		player.setAttached(STRAPPED, at.asLong());
		player.setAttached(STRAP_HEAVES, Math.max(1, heaves));
		HEAVED.remove(player.getUUID());
		WORLD.put(player.getUUID(), player.level().dimension());
		if (free != null) {
			FREED.put(player.getUUID(), free);
		} else {
			FREED.remove(player.getUUID());
		}
	}

	/** Whether {@code entity} is a player strapped down. */
	public static boolean strapped(@Nullable Entity entity) {
		return entity instanceof Player player && player.hasAttached(STRAPPED);
	}

	/** The straps come off with no struggle (cut free by a friend, or the strapper's own say). Nothing is run. */
	public static void loose(ServerPlayer player) {
		player.removeAttached(STRAPPED);
		player.removeAttached(STRAP_HEAVES);
		HEAVED.remove(player.getUUID());
		FREED.remove(player.getUUID());
		WORLD.remove(player.getUUID());
	}

	/** A heave against the straps: enough, and they're out. */
	private static void heave(ServerPlayer player) {
		Long at = player.getAttached(STRAPPED);
		if (at == null || !(player.level() instanceof ServerLevel level) || Downed.isDowned(player) && !Downed.awake(player)) {
			return;
		}
		long now = level.getGameTime();
		long[] h = HEAVED.computeIfAbsent(player.getUUID(), k -> new long[] {0L, 0L});
		if (now - h[1] < HEAVE_GAP) {
			return;
		}
		h[1] = now;
		h[0]++;
		int need = player.getAttachedOrElse(STRAP_HEAVES, HEAVES);
		level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 0.7F + level.getRandom().nextFloat() * 0.3F);
		player.sendOverlayMessage(Component.translatable("hud.jaymospowers.straps", (int)h[0], need));
		if (h[0] < need) {
			return;
		}
		Consumer<ServerPlayer> free = FREED.remove(player.getUUID());
		loose(player);
		level.playSound(null, player.blockPosition(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.1F);
		player.sendOverlayMessage(Component.translatable("hud.jaymospowers.straps.free"));
		if (free != null) {
			try {
				free.accept(player);
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("What follows {}'s straps failed", player.getScoreboardName(), e);
			}
		}
	}

	/** Every strapped player kept on their spot; out of their world or dead, let go. */
	private static void hold(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long at = player.getAttached(STRAPPED);
			if (at == null) {
				continue;
			}
			ResourceKey<Level> world = WORLD.computeIfAbsent(player.getUUID(), k -> player.level().dimension());
			if (!player.isAlive() || player.isSpectator() || player.level().dimension() != world) {
				loose(player);
				continue;
			}
			if (player.isPassenger()) {
				// (still being carried in on a shoulder: the straps go on once they're set down)
				continue;
			}
			Vec3 spot = Vec3.atBottomCenterOf(BlockPos.of(at));
			if (player.position().distanceToSqr(spot) > 0.25) {
				player.teleportTo(spot.x, spot.y, spot.z);
			}
			player.setDeltaMovement(Vec3.ZERO);
		}
	}
}
