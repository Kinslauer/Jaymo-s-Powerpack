package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * The bout bracket screen's packets ({@link Bouts}): the bracket ({@link Bracket}: where, who, how far you've come, and
 * whether the next round waits on you), and your answer ({@link Ready}: ready, or withdraw).
 */
public final class BoutNet {
	/**
	 * Server → player: {@code where}'s bracket; {@code fighters} in order (the last the bout master); rounds won so far; whether
	 * the next waits on you; the lists' discipline ({@code Bouts.Discipline} ordinal, -1 while one is still to be chosen, the
	 * fighters then empty), the fee, and this round's bouts won by you and by them (best of three).
	 */
	public record Bracket(Component where, Component you, List<Component> fighters, int won, boolean asking, boolean tavern,
		int discipline, Component fee, int mine, int theirs) implements CustomPacketPayload {
		public static final Type<Bracket> TYPE = new Type<>(JaymosKingdoms.id("bout_bracket"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Bracket> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				ComponentSerialization.STREAM_CODEC.encode(buf, p.where);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.you);
				buf.writeVarInt(p.fighters.size());
				for (Component c : p.fighters) {
					ComponentSerialization.STREAM_CODEC.encode(buf, c);
				}
				buf.writeVarInt(p.won);
				buf.writeBoolean(p.asking);
				buf.writeBoolean(p.tavern);
				buf.writeVarInt(p.discipline + 1);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.fee);
				buf.writeVarInt(p.mine);
				buf.writeVarInt(p.theirs);
			},
			buf -> {
				Component where = ComponentSerialization.STREAM_CODEC.decode(buf);
				Component you = ComponentSerialization.STREAM_CODEC.decode(buf);
				int n = buf.readVarInt();
				List<Component> fighters = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					fighters.add(ComponentSerialization.STREAM_CODEC.decode(buf));
				}
				int won = buf.readVarInt();
				boolean asking = buf.readBoolean(), tavern = buf.readBoolean();
				int discipline = buf.readVarInt() - 1;
				Component fee = ComponentSerialization.STREAM_CODEC.decode(buf);
				return new Bracket(where, you, fighters, won, asking, tavern, discipline, fee, buf.readVarInt(), buf.readVarInt());
			});

		@Override
		public Type<Bracket> type() {
			return TYPE;
		}
	}

	/** Player → server: ready for the next round (true), or withdrawing from the bracket (false); a discipline chosen ({@code choice}, else -1). */
	public record Ready(boolean ready, int choice) implements CustomPacketPayload {
		public static final Type<Ready> TYPE = new Type<>(JaymosKingdoms.id("bout_ready"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ready> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeBoolean(p.ready);
				buf.writeVarInt(p.choice + 1);
			}, buf -> new Ready(buf.readBoolean(), buf.readVarInt() - 1));

		@Override
		public Type<Ready> type() {
			return TYPE;
		}
	}

	private BoutNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Bracket.TYPE, Bracket.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ready.TYPE, Ready.CODEC);
	}
}
