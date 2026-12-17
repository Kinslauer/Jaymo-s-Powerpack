package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Andy (2026-12-17): "any of your inputs should make the character twitch, right now it does so on it's own randomly"; on
 * the card he picked: out cold, the body does nothing on its own but breathe. Out cold ({@link Downed#awake} false: passed
 * out or knocked out), a key pressed twitches a part of the body: forward the head, back both legs, left and right that
 * leg, Jump the shoulders, attack the left hand and use the right. Sneak still mashes you round as before. The presser's own
 * client twitches at once ({@code OutColdTwitchClient}); the server checks they're out cold and passes it to everyone who
 * can see them ({@link Twitched}).
 */
public final class OutColdTwitch {
	/** The parts that twitch, by the key: forward, back, left, right, Jump, attack, use. */
	public enum Part { HEAD, LEGS, LEFT_LEG, RIGHT_LEG, SHOULDERS, LEFT_HAND, RIGHT_HAND }

	/** No more than one twitch passed on per player this often (ticks): a held or hammered key isn't a flood. */
	static final int GAP_TICKS = 2;

	/** A player's own client: they pressed a key out cold. */
	public record Press(byte part) implements CustomPacketPayload {
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("out_cold_twitch"));
		public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.composite(ByteBufCodecs.BYTE, Press::part, Press::new);

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	/** To everyone who can see them: this player's body twitched. */
	public record Twitched(int entity, byte part) implements CustomPacketPayload {
		public static final Type<Twitched> TYPE = new Type<>(JaymosPowers.id("out_cold_twitched"));
		public static final StreamCodec<ByteBuf, Twitched> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Twitched::entity,
			ByteBufCodecs.BYTE, Twitched::part, Twitched::new);

		@Override
		public Type<Twitched> type() {
			return TYPE;
		}
	}

	/** When each player's last twitch was passed on (game time); a player gone is let go with them. */
	private static final Map<ServerPlayer, Long> LAST = new WeakHashMap<>();

	private OutColdTwitch() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Twitched.TYPE, Twitched.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> pressed(context.player(), payload.part()));
	}

	/** Whether {@code player} is out cold: down, and passed out or knocked out. */
	public static boolean outCold(net.minecraft.world.entity.player.Player player) {
		return Downed.isDowned(player) && !Downed.awake(player);
	}

	private static void pressed(ServerPlayer player, byte part) {
		if (part < 0 || part >= Part.values().length || !player.isAlive() || !outCold(player)) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST.get(player);
		if (last != null && now - last < GAP_TICKS && now >= last) {
			return;
		}
		LAST.put(player, now);
		Twitched twitched = new Twitched(player.getId(), part);
		for (ServerPlayer viewer : PlayerLookup.tracking(player)) {
			if (viewer != player) {
				ServerPlayNetworking.send(viewer, twitched);
			}
		}
	}
}
