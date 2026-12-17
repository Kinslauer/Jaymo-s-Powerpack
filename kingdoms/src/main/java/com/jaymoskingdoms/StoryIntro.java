package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Andy (2026-12-16): "when you reincarnate for the first time or first join the server the screen should stay black then
 * start writing like the end of the game 'who are you?' slowly", a pause after "Who". On a rebirth (his note): "you're
 * back?! who are you now?". Each plays once per player in a world or on a server: the first time they join it with
 * nothing of their story told yet, and the first time they are born again there ({@link LifeStory#reincarnate}). The
 * client types it on black ({@code StoryIntroScreen}), while the world loads behind it, before the story's first page.
 */
public final class StoryIntro {
	/** Which intros a player has had here: {@link #JOINED}, {@link #REBORN}. Kept through deaths and new lives. */
	static final AttachmentType<Integer> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("story_intros"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	static final int JOINED = 1, REBORN = 2;

	/** Server to player: type the intro on black ({@code reborn}: the rebirth's line, else the first join's). */
	public record Intro(boolean reborn) implements CustomPacketPayload {
		public static final Type<Intro> TYPE = new Type<>(JaymosKingdoms.id("story_intro"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Intro> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.reborn), buf -> new Intro(buf.readBoolean()));

		@Override
		public Type<Intro> type() {
			return TYPE;
		}
	}

	private StoryIntro() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Intro.TYPE, Intro.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			// a new character: nothing of their story told yet
			if (LifeStory.untold(player)) {
				send(player, JOINED);
			}
		});
	}

	/** {@code player} is being born again (before the story is asked anew): the rebirth's intro, if it's their first. */
	static void reborn(ServerPlayer player) {
		send(player, REBORN);
	}

	private static void send(ServerPlayer player, int which) {
		int seen = player.getAttachedOrElse(SEEN, 0);
		if ((seen & which) != 0 || !ServerPlayNetworking.canSend(player, Intro.TYPE)) {
			return;
		}
		player.setAttached(SEEN, seen | which);
		ServerPlayNetworking.send(player, new Intro(which == REBORN));
	}
}
