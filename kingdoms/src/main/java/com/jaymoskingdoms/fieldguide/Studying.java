package com.jaymoskingdoms.fieldguide;

import com.jaymoskingdoms.Classes;
import com.jaymoskingdoms.Classes.PlayerClass;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.tinker.MimicStudy;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-31, on a Red Dead Redemption 2 clip): "you see arthur lock onto a rat and study it with a key, we need the
 * same for our watching and study system". With a beast held by Powers' lock-on (the middle mouse button), holding the
 * Inspect key studies it: a moment's looking ({@link #STUDY_TICKS}, half that for a Ranger) and it has its page in the Field
 * Guide, with all a spyglass's scan gives (a Druid's shape, a Ranger's star: {@link FieldGuideTies}). Known already, the key
 * opens its page. A Tinkerer holding it on anyone using an ability they can copy takes notes faster than by watching alone
 * ({@link MimicStudy}).
 *
 * <p>The server says what the key does to the one held ({@link State}) and does all the counting; the client only says when
 * the key goes down and up ({@link Hold}) and draws it ({@code client.fieldguide.StudyClient}).
 */
public final class Studying {
	/** How long the key is held to learn a beast (ticks), and how much faster a Ranger is. */
	static final int STUDY_TICKS = 30, RANGER_PACE = 2;
	/** How far off it may be (blocks). */
	static final double RANGE = 16.0;
	/** How often (ticks) each player's lock is looked at, and how often a Tinkerer held on an ability notes it down. */
	static final int LOOK_EVERY = 4, NOTE_EVERY = 20;
	/** What each of a Tinkerer's notes is worth (ticks of watching), over the watching that goes on anyway. */
	static final int NOTE_WORTH = 40;
	/** A beast that slips out of sight or reach while it's studied is waited for this long (ticks) before it's lost. */
	static final int LOST_TICKS = 15;

	/** What the key does to the one held: nothing, learns its page, opens its page, or notes down the ability it's using. */
	public static final int NOTHING = 0, PAGE = 1, KNOWN = 2, ABILITY = 3;

	/** Player to server: the key went down on entity {@code id}, or up. */
	public record Hold(int id, boolean on) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosKingdoms.id("study_hold"));
		public static final StreamCodec<ByteBuf, Hold> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hold::id, ByteBufCodecs.BOOL, Hold::on, Hold::new);

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	/** Server to player: what the key does to entity {@code id} ({@link #PAGE} and the rest), and how far along that is (percent). */
	public record State(int id, int does, int percent) implements CustomPacketPayload {
		public static final State NONE = new State(-1, NOTHING, 0);
		public static final Type<State> TYPE = new Type<>(JaymosKingdoms.id("study_state"));
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, State::id, ByteBufCodecs.VAR_INT, State::does,
			ByteBufCodecs.VAR_INT, State::percent, State::new);

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	private static final class Held {
		final int id;
		int ticks, study, lost;

		Held(int id) {
			this.id = id;
		}
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final Map<UUID, State> TOLD = new HashMap<>();

	private Studying() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, context) -> {
			UUID id = context.player().getUUID();
			if (!payload.on()) {
				HELD.remove(id);
			} else if (HELD.get(id) == null || HELD.get(id).id != payload.id()) {
				HELD.put(id, new Held(payload.id()));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Studying::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			TOLD.clear();
		});
	}

	private static void forget(UUID id) {
		HELD.remove(id);
		TOLD.remove(id);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Held held = HELD.get(player.getUUID());
			boolean look = (player.tickCount + player.getId()) % LOOK_EVERY == 0;
			if (held == null && !look) {
				continue;
			}
			LivingEntity target = target(player);
			if (held != null && target == null && player.isAlive() && ++held.lost <= LOST_TICKS) {
				continue;
			}
			if (held != null && target != null) {
				held.lost = 0;
			}
			int does = target == null ? NOTHING : does(player, target);
			if (held != null && (target == null || target.getId() != held.id)) {
				// lost, or the lock moved on to another
				HELD.remove(player.getUUID());
				held = null;
			}
			boolean learned = held != null && study(player, target, does, held);
			if (learned) {
				does = does(player, target);
			}
			if (look || learned) {
				tell(player, target == null ? State.NONE : new State(target.getId(), does, percent(player, target, does, held)));
			}
		}
	}

	/** Whom {@code player} has locked on, near and in sight, or null. */
	private static @Nullable LivingEntity target(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			return null;
		}
		LivingEntity target = PowersCompat.lockFocus(player);
		return target != null && target.isAlive() && target.level() == player.level() && target.distanceToSqr(player) <= RANGE * RANGE
			&& PowersCompat.downedState(player) == 0 && player.hasLineOfSight(target) ? target : null;
	}

	private static int does(ServerPlayer player, LivingEntity target) {
		boolean beast = beast(target) && FieldGuide.studyable(target.getType());
		if (beast && !FieldGuide.has(player, target.getType())) {
			return PAGE;
		}
		if (Classes.is(player, PlayerClass.TINKERER) && MimicStudy.noting(player, target) >= 0) {
			return ABILITY;
		}
		return beast ? KNOWN : NOTHING;
	}

	/** People have no page ({@link Chapters}). */
	private static boolean beast(LivingEntity target) {
		return !(target instanceof Player) && !Temperaments.humanoid(target);
	}

	/** One tick of holding the key on {@code target}. True when it's learned. */
	private static boolean study(ServerPlayer player, LivingEntity target, int does, Held held) {
		if (does == PAGE) {
			held.study += Classes.is(player, PlayerClass.RANGER) ? RANGER_PACE : 1;
			if (held.study < STUDY_TICKS) {
				return false;
			}
			held.study = 0;
			FieldGuideTies.scan(player, target);
			if (!FieldGuide.grant(player, target.getType())) {
				return false;
			}
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.7F, 1.0F);
			return true;
		}
		if (does == ABILITY && ++held.ticks % NOTE_EVERY == 0) {
			MimicStudy.note(player, target, NOTE_WORTH);
		}
		return false;
	}

	private static int percent(ServerPlayer player, LivingEntity target, int does, @Nullable Held held) {
		return switch (does) {
			case PAGE -> held == null ? 0 : Math.min(100, held.study * 100 / STUDY_TICKS);
			case ABILITY -> Math.max(0, MimicStudy.noting(player, target));
			default -> 0;
		};
	}

	private static void tell(ServerPlayer player, State state) {
		if (!state.equals(TOLD.getOrDefault(player.getUUID(), State.NONE)) && ServerPlayNetworking.canSend(player, State.TYPE)) {
			TOLD.put(player.getUUID(), state);
			ServerPlayNetworking.send(player, state);
		}
	}
}
