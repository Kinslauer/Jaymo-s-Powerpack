package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.pw.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * Kitchen's cut-down crawl (Powers' Crawl without the key, the rolls and lying on your back): what the ledge grab needs
 * to pull you up and in onto your belly under a gap one block high (Andy, 2026-12-10: "allow crawling into single block
 * gaps"). The flag holds you flat ({@code CrawlPoseMixin}); once there's room to stand again it lets go by itself, and
 * vanilla's own crawl takes over wherever the ceiling stays low.
 */
public final class Crawl {
	/** On a crawling player: present while they crawl (synced to everyone). */
	public static final AttachmentType<Boolean> CRAWLING = AttachmentRegistry.create(JaymosPowers.id("crawling"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Never set in Kitchen (Powers' lying on your back). */
	public static final AttachmentType<Boolean> SUPINE = AttachmentRegistry.create(JaymosPowers.id("crawl_supine"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Client only: the local player's entity id while they crawl (their own pose flips at once), -1 when not. */
	public static volatile int localCrawler = -1;

	/** Client → server: the player started ({@code true}) or stopped crawling. */
	public record Key(boolean down) implements CustomPacketPayload {
		public static final Type<Key> TYPE = new Type<>(JaymosPowers.id("crawl_key"));
		public static final StreamCodec<ByteBuf, Key> CODEC = ByteBufCodecs.BOOL.map(Key::new, Key::down);

		@Override
		public Type<Key> type() {
			return TYPE;
		}
	}

	private Crawl() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Key.TYPE, Key.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Key.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (payload.down() && canCrawl(player)) {
				player.setAttached(CRAWLING, true);
			} else {
				player.removeAttached(CRAWLING);
			}
		});
		// up again as soon as there's room to stand (and not mid-climb onto a ledge)
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(CRAWLING) && !Ledge.proneClimbing(player)
					&& (!canCrawl(player) || fitsStanding(player))) {
					player.removeAttached(CRAWLING);
				}
			}
		});
	}

	/** Whether a crawl can hold this player flat right now (not in water, flying, gliding, riding or spectating). */
	public static boolean canCrawl(Player player) {
		return !player.isSpectator() && !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().flying
			&& !player.isInWater() && !player.isSleeping();
	}

	/** Whether this player is crawling by the flag (on either side). */
	public static boolean crawling(Player player) {
		if (player.level().isClientSide() && player.getId() == localCrawler) {
			return true;
		}
		return player.hasAttached(CRAWLING);
	}

	/** Whether the player would fit standing up where they are (no block in the way). */
	public static boolean fitsStanding(Player player) {
		return player.level().noCollision(player, player.getDimensions(Pose.STANDING).makeBoundingBox(player.position()).deflate(1.0E-7));
	}
}
