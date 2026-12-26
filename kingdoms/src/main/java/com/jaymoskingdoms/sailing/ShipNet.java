package com.jaymoskingdoms.sailing;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** (0.7.7) Client → server: use the block at (x, y, z) of a ship (in its own frame): take the helm, open a chest. */
public final class ShipNet {
	public record Use(int ship, int x, int y, int z) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosKingdoms.id("ship_use"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.ship);
				buf.writeVarInt(p.x);
				buf.writeVarInt(p.y);
				buf.writeVarInt(p.z);
			},
			buf -> new Use(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	/** (0.7.18) Client → server: the one at the helm fires a broadside to the side they look. */
	public record Broadside(int ship) implements CustomPacketPayload {
		public static final Type<Broadside> TYPE = new Type<>(JaymosKingdoms.id("ship_broadside"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Broadside> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.ship), buf -> new Broadside(buf.readVarInt()));

		@Override
		public Type<Broadside> type() {
			return TYPE;
		}
	}

	/** Client → server: where on star ship {@code ship}'s deck you stand, in her frame ({@link StarShips#stands}); an id under 0: on none. */
	public record Deck(int ship, double x, double y, double z) implements CustomPacketPayload {
		public static final Type<Deck> TYPE = new Type<>(JaymosKingdoms.id("ship_deck"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Deck> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeInt(p.ship);
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
			},
			buf -> new Deck(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble()));

		@Override
		public Type<Deck> type() {
			return TYPE;
		}
	}

	/** Server → client: you came into this world on star ship {@code ship}'s deck, there in her frame; you're held till your game has her. */
	public record Held(int ship, double x, double y, double z) implements CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosKingdoms.id("ship_held"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Held> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeInt(p.ship);
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
			},
			buf -> new Held(buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble()));

		@Override
		public Type<Held> type() {
			return TYPE;
		}
	}

	private ShipNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Held.TYPE, Held.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Deck.TYPE, Deck.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Deck.TYPE, (payload, context) -> {
			if (Double.isFinite(payload.x()) && Double.isFinite(payload.y()) && Double.isFinite(payload.z())) {
				StarShips.stands(context.player(), payload.ship(), new net.minecraft.world.phys.Vec3(payload.x(), payload.y(), payload.z()));
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> {
			if (context.player().level().getEntity(payload.ship()) instanceof Ship ship) {
				ship.use(context.player(), payload.x(), payload.y(), payload.z());
			}
		});
		PayloadTypeRegistry.serverboundPlay().register(Broadside.TYPE, Broadside.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Broadside.TYPE, (payload, context) -> {
			if (context.player().level().getEntity(payload.ship()) instanceof Ship ship) {
				ship.broadside(context.player());
			}
		});
	}
}
