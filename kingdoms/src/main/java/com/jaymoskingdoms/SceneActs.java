package com.jaymoskingdoms;

import java.util.Locale;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * What a body does in a cutscene ({@link Staging}): the whole-body things, on a player as much as on anyone else, drawn by
 * the client's {@code ScenePose}. The smaller ones, hands and head while talking, are {@link Chats.Emote}'s, and a scene
 * names either the same way ({@code "pose": "kneel"}, {@code "pose": "plead"}).
 */
public final class SceneActs {
	/** The whole-body acts: how long each takes when a scene doesn't say (ticks), and whether it's kept up until told to stop. */
	public enum Act {
		/** Down on one knee. */
		KNEEL(12, true),
		/** Down on both knees, face in the hands. */
		BREAK_DOWN(16, true),
		/** Sat on the ground. */
		SIT(14, true),
		/** Down on their back, as they lie after falling. */
		FALL(14, true),
		/** A weapon (or a fist) drawn back and brought down: the blow lands at {@link #BLOW}. */
		STRIKE(22, false),
		/** A weapon held up over the head. */
		RAISE(8, true),
		/** Both arms up before the face, braced. */
		GUARD(6, true),
		/** Knocked back a step by a blow, and up again. */
		STAGGER(18, false),
		/** Both hands shoved out in front. */
		PUSH(16, false),
		/** Something held out in one hand, for another to take. */
		HOLD_OUT(8, true),
		/** A bow from the waist. */
		BOW(34, false),
		/** A hand laid on the shoulder of the one in front. */
		HAND_ON_SHOULDER(10, true),
		/** An arm up, waving them on. */
		BECKON(34, false),
		/** Turned half away, the head down. */
		HANG_HEAD(12, true);

		public final int ticks;
		public final boolean kept;

		Act(int ticks, boolean kept) {
			this.ticks = ticks;
			this.kept = kept;
		}
	}

	/** When a {@link Act#STRIKE}'s blow lands (ticks into it), and a {@link Act#PUSH}'s. */
	public static final int BLOW = 11, SHOVE = 6;
	/** What {@link Doing#act} says for nothing any more. */
	public static final int REST = -1;

	/** Server → everyone who can see {@code entity}: they do {@code act}, for {@code ticks} (0: until told otherwise). */
	public record Doing(int entity, int act, int ticks) implements CustomPacketPayload {
		public static final Type<Doing> TYPE = new Type<>(JaymosKingdoms.id("scene_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Doing> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeVarInt(p.act + 1);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Doing(buf.readVarInt(), buf.readVarInt() - 1, buf.readVarInt()));

		@Override
		public Type<Doing> type() {
			return TYPE;
		}
	}

	private SceneActs() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Doing.TYPE, Doing.CODEC);
	}

	/** The whole-body act called {@code name}, or null. */
	static @Nullable Act act(String name) {
		for (Act a : Act.values()) {
			if (a.name().toLowerCase(Locale.ROOT).equals(name)) {
				return a;
			}
		}
		return null;
	}

	/** The talking gesture called {@code name}, or null. */
	static Chats.@Nullable Emote emote(String name) {
		for (Chats.Emote e : Chats.Emote.values()) {
			if (e.name().toLowerCase(Locale.ROOT).equals(name)) {
				return e;
			}
		}
		return null;
	}

	/** {@code who} does {@code act} for everyone watching, for {@code ticks} (0: kept up until {@link #rest}). */
	static void play(LivingEntity who, Act act, int ticks) {
		send(who, new Doing(who.getId(), act.ordinal(), ticks));
	}

	/** {@code who} stands easy again. */
	static void rest(LivingEntity who) {
		send(who, new Doing(who.getId(), REST, 0));
	}

	/** {@code who}'s hands and head act out {@code emote}: {@link Chats#emote}, and on a player's own screen too. */
	static void gesture(ServerLevel level, LivingEntity who, Chats.Emote emote) {
		Chats.emote(level, who, emote);
		if (who instanceof ServerPlayer self && !PlayerLookup.tracking(who).contains(self) && ServerPlayNetworking.canSend(self, Chats.Act.TYPE)) {
			ServerPlayNetworking.send(self, new Chats.Act(who.getId(), emote.ordinal()));
		}
	}

	private static void send(LivingEntity who, Doing doing) {
		boolean told = false;
		for (ServerPlayer p : PlayerLookup.tracking(who)) {
			told |= p == who;
			if (ServerPlayNetworking.canSend(p, Doing.TYPE)) {
				ServerPlayNetworking.send(p, doing);
			}
		}
		if (!told && who instanceof ServerPlayer self && ServerPlayNetworking.canSend(self, Doing.TYPE)) {
			ServerPlayNetworking.send(self, doing);
		}
	}
}
