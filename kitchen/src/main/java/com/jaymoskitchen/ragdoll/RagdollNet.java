package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * (0.5.1) Ragdoll packets. Whoever simulates a body (the server for a corpse, a player's own client while they're
 * limp) sends its points every tick it moves; everyone else draws them.
 */
public final class RagdollNet {
	private RagdollNet() {
	}

	/** Server → client: where a body's points are (a corpse, or a limp player someone else is watching). */
	public record Pose(int entity, RagdollSnapshot snapshot) implements CustomPacketPayload {
		public static final Type<Pose> TYPE = new Type<>(JaymosKitchen.id("ragdoll_pose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pose> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				RagdollSnapshot.CODEC.encode(buf, p.snapshot);
			},
			buf -> new Pose(buf.readVarInt(), RagdollSnapshot.CODEC.decode(buf)));

		@Override
		public Type<Pose> type() {
			return TYPE;
		}
	}

	/** Client → server: the sender is limp, and here's their body this tick (relayed to everyone watching them). */
	public record LimpPose(RagdollSnapshot snapshot) implements CustomPacketPayload {
		public static final Type<LimpPose> TYPE = new Type<>(JaymosKitchen.id("limp_pose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LimpPose> CODEC = CustomPacketPayload.codec(
			(p, buf) -> RagdollSnapshot.CODEC.encode(buf, p.snapshot),
			buf -> new LimpPose(RagdollSnapshot.CODEC.decode(buf)));

		@Override
		public Type<LimpPose> type() {
			return TYPE;
		}
	}

	/** Client → server: the sender went limp ({@code on}), or got back up. */
	public record Limp(boolean on) implements CustomPacketPayload {
		public static final Type<Limp> TYPE = new Type<>(JaymosKitchen.id("limp"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Limp> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.on),
			buf -> new Limp(buf.readBoolean()));

		@Override
		public Type<Limp> type() {
			return TYPE;
		}
	}

	/** Client → server: the sender, knocked down, pressed Shift or the roll key to get up quicker ({@link GetUp#hurry}). */
	public record Hurry() implements CustomPacketPayload {
		public static final Type<Hurry> TYPE = new Type<>(JaymosKitchen.id("hurry_up"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hurry> CODEC = StreamCodec.unit(new Hurry());

		@Override
		public Type<Hurry> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: the sender, knocked down, picked how they get up ({@link GetUp#choose}): a ground option, and its way
	 * (a Minecraft yaw: where a roll goes, where a kick or the guard faces).
	 */
	public record Choose(int option, float way) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosKitchen.id("rise_choice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.option);
				buf.writeFloat(p.way);
			},
			buf -> new Choose(buf.readVarInt(), buf.readFloat()));

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	/** Client → server: the sender, staying down, kicked out from the floor the way {@code way} ({@link RiseMoves#floorKick}). */
	public record FloorKick(float way) implements CustomPacketPayload {
		public static final Type<FloorKick> TYPE = new Type<>(JaymosKitchen.id("floor_kick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, FloorKick> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeFloat(p.way),
			buf -> new FloorKick(buf.readFloat()));

		@Override
		public Type<FloorKick> type() {
			return TYPE;
		}
	}

	/** Server → client: something knocked you limp, flinging you this fast (blocks a tick). */
	public record Knock(float vx, float vy, float vz) implements CustomPacketPayload {
		public static final Type<Knock> TYPE = new Type<>(JaymosKitchen.id("knock_limp"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Knock> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeFloat(p.vx);
				buf.writeFloat(p.vy);
				buf.writeFloat(p.vz);
			},
			buf -> new Knock(buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Knock> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: Ragdollified's ragdoll of a dying body came to rest here, its head along {@code yaw}; the corpse
	 * that waited for it lies down there (see {@code CorpseEntity#settleAt}).
	 */
	public record Settled(int corpse, double x, double y, double z, float yaw, @org.jspecify.annotations.Nullable RagdollSnapshot pose)
		implements CustomPacketPayload {
		public static final Type<Settled> TYPE = new Type<>(JaymosKitchen.id("ragdoll_settled"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Settled> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.corpse);
				buf.writeDouble(p.x);
				buf.writeDouble(p.y);
				buf.writeDouble(p.z);
				buf.writeFloat(p.yaw);
				buf.writeBoolean(p.pose != null);
				if (p.pose != null) {
					RagdollSnapshot.CODEC.encode(buf, p.pose);
				}
			},
			buf -> new Settled(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
				buf.readBoolean() ? RagdollSnapshot.CODEC.decode(buf) : null));

		@Override
		public Type<Settled> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client: a body built like a person was shoved this fast (blocks a tick) at this height of its trunk, and reels
	 * on for {@code ticks} at {@code strength} ({@link BalanceShoves#shove}). The same {@code seed} gives everyone the same steps.
	 */
	public record Shoved(int entity, float vx, float vy, float vz, float height, float strength, int ticks, int seed) implements CustomPacketPayload {
		public static final Type<Shoved> TYPE = new Type<>(JaymosKitchen.id("shoved"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shoved> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeFloat(p.vx);
				buf.writeFloat(p.vy);
				buf.writeFloat(p.vz);
				buf.writeFloat(p.height);
				buf.writeFloat(p.strength);
				buf.writeVarInt(p.ticks);
				buf.writeInt(p.seed);
			},
			buf -> new Shoved(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readVarInt(), buf.readInt()));

		@Override
		public Type<Shoved> type() {
			return TYPE;
		}
	}

	/** Called first thing at startup, before any receiver (see {@code Payloads.register}). */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Settled.TYPE, Settled.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Pose.TYPE, Pose.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Knock.TYPE, Knock.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Shoved.TYPE, Shoved.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(LimpPose.TYPE, LimpPose.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Limp.TYPE, Limp.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Hurry.TYPE, Hurry.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(FloorKick.TYPE, FloorKick.CODEC);
		LearnedRigs.registerPayloads();
	}

	/** Sends a body's points to everyone who can see {@code entity}, except {@code skip} (its own simulator). */
	public static void sendAround(Entity entity, RagdollSnapshot snapshot, ServerPlayer skip) {
		Pose pose = new Pose(entity.getId(), snapshot);
		for (ServerPlayer watcher : PlayerLookup.tracking(entity)) {
			if (watcher != skip) {
				ServerPlayNetworking.send(watcher, pose);
			}
		}
	}

	public static void sendTo(ServerPlayer watcher, Entity entity, RagdollSnapshot snapshot) {
		ServerPlayNetworking.send(watcher, new Pose(entity.getId(), snapshot));
	}
}
