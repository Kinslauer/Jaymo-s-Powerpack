package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Dege (2026-12-12): "you can also hold the wound at anytime with ] so you lose less blood while moving". Hold wound, on
 * the ] wheel's Skills slice while you have an open cut or a stump: picked (or a tap of ] after), your hand presses on your
 * cuts until you pick it again or they're all closed. Held, you lose {@link #HOLD_SHARE} of the blood you would: downed,
 * the Bleeding out meter drains that much slower and the pool under you grows that much slower ({@code BleedOut}); on your
 * feet, a cut drips half as often and its bleeding hurts half as much ({@link Bleeding}). Lying still and holding both
 * count, one on the other.
 */
public final class WoundHold {
	/** The share of their bleeding a player holding their wounds still loses. */
	public static final float HOLD_SHARE = 0.5F;
	/** On a player who has held their wounds once: the downed hint stops telling them how ({@code Downed.holdTip}). */
	public static final String TOLD_TAG = "jaymospowers.held_wounds";
	/** On a player pressing on their cuts. Synced to all; not saved (let go by a restart). */
	public static final AttachmentType<Boolean> HOLDING = AttachmentRegistry.create(JaymosPowers.id("wound_hold"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** The ] wheel's Hold wound: hold your cuts, or let go. */
	public record Toggle() implements CustomPacketPayload {
		public static final Type<Toggle> TYPE = new Type<>(JaymosPowers.id("wound_hold"));
		public static final StreamCodec<ByteBuf, Toggle> CODEC = StreamCodec.unit(new Toggle());

		@Override
		public Type<Toggle> type() {
			return TYPE;
		}
	}

	private WoundHold() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Toggle.TYPE, Toggle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Toggle.TYPE, (payload, ctx) -> toggle(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(HOLDING) && (!player.isAlive() || Bleeding.bleeding(player) == 0)) {
					// (nothing left open to hold: the hand comes away by itself)
					player.removeAttached(HOLDING);
				}
			}
		});
	}

	/** Whether {@code body} is holding its wounds shut (both sides). */
	public static boolean holding(Entity body) {
		return body.hasAttached(HOLDING);
	}

	/** The share of its bleeding {@code body} loses: {@link #HOLD_SHARE} while it holds its wounds, else all of it. */
	public static float share(Entity body) {
		// (Andy's survival picks, 2026-12-21) just up from being downed, the cuts hold off a moment (Downed#breathing)
		if (Downed.breathing(body)) {
			return 0.0F;
		}
		return holding(body) ? HOLD_SHARE : 1.0F;
	}

	/** Holds {@code player}'s cuts, or lets go; with nothing open, says so. */
	static void toggle(ServerPlayer player) {
		if (holding(player)) {
			player.removeAttached(HOLDING);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wound_hold.off").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!player.isAlive() || Bleeding.bleeding(player) == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wound_hold.none").withStyle(ChatFormatting.GRAY));
			return;
		}
		player.setAttached(HOLDING, true);
		player.addTag(TOLD_TAG);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wound_hold.on").withStyle(ChatFormatting.RED));
	}
}
