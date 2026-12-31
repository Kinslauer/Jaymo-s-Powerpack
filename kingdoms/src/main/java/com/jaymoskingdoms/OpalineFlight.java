package com.jaymoskingdoms;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/** Perfect Opaline's own wings. No creative flight permission, Valor or equipment required. */
public final class OpalineFlight {
	// Signed start time plus one. Opening is positive, closing negative. Sync only on transitions.
	public static final AttachmentType<Long> HINGE = AttachmentRegistry.create(JaymosKingdoms.id("opaline_wings"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	public static final int UNFOLD = 12;
	public static final float SPEED = 0.48F;

	private OpalineFlight() {}

	public record Spread(boolean open) implements CustomPacketPayload {
		public static final Type<Spread> TYPE = new Type<>(JaymosKingdoms.id("opaline_spread"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Spread> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.open()), buf -> new Spread(buf.readBoolean()));

		@Override
		public Type<Spread> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Spread.TYPE, Spread.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Spread.TYPE, (request, context) -> {
			ServerPlayer player = context.player();
			if (request.open() == flying(player)) {
				return;
			}
			if (request.open() && (!canStayUp(player) || player.onGround())) {
				return;
			}
			turn(player, request.open());
		});
	}

	public static boolean mature(Player player) {
		return BioBuilt.form(player) == 2 && Heritage.Kind.BIOBUILT.key().equals(player.getAttached(Heritage.HERITAGE))
			&& HeritageVariants.Variant.OPALINE.key().equals(player.getAttached(HeritageVariants.VARIANT));
	}

	public static boolean flying(Player player) {
		return player.getAttachedOrElse(HINGE, 0L) > 0;
	}

	private static boolean canStayUp(ServerPlayer player) {
		return mature(player) && player.isAlive() && !player.isSpectator() && !player.isPassenger()
			&& !player.getAbilities().mayfly && !player.isFallFlying() && !player.isInWater() && !player.isInLava()
			&& !Downed.isDowned(player) && !ValorWings.flying(player) && !GravitasPlayers.flying(player);
	}

	private static void turn(ServerPlayer player, boolean open) {
		long now = player.level().getGameTime() + 1;
		long previous = player.getAttachedOrElse(HINGE, 0L);
		long remaining = previous == 0 ? 0 : Math.clamp(UNFOLD - (now - Math.abs(previous)), 0L, UNFOLD);
		long start = Math.max(1, now - remaining);
		player.setAttached(HINGE, open ? start : -start);
		player.resetFallDistance();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
			SoundSource.PLAYERS, 0.55F, open ? 1.4F : 0.8F);
	}

	static void tick(ServerPlayer player) {
		Long start = player.getAttached(HINGE);
		if (start == null) {
			return;
		}
		if (start < 0) {
			if (player.level().getGameTime() + 1 + start >= UNFOLD) {
				player.removeAttached(HINGE);
			}
		} else if (!canStayUp(player) || player.onGround()) {
			turn(player, false);
		} else {
			player.resetFallDistance();
			WorldSounds.wingbeat(player.level(), player, "opaline", 8, 12, SoundSource.PLAYERS, SoundEvents.PHANTOM_FLAP, 0.24F, 1.65F);
		}
	}
}
