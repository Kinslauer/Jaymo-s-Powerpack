package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Talk between people made readable (Andy, 2026-12-03: "chats to each other should have the overhead box colored in the
 * same matching random color, so that interactions are also readable literally. they should emote, (rubbing head,
 * gesturing while speaking casually, pointing, clap, laugh, etc."):
 * <ul>
 * <li>{@link #colour}: a talk's own colour, drawn once when it starts; every line in it goes out through
 * {@link Speech#chat} in that colour, so both (or all) sides' boxes match;</li>
 * <li>{@link #emote}: a body's arms (and head) act out what's said for {@link Emote#ticks} (the client's {@code TalkPose}
 * poses them, as {@code CastPose} poses a caster's);</li>
 * <li>{@link #later}: a line (and its emote) said a few ticks on, for an answer that should come after a beat.</li>
 * </ul>
 */
public final class Chats {
	/** What a body does while it talks. */
	public enum Emote {
		/** Hands moving with the words, as anyone talking easily. */
		GESTURE(40),
		/** An arm out at something (or someone). */
		POINT(30),
		/** Hands clapped, a few times. */
		CLAP(30),
		/** Head back, shoulders shaking. */
		LAUGH(40),
		/** A hand rubbing the back of the head: unsure, sheepish, or put out. */
		RUB_HEAD(45),
		/** Both hands open, held out: asking for something. */
		PLEAD(50),
		/** The head shaken, a hand waved off: no. */
		SHAKE(30),
		/** Face in the hands, shoulders shaking: weeping. */
		CRY(80),
		/** A nod. */
		NOD(20);

		public final int ticks;

		Emote(int ticks) {
			this.ticks = ticks;
		}
	}

	/** Server → watching players: {@code entity} acts out {@code emote}. */
	public record Act(int entity, int emote) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("talk_emote"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeVarInt(p.emote);
			},
			buf -> new Act(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** Lines heard this far. */
	public static final double RANGE = 14.0;

	private record Later(ServerLevel level, Entity speaker, Component words, int colour, long at, Emote emote) {
	}

	private static final List<Later> LATER = new ArrayList<>();

	private Chats() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Act.TYPE, Act.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Chats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LATER.clear());
	}

	/**
	 * A talk's colour (RGB): a bright, clear hue drawn at random (never so pale it reads as plain white words, nor so dark
	 * the box's shade goes black).
	 */
	public static int colour(RandomSource random) {
		return Mth.hsvToRgb(random.nextFloat(), 0.55F + random.nextFloat() * 0.3F, 0.85F + random.nextFloat() * 0.15F) & 0xFFFFFF;
	}

	/** {@code speaker} says {@code words} in a talk of {@code colour}, acting it out with {@code emote} (null: none). */
	public static void say(ServerLevel level, Entity speaker, Component words, int colour, @org.jspecify.annotations.Nullable Emote emote) {
		Speech.chat(level, speaker, words, colour, RANGE);
		if (emote != null) {
			emote(level, speaker, emote);
		}
	}

	/** {@code speaker} says {@code words} {@code ticks} from now, in {@code colour}, with {@code emote} (null: none). */
	public static void later(ServerLevel level, Entity speaker, Component words, int colour, int ticks, @org.jspecify.annotations.Nullable Emote emote) {
		LATER.add(new Later(level, speaker, words, colour, level.getGameTime() + Math.max(1, ticks), emote));
	}

	/** {@code who}'s arms act out {@code emote}, for everyone watching. */
	public static void emote(ServerLevel level, Entity who, Emote emote) {
		if (!(who instanceof LivingEntity)) {
			return;
		}
		Act act = new Act(who.getId(), emote.ordinal());
		for (ServerPlayer p : PlayerLookup.tracking(who)) {
			if (ServerPlayNetworking.canSend(p, Act.TYPE)) {
				ServerPlayNetworking.send(p, act);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (LATER.isEmpty()) {
			return;
		}
		for (Iterator<Later> it = LATER.iterator(); it.hasNext();) {
			Later l = it.next();
			if (l.level.getGameTime() < l.at) {
				continue;
			}
			it.remove();
			if (l.speaker.isAlive() && !l.speaker.isRemoved()) {
				say(l.level, l.speaker, l.words, l.colour, l.emote);
			}
		}
	}
}
