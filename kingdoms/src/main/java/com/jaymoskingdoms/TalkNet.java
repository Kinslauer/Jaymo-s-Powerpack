package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * (0.5.39) The packets of {@link Approaches}: someone who came over to ask the player something sends the question and
 * its answers ({@link Ask}, some greyed out: no emeralds for the fine, no food to give); the player's pick comes back
 * ({@link Answer}; -1: they shut the screen without answering).
 */
public final class TalkNet {
	/**
	 * Server → player: {@code entityId} ({@code speaker}) asks {@code words}; the answers, and which can be picked. {@code more}
	 * is what they go on to say after {@code words} before the answers come up, each line clicked through in the talk box with
	 * no "Go on." between them (Andy, 2026-12-08: "You should click through these messages without a 'go on' every few
	 * messages."). With {@code words} empty nothing is said: the answers just come up (you turned back to them,
	 * {@link SaidLines#turnsBack}).
	 */
	public record Ask(int entityId, Component speaker, Component words, List<Component> options, List<Boolean> enabled,
		List<Component> more) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("talk_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.speaker);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.words);
				buf.writeVarInt(p.options.size());
				for (int i = 0; i < p.options.size(); i++) {
					ComponentSerialization.STREAM_CODEC.encode(buf, p.options.get(i));
					buf.writeBoolean(p.enabled.get(i));
				}
				buf.writeVarInt(p.more.size());
				for (Component line : p.more) {
					ComponentSerialization.STREAM_CODEC.encode(buf, line);
				}
			},
			buf -> {
				int entity = buf.readVarInt();
				Component speaker = ComponentSerialization.STREAM_CODEC.decode(buf);
				Component words = ComponentSerialization.STREAM_CODEC.decode(buf);
				int n = buf.readVarInt();
				List<Component> options = new ArrayList<>();
				List<Boolean> enabled = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					options.add(ComponentSerialization.STREAM_CODEC.decode(buf));
					enabled.add(buf.readBoolean());
				}
				int m = buf.readVarInt();
				List<Component> more = new ArrayList<>();
				for (int i = 0; i < m; i++) {
					more.add(ComponentSerialization.STREAM_CODEC.decode(buf));
				}
				return new Ask(entity, speaker, words, options, enabled, more);
			});

		/** A question said in one line. */
		public Ask(int entityId, Component speaker, Component words, List<Component> options, List<Boolean> enabled) {
			this(entityId, speaker, words, options, enabled, List.of());
		}

		/** Whether nothing is said with it: only the answers come up. */
		public boolean silent() {
			return this.more.isEmpty() && this.words.getString().isEmpty();
		}

		/** Every line they say, in order: {@code words}, then {@code more}. */
		public List<Component> lines() {
			List<Component> all = new ArrayList<>(1 + this.more.size());
			all.add(this.words);
			all.addAll(this.more);
			return all;
		}

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Player → server: they picked answer {@code option} (-1: none) to {@code entityId}'s question. */
	public record Answer(int entityId, int option) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = new Type<>(JaymosKingdoms.id("talk_answer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				buf.writeVarInt(p.option + 1);
			},
			buf -> new Answer(buf.readVarInt(), buf.readVarInt() - 1));

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}

	/**
	 * Server → player: the next {@link Ask} from {@code entityId} is one the player started (a click on them, a greeting), so
	 * the talk box opens on it at once instead of waiting over their head as a hail. Andy (2026-12-18): "right clicking or
	 * greeting a prisoner should start the talk, i had to shift click and wait". A question someone comes to you with still
	 * never opens by itself.
	 */
	public record Opens(int entityId) implements CustomPacketPayload {
		public static final Type<Opens> TYPE = new Type<>(JaymosKingdoms.id("talk_opens"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Opens> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.entityId), buf -> new Opens(buf.readVarInt()));

		@Override
		public Type<Opens> type() {
			return TYPE;
		}
	}

	private TalkNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Opens.TYPE, Opens.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Answer.TYPE, Answer.CODEC);
		AskTopics.register();
		IllagerCard.register();
	}
}
