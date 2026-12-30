package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Talking with the Gatekeeper: the server opens his talk screen ({@link Open}); the client tells it each line read
 * ({@link Talk}, he gestures) and what was chosen at the end ({@link Answer}). No chat text: it's all on the screen.
 *
 * <p>Where his power came from (Andy, 2026-12-28: "the gatekeeper should have achieved his power from the patron dieties", "he fooled
 * some by faking fealty, or killed the others to take it"): he swore himself to each of the seven patrons, and each gave him a portion
 * of theirs. The others, who saw through him, he killed: nobody remembers them now, and the shrines with no mark were theirs. He
 * says whose he is to anyone who asks, and the rest once he's faced with what he did. The lines are in
 * {@code lang/parts/gatekeeper-patrons.json}, what the faithful have heard of him in {@code sky-talk.json} ({@code SkyTalk#patrons}),
 * the whole of it in {@code docs/Incursions-Plan.md}.
 */
public final class GatekeeperTalk {
	private GatekeeperTalk() {
	}

	/**
	 * Opens his talk screen: whose it is, whether he has let this player pass, what of his stands (Powers' {@code Orchestrator}: 0 nothing
	 * ever, 1 a world lost, 2 the lands joined, 3 it's past), whether he has been beaten in earnest, and by this player.
	 */
	public record Open(int entity, boolean permitted, int wrong, boolean beaten, boolean mine, boolean quietHand) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("gatekeeper_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeBoolean(p.permitted);
				buf.writeVarInt(p.wrong);
				buf.writeBoolean(p.beaten);
				buf.writeBoolean(p.mine);
				buf.writeBoolean(p.quietHand);
			}, buf -> new Open(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** A line of his was read. */
	public record Talk(int entity) implements CustomPacketPayload {
		public static final Type<Talk> TYPE = new Type<>(JaymosKingdoms.id("gatekeeper_talk"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Talk> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.entity), buf -> new Talk(buf.readVarInt()));

		@Override
		public Type<Talk> type() {
			return TYPE;
		}
	}

	/** The screen closed with this choice ({@link TheGatekeeper#NOTHING} and the rest). */
	public record Answer(int entity, int choice) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = new Type<>(JaymosKingdoms.id("gatekeeper_answer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeVarInt(p.choice);
			}, buf -> new Answer(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Talk.TYPE, Talk.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Answer.TYPE, Answer.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Talk.TYPE, (payload, context) -> {
			if (keeper(context.player(), payload.entity()) instanceof TheGatekeeper g) {
				g.talked();
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Answer.TYPE, (payload, context) -> {
			if (keeper(context.player(), payload.entity()) instanceof TheGatekeeper g) {
				g.answered(context.player(), payload.choice());
			}
		});
	}

	private static TheGatekeeper keeper(ServerPlayer player, int id) {
		return player.level().getEntity(id) instanceof TheGatekeeper g && g.distanceTo(player) <= 16.0F ? g : null;
	}
}
