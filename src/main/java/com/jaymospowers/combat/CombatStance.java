package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * Whether a player is in Combo Clash's combat mode, told to everyone: a fist fighter's stance (gauntlets, bracers, a cestus,
 * boxing's styles) is only taken up in it (Andy, 2026-11-30: "you should only enter the stance within combat mode"). Combo
 * Clash keeps the mode on the client alone, so the client says when it changes. Without Combo Clash the stance is always up.
 */
public final class CombatStance {
	/** On a player in combat mode. */
	public static final AttachmentType<Boolean> MODE = AttachmentRegistry.create(JaymosPowers.id("combat_mode"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client to server: combat mode went on or off. */
	public record Mode(boolean on) implements CustomPacketPayload {
		public static final Type<Mode> TYPE = new Type<>(JaymosPowers.id("combat_mode"));
		public static final StreamCodec<ByteBuf, Mode> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Mode::on, Mode::new);

		@Override
		public Type<Mode> type() {
			return TYPE;
		}
	}

	private static final boolean CLASH = FabricLoader.getInstance().isModLoaded("comboclash");

	private CombatStance() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Mode.TYPE, Mode.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Mode.TYPE, (payload, context) -> {
			if (payload.on()) {
				context.player().setAttached(MODE, true);
			} else {
				context.player().removeAttached(MODE);
			}
		});
	}

	/** Whether {@code player} stands ready to fight (both sides). */
	public static boolean on(Player player) {
		return !CLASH || Boolean.TRUE.equals(player.getAttached(MODE));
	}
}
