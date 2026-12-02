package com.jaymospowers.baubles;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Items;

/**
 * Andy, 2026-12-01: "can you make others see it?" A spyglass worn as a bauble is raised to the eye while its wearer zooms
 * through it (Shift + Left Alt, {@code client/SneakZoom}). The wearer's game says so ({@link Raise}); everyone else's draws
 * the spyglass held up to the eye in the off hand ({@code client/baubles/WornSpyglassClient}) and hears it go up and down.
 * Lowered, the worn spyglass hangs on the chest, drawn from the worn looks everyone already gets ({@link Baubles#LOOKS}).
 */
public final class WornSpyglass {
	/** On a player: their worn spyglass is up at the eye now (synced to everyone, not saved). */
	public static final AttachmentType<Boolean> RAISED = AttachmentRegistry.create(JaymosPowers.id("spyglass_raised"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client → server: my worn spyglass goes up to the eye ({@code up}) or down again. */
	public record Raise(boolean up) implements CustomPacketPayload {
		public static final Type<Raise> TYPE = new Type<>(JaymosPowers.id("spyglass_raise"));
		public static final StreamCodec<ByteBuf, Raise> CODEC = ByteBufCodecs.BOOL.map(Raise::new, Raise::up);

		@Override
		public Type<Raise> type() {
			return TYPE;
		}
	}

	private WornSpyglass() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Raise.TYPE, Raise.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Raise.TYPE, (payload, context) -> raise(context.player(), payload.up()));
	}

	private static void raise(ServerPlayer player, boolean up) {
		boolean was = raised(player);
		boolean now = up && player.isAlive() && !player.isSpectator() && Baubles.wears(player, Items.SPYGLASS);
		if (now == was) {
			return;
		}
		if (now) {
			player.setAttached(RAISED, true);
		} else {
			player.removeAttached(RAISED);
		}
		// the wearer's own game plays these itself
		player.level().playSound(player, player.getX(), player.getY(), player.getZ(),
			now ? SoundEvents.SPYGLASS_USE : SoundEvents.SPYGLASS_STOP_USING, SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	/** This player's worn spyglass is up at the eye. */
	public static boolean raised(net.minecraft.world.entity.player.Player player) {
		return Boolean.TRUE.equals(player.getAttached(RAISED));
	}
}
