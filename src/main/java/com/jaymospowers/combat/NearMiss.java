package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * The near miss (Andy's Spirit of Fight pick m5, with his note "only for agility +20 chars"): a dodge started in the last
 * moment before a blow lands ({@code Dodge}'s perfect dodge, the one that readies the dodge counter) leaves a grey
 * afterimage where you stood and rings a chime (their perfect-dodge sound, in Kingdoms; the amethyst's without it), for
 * a body with {@link #AGILITY} Agility or more. The counter is as it was ({@code Guard#dodgeCounter}).
 */
public final class NearMiss {
	/** The Agility it takes (Andy's note). */
	public static final int AGILITY = 20;
	/** How long the afterimage stands (ticks). */
	public static final int LIFE = 14;

	/** Server to clients: {@code owner}'s grey afterimage, standing at {@code (x, y, z)} facing {@code yaw}, for {@code life} ticks. */
	public record Ghost(int owner, double x, double y, double z, float yaw, int life) implements CustomPacketPayload {
		public static final Type<Ghost> TYPE = new Type<>(JaymosPowers.id("near_miss_ghost"));
		public static final StreamCodec<ByteBuf, Ghost> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Ghost::owner,
			ByteBufCodecs.DOUBLE, Ghost::x, ByteBufCodecs.DOUBLE, Ghost::y, ByteBufCodecs.DOUBLE, Ghost::z, ByteBufCodecs.FLOAT, Ghost::yaw,
			ByteBufCodecs.VAR_INT, Ghost::life, Ghost::new);

		@Override
		public Type<Ghost> type() {
			return TYPE;
		}
	}

	private NearMiss() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Ghost.TYPE, Ghost.CODEC);
	}

	/** {@code Dodge}: {@code player}'s dodge started {@code ticksIn} ago just slipped a blow in its last moment. */
	public static void slipped(ServerPlayer player, long ticksIn) {
		if (com.jaymospowers.core.Agility.points(player) < AGILITY) {
			return;
		}
		ServerLevel level = player.level();
		// (where they stood as the dodge began)
		Vec3 moved = player.getDeltaMovement();
		Vec3 at = player.position().subtract(moved.x * ticksIn, 0.0, moved.z * ticksIn);
		Ghost ghost = new Ghost(player.getId(), at.x, at.y, at.z, player.getYRot(), LIFE);
		for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
			if (ServerPlayNetworking.canSend(viewer, Ghost.TYPE)) {
				ServerPlayNetworking.send(viewer, ghost);
			}
		}
		if (ServerPlayNetworking.canSend(player, Ghost.TYPE)) {
			ServerPlayNetworking.send(player, ghost);
		}
		SoundEvent chime = BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", "perfect_dodge"))
			.orElse(SoundEvents.AMETHYST_BLOCK_CHIME);
		level.playSound(null, at.x, at.y + 1.0, at.z, chime, SoundSource.PLAYERS, 0.8F, 1.0F);
	}
}
