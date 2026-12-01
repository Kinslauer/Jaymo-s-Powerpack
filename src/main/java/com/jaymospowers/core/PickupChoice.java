package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * Who has switched right-click pickup off ({@code PickupSettings} on the client) and so picks items up by walking over
 * them, whatever Interactic Renewed's auto pickup says for everyone else ({@code InteracticHelpersMixin}). The client
 * keeps the choice, and sends it on joining and on every change.
 */
public final class PickupChoice {
	/** Present on a player who picks items up by walking over them. Not saved: the client sends it again on joining. */
	public static final AttachmentType<Boolean> WALK_OVER = AttachmentRegistry.create(JaymosPowers.id("walk_over_pickup"),
		builder -> builder.copyOnDeath());

	/** Client to server: whether walking over items picks them up. */
	public record SetWalkOver(boolean on) implements CustomPacketPayload {
		public static final Type<SetWalkOver> TYPE = new Type<>(JaymosPowers.id("walk_over_pickup"));
		public static final StreamCodec<ByteBuf, SetWalkOver> CODEC = ByteBufCodecs.BOOL.map(SetWalkOver::new, SetWalkOver::on);

		@Override
		public Type<SetWalkOver> type() {
			return TYPE;
		}
	}

	private PickupChoice() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(SetWalkOver.TYPE, SetWalkOver.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SetWalkOver.TYPE, (payload, ctx) -> {
			if (payload.on()) {
				ctx.player().setAttached(WALK_OVER, true);
			} else {
				ctx.player().removeAttached(WALK_OVER);
			}
		});
	}

	/** Whether {@code player} picks items up by walking over them. */
	public static boolean walksOver(Player player) {
		return player.hasAttached(WALK_OVER);
	}
}
