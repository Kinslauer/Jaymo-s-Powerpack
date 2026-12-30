package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The solid things the wreaths' powers put in the world for a while, which {@code MagicFx} has no shape for: one {@link Shape} packet
 * each to everyone near, drawn by {@code client/wreaths/WreathShapesClient}. Only looks: what each does is the server's.
 */
public final class WreathShapes {
	/** A dome of cut panes; bars of lightning round a body; spikes out of the ground; a body shut in crystal; the sky gone dark; a shield of light round a body. */
	public static final int DOME = 0, CAGE = 1, SPIKES = 2, CRYSTAL = 3, DARK = 4, SHIELD = 5;
	/** Players further off than this (blocks) aren't sent one. */
	static final double RANGE = 96.0;

	/**
	 * Server to client: one shape of {@code kind} standing for {@code ticks} (0: the one round {@code entity} breaks now), at a place, or
	 * round {@code entity} wherever it goes (-1: none). {@code size} is its radius, {@code high} its height, {@code seed} how it's laid out.
	 */
	public record Shape(int kind, int entity, Vec3 at, float size, float high, int color, int ticks, int seed) implements CustomPacketPayload {
		public static final Type<Shape> TYPE = new Type<>(JaymosPowers.id("wreath_shape"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shape> CODEC = CustomPacketPayload.codec((s, buf) -> {
			buf.writeByte(s.kind);
			buf.writeVarInt(s.entity + 1);
			buf.writeDouble(s.at.x);
			buf.writeDouble(s.at.y);
			buf.writeDouble(s.at.z);
			buf.writeFloat(s.size);
			buf.writeFloat(s.high);
			buf.writeInt(s.color);
			buf.writeVarInt(s.ticks);
			buf.writeInt(s.seed);
		}, buf -> new Shape(buf.readByte(), buf.readVarInt() - 1, new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readFloat(),
			buf.readFloat(), buf.readInt(), buf.readVarInt(), buf.readInt()));

		@Override
		public Type<Shape> type() {
			return TYPE;
		}
	}

	private WreathShapes() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Shape.TYPE, Shape.CODEC);
	}

	static void at(ServerLevel level, int kind, Vec3 at, double size, double high, int color, int ticks) {
		send(level, new Shape(kind, -1, at, (float) size, (float) high, color, ticks, level.getRandom().nextInt()));
	}

	/** One round {@code body}, sized to it. */
	static void round(ServerLevel level, int kind, Entity body, int color, int ticks) {
		send(level, new Shape(kind, body.getId(), body.position(), body.getBbWidth() * 0.5F + 0.45F, body.getBbHeight() + 0.5F, color, ticks, body.getId() * 31 + kind));
	}

	private static void send(ServerLevel level, Shape shape) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(shape.at) <= RANGE * RANGE && ServerPlayNetworking.canSend(player, Shape.TYPE)) {
				ServerPlayNetworking.send(player, shape);
			}
		}
	}
}
