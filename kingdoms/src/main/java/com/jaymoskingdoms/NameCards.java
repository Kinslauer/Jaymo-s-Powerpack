package com.jaymoskingdoms;

import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Name cards (Andy's screen pick, 2026-12-27): the moment someone who matters gives you their name, it comes up across
 * the screen, large, with what they are under it: a ruler, a tribe's captain, a camp's warlord, a quest's champion. Never
 * before you know it ({@link Introductions#learn} is what shows it), and once only. A great beast's name comes the same way
 * as its film ends ({@link com.jaymoskingdoms.films.BossIntros}). Anyone else is simply met.
 */
public final class NameCards {
	/** Server → player: {@code name} across the screen, with {@code what} under it if they're anything. */
	public record Show(Component name, Optional<Component> what) implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(JaymosKingdoms.id("name_card"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				ComponentSerialization.STREAM_CODEC.encode(buf, p.name);
				buf.writeBoolean(p.what.isPresent());
				p.what.ifPresent(c -> ComponentSerialization.STREAM_CODEC.encode(buf, c));
			},
			buf -> new Show(ComponentSerialization.STREAM_CODEC.decode(buf),
				buf.readBoolean() ? Optional.of(ComponentSerialization.STREAM_CODEC.decode(buf)) : Optional.empty()));

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	private NameCards() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
	}

	/** {@code player} has just learned {@code e}'s name: a card for one who matters. */
	static void met(ServerPlayer player, Entity e) {
		Component what = what(player.level().getServer(), e);
		if (what != null) {
			send(player, e.getDisplayName(), what);
		}
	}

	/** A great beast's film has ended: its name. */
	public static void beast(ServerPlayer player, LivingEntity beast) {
		send(player, beast.getDisplayName(), null);
	}

	private static void send(ServerPlayer player, Component name, @Nullable Component what) {
		if (ServerPlayNetworking.canSend(player, Show.TYPE)) {
			ServerPlayNetworking.send(player, new Show(name, Optional.ofNullable(what)));
		}
	}

	/** What {@code e} is, for the line under their name, or null for someone who gets no card. */
	static @Nullable Component what(@Nullable MinecraftServer server, Entity e) {
		if (server == null) {
			return null;
		}
		if (Rulers.is(e)) {
			Faction f = Factions.get(server, Rulers.faction(e));
			return f == null ? null : Component.translatable("card.jaymoskingdoms.ruler", Rulers.title(server, f, Rulers.role(e), Rulers.queen(f)), f.name());
		}
		if (Captains.is(e)) {
			String id = Captains.idOf(e);
			Captains.Captain c = id == null ? null : Captains.get(server, id);
			return c == null ? null : Component.translatable(c.chief() ? "card.jaymoskingdoms.chief" : "card.jaymoskingdoms.captain", Rivals.name(c.tribe()));
		}
		if (Illagers.warlord(e)) {
			return Component.translatable("card.jaymoskingdoms.warlord");
		}
		return QuestFoes.champion(e) ? Component.translatable("card.jaymoskingdoms.quarry") : null;
	}
}
