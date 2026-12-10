package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The freefall dive (Andy, 2026-12-10: "switch the freefall animation swap to shift ... pressing shift moves smoothly into
 * the freefall dive"; his picks: head first like Leap of Faith's dive, held, after {@link #MIN_FALL} blocks, falling faster
 * and steered by the movement keys, and moves that already use Sneak in the air keep it). Fallen far enough, hold Sneak
 * and the body turns head first, arms swept back, legs together ({@code FreefallPose}'s dive); let go and it turns back
 * into its falling pose. While diving you fall faster ({@link #PULL} more a tick, about a third faster at the most) and the
 * movement keys steer you ({@link #STEER}, up to {@link #MAX_DRIFT}). The client decides and moves its own body
 * ({@code FreefallDiveClient}); the server only keeps {@link #ACTIVE} for everyone to see, and ends it on landing, in water,
 * flying or riding. Fall damage is as the fall was.
 */
public final class FreefallDive {
	// ===== the knobs ================================================================================================
	/** Fallen at least this far (blocks) before Sneak dives. */
	public static final double MIN_FALL = 6.0;
	/** Added to the fall each tick (blocks/tick², gravity is 0.08): a plain fall tops out near 3.9 blocks a tick, a dive near 5.1. */
	public static final double PULL = 0.024;
	/** How hard the movement keys push you sideways each tick (blocks/tick), and the fastest you drift. */
	public static final double STEER = 0.035, MAX_DRIFT = 0.8;
	// ================================================================================================================

	/** On a player diving (synced to everyone, for the pose). */
	public static final AttachmentType<Boolean> ACTIVE = AttachmentRegistry.create(JaymosPowers.id("freefall_dive"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client → server: the dive started ({@code on}) or ended. */
	public record Dive(boolean on) implements CustomPacketPayload {
		public static final Type<Dive> TYPE = new Type<>(JaymosPowers.id("freefall_dive"));
		public static final StreamCodec<ByteBuf, Dive> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Dive::on, Dive::new);

		@Override
		public Type<Dive> type() {
			return TYPE;
		}
	}

	private FreefallDive() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Dive.TYPE, Dive.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Dive.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (payload.on() && free(player)) {
				player.setAttached(ACTIVE, true);
			} else {
				player.removeAttached(ACTIVE);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FreefallDive::tick);
	}

	/** Whether {@code player} is diving (any side). */
	public static boolean active(Player player) {
		return player.hasAttached(ACTIVE);
	}

	/** In the air and free to fall: not standing, swimming, flying, gliding or riding (both sides). */
	public static boolean free(Player player) {
		return player.isAlive() && !player.onGround() && !player.isSpectator() && !player.isPassenger() && !player.isInWater()
			&& !player.isInLava() && !player.getAbilities().flying && !player.isFallFlying() && !player.onClimbable();
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (active(player) && !free(player)) {
				player.removeAttached(ACTIVE);
			}
		}
	}
}
