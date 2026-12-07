package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Serverbound actions from Arsenal's Travel wheel (Hold Z) and the ] wheel's Powers tab: Pocket Dimension toggle,
 * marking the current spot for Standing Portals, Surface, and the Emberborn Nether rift flip.
 */
public final class ArsenalTravel {
	public static final int POCKET = 0;
	public static final int MARK = 1;
	public static final int SURFACE = 2;
	public static final int EMBER_FLIP = 3;

	public record Action(int action) implements CustomPacketPayload {
		public static final Type<Action> TYPE = new Type<>(JaymosPowers.id("arsenal_travel"));
		public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Action::action,
			Action::new);

		@Override
		public Type<Action> type() {
			return TYPE;
		}
	}

	private ArsenalTravel() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Action.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (!Powers.has(player, ArsenalPower.INSTANCE) || !player.isAlive() || player.isSpectator() || Mastery.starterOnly(player)) {
				return;
			}
			switch (payload.action()) {
				case POCKET -> {
					if (ArsenalPower.INSTANCE.slotUnlocked(player, "mode")) {
						ArsenalPocket.toggle(player);
					}
				}
				case MARK -> {
					if (ArsenalPlaces.unlocked(player)) {
						ArsenalPlaces.mark(player);
					}
				}
				case SURFACE -> ArsenalSurface.cast(player);
				case EMBER_FLIP -> {
					if (ArsenalPower.INSTANCE.slotUnlocked(player, "mode")) {
						ArsenalEmber.flip(player);
					}
				}
				default -> {
				}
			}
		});
	}
}
