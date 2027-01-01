package com.jaymoskingdoms.fieldguide;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.fight.stealth.TrailReading;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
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
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-31, on a Red Dead Redemption 2 clip): "you see arthur lock onto a rat and study it with a key, we need the
 * same for our watching and study system". With a beast held by Powers' lock-on (the middle mouse button), holding the
 * Inspect key studies it: a moment's looking ({@link #STUDY_TICKS}, a third of that for a Ranger) and it has its page in the Field
 * Guide, with all a spyglass's scan gives (a Druid's shape, a Ranger's star: {@link FieldGuideTies}). Known already, the key
 * opens its page. A Tinkerer holding it on anyone using an ability they can copy takes notes faster than by watching alone
 * ({@link MimicStudy}).
 *
 * <p>His answers on the same clip: tracking is for "only rangers and that perk" (Read the Ground), and a Ranger studies faster
 * and from further off than anyone else ("make them faster and shorten the range"). With Sneak, the key on a beast they know
 * sets a tracker on its trail: its prints alone show to them, in sight of it or not, till they stop or {@link #TRACK_TICKS}
 * pass ({@link TrailReading#follow}).
 *
 * <p>The server says what the key does to the one held ({@link State}) and does all the counting; the client only says when
 * the key goes down and up ({@link Hold}) and draws it ({@code client.fieldguide.StudyClient}).
 */
public final class Studying {
	/** How long the key is held to learn a beast (ticks), and how much faster a Ranger is. */
	static final int STUDY_TICKS = 30, RANGER_PACE = 3;
	/**
	 * How far off (blocks) a beast may be for a Ranger to study it, and for anyone else; once begun, it may go this much
	 * further. What's known, and a Tinkerer's notes, reach as far as a Ranger's eye.
	 */
	static final double RANGE = FieldGuideTies.RANGER_EYE, CLOSE = 8.0, SLACK = 3.0;
	/** How long a trail is followed (ticks), and how often its prints are shown. */
	static final int TRACK_TICKS = 20 * 90, TRACK_EVERY = 10;
	/** How often (ticks) each player's lock is looked at, and how often a Tinkerer held on an ability notes it down. */
	static final int LOOK_EVERY = 4, NOTE_EVERY = 20;
	/** What each of a Tinkerer's notes is worth (ticks of watching), over the watching that goes on anyway. */
	static final int NOTE_WORTH = 40;
	/** A beast that slips out of sight or reach while it's studied is waited for this long (ticks) before it's lost. */
	static final int LOST_TICKS = 15;

	/** What the key does to the one held: nothing, learns its page, opens its page, or notes down the ability it's using. */
	public static final int NOTHING = 0, PAGE = 1, KNOWN = 2, ABILITY = 3;

	/** Whether {@link State#id} can be tracked: no (not a tracker, or not known yet), yes, or it's being tracked now. */
	public static final int UNTRACKED = 0, TRACKABLE = 1, TRACKING = 2;

	/** Player to server: Sneak and the key on entity {@code id}: follow its trail, or stop. */
	public record Track(int id) implements CustomPacketPayload {
		public static final Type<Track> TYPE = new Type<>(JaymosKingdoms.id("study_track"));
		public static final StreamCodec<ByteBuf, Track> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Track::id, Track::new);

		@Override
		public Type<Track> type() {
			return TYPE;
		}
	}

	/** Player to server: the key went down on entity {@code id}, or up. */
	public record Hold(int id, boolean on) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosKingdoms.id("study_hold"));
		public static final StreamCodec<ByteBuf, Hold> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hold::id, ByteBufCodecs.BOOL, Hold::on, Hold::new);

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	/** Server to player: what the key does to entity {@code id} ({@link #PAGE} and the rest), how far along that is (percent), and {@link #TRACKABLE}. */
	public record State(int id, int does, int percent, int track) implements CustomPacketPayload {
		public static final State NONE = new State(-1, NOTHING, 0, UNTRACKED);
		public static final Type<State> TYPE = new Type<>(JaymosKingdoms.id("study_state"));
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, State::id, ByteBufCodecs.VAR_INT, State::does,
			ByteBufCodecs.VAR_INT, State::percent, ByteBufCodecs.VAR_INT, State::track, State::new);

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
	/** The beast a tracker follows, where, and until when (game time). */
	private record Trail(int id, ResourceKey<Level> where, long until) {
	}

	private static final Map<UUID, Trail> TRAILS = new HashMap<>();
	private static final Map<UUID, State> TOLD = new HashMap<>();

	private Studying() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Track.TYPE, Track.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, context) -> {
			UUID id = context.player().getUUID();
			if (!payload.on()) {
				HELD.remove(id);
			} else if (HELD.get(id) == null || HELD.get(id).id != payload.id()) {
				HELD.put(id, new Held(payload.id()));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Track.TYPE, (payload, context) -> track(context.player(), payload.id()));
		ServerTickEvents.END_SERVER_TICK.register(Studying::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			TRAILS.clear();
			TOLD.clear();
		});
	}

	private static void forget(UUID id) {
		HELD.remove(id);
		TOLD.remove(id);
		TRAILS.remove(id);
	}

	/** {@code player} takes up the trail of the beast they have locked on, if they know it and can track, or lets it go. */
	private static void track(ServerPlayer player, int id) {
		LivingEntity target = target(player);
		if (target == null || target.getId() != id) {
			return;
		}
		Trail trail = TRAILS.get(player.getUUID());
		if (trail != null && trail.id() == id) {
			TRAILS.remove(player.getUUID());
		} else if (tracks(player, target, does(player, target, false)) == TRACKABLE) {
			TRAILS.put(player.getUUID(), new Trail(id, player.level().dimension(), player.level().getGameTime() + TRACK_TICKS));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.4F, 0.9F);
		}
	}

	/** Shows {@code player} the trail they follow, and lets it go when its time is up or they can't track any more. */
	private static void trail(ServerPlayer player) {
		Trail trail = TRAILS.get(player.getUUID());
		if (trail == null) {
			return;
		}
		int rank = TrailReading.follows(player);
		if (rank < 0 || !player.isAlive() || player.level().dimension() != trail.where() || player.level().getGameTime() > trail.until()) {
			TRAILS.remove(player.getUUID());
		} else if ((player.tickCount + player.getId()) % TRACK_EVERY == 0) {
			TrailReading.follow(player.level(), player, rank, trail.id());
		}
	}

	private static int tracks(ServerPlayer player, LivingEntity target, int does) {
		if (does != KNOWN || TrailReading.follows(player) < 0) {
			return UNTRACKED;
		}
		Trail trail = TRAILS.get(player.getUUID());
		return trail != null && trail.id() == target.getId() ? TRACKING : TRACKABLE;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			trail(player);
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
			int does = target == null ? NOTHING : does(player, target, held != null && held.id == target.getId());
			if (held != null && (target == null || target.getId() != held.id)) {
				// lost, or the lock moved on to another
				HELD.remove(player.getUUID());
				held = null;
			}
			boolean learned = held != null && study(player, target, does, held);
			if (learned) {
				does = does(player, target, true);
			}
			if (look || learned) {
				tell(player, target == null ? State.NONE : new State(target.getId(), does, percent(player, target, does, held),
					tracks(player, target, does)));
			}
		}
	}

	/** Whom {@code player} has locked on, near and in sight, or null. */
	private static @Nullable LivingEntity target(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			return null;
		}
		LivingEntity target = PowersCompat.lockFocus(player);
		return target != null && target.isAlive() && target.level() == player.level() && target.distanceToSqr(player) <= (RANGE + SLACK) * (RANGE + SLACK)
			&& PowersCompat.downedState(player) == 0 && player.hasLineOfSight(target) ? target : null;
	}

	private static int does(ServerPlayer player, LivingEntity target, boolean begun) {
		boolean beast = beast(target) && FieldGuide.studyable(target.getType());
		if (beast && !FieldGuide.has(player, target.getType())) {
			double reach = reach(player) + (begun ? SLACK : 0.0);
			return target.distanceToSqr(player) <= reach * reach ? PAGE : NOTHING;
		}
		if (Classes.is(player, PlayerClass.TINKERER) && MimicStudy.noting(player, target) >= 0) {
			return ABILITY;
		}
		return beast ? KNOWN : NOTHING;
	}

	/** How far off {@code player} can study a beast they don't know (blocks). */
	static double reach(Player player) {
		return Classes.is(player, PlayerClass.RANGER) ? RANGE : CLOSE;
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
