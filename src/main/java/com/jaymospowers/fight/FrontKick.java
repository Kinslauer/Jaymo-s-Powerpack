package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.stamina.Feathers;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * F + right click in combat mode, with bare hands or any weapon: a front kick out of the guard, on no string. It knocks a held guard aside and lands
 * behind it, so it answers someone hiding behind one; a fresh guard still parries it. The guard comes back up by itself after, F still held.
 * It hurts as a bare foot does: a weapon in the hand adds nothing to it and takes no wear.
 */
public final class FrontKick {
	/** Stamina it takes, and ticks from one to the next. */
	static final int FEATHERS = 2, COOLDOWN = 20;

	private static final Map<ServerPlayer, Integer> LAST = new WeakHashMap<>();

	/** Client to server: right click went down with the guard key held. */
	public record Press() implements CustomPacketPayload {
		public static final Press INSTANCE = new Press();
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("front_kick"));
		public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	private FrontKick() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> press(context.player()));
	}

	/** {@code player} kicks, if they can now. */
	static boolean press(ServerPlayer player) {
		if (Hampered.dazed(player)) {
			return false;
		}
		if (com.jaymospowers.power.arsenal.ArsenalClose.kick(player)) {
			return true;
		}
		Integer last = LAST.get(player);
		if (Fists.style(player) == null || !Swing.ready(player) || Ripostes.locked(player) || Seize.grappling(player) || Downed.isDowned(player)
			|| Tripped.tripped(player) || last != null && player.tickCount - last < COOLDOWN || Swing.busy(player) && !Swing.of(player).freeRecovery()
			|| !Feathers.spend(player, FEATHERS)) {
			return false;
		}
		Guard.drop(player);
		if (!Swing.kick(player)) {
			return false;
		}
		LAST.put(player, player.tickCount);
		com.jaymospowers.core.Lessons.did(player, "close.kick");
		return true;
	}
}
