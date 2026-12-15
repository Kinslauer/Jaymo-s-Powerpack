package com.jaymospowers.combat.strings;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.core.within.FootingsLink;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The Footings stance (Andy's picks for the Within, 2026-12-14): a second kind of string, chosen beside the normal one.
 * A fighter always stands in one of four {@link Footing footings} (which foot leads, and square or turned). In this
 * stance every blow ends in a footing and the next blow starts from it: the player sets a short list of moves for each
 * footing ({@link #moves}), the engine throws the next move of the list for the footing they stand in, and the move's
 * {@code footing} in the move data ({@code combat.moves.MoveData.Move#footing}: same, switch, turn, both) moves them to
 * the footing it leaves them in ({@link Footing#after}). A short step changes footing without a blow ({@link #step}).
 *
 * <p>The moves are the same picks {@link StringPicks} keeps for a string, by the same kinds ({@link StringPicks#kind},
 * {@link StringPicks#fistKind}, {@link StringPicks#ZFIGHTER}, {@link StringPicks#TAIL}): a weapon's attack by its place in
 * the weapon's list, a punch by its place, a Z Fighter's move by its id, a tail move by its pick (below 0). A pick is
 * checked as StringPicks checks one ({@link StringPicks#mayPick}).
 *
 * <p>This is the API the string editor reads and writes. Reading works on either side; writing on the server, or from
 * the client by sending {@link UseStance}, {@link SetMoves} or {@link Step}, which the server takes only from a player
 * inside the Within ({@code core.within.Within#inside}), where strings are set. The choices are saved and kept through an
 * ordinary death; Reincarnate wipes them with the rest of the character (they are the pack's own attachments).
 */
public final class Footings {
	/** The most moves one footing's list holds. */
	public static final int MAX_MOVES = 4;
	/** The footing a fighter starts in, and stands in again on taking up or leaving the stance (a pause in the string keeps the footing). */
	public static final Footing START = Footing.RIGHT_SQUARE;
	/** How long a step from one footing to another takes (ticks): no blow starts until it's done. */
	public static final int STEP_TICKS = 5;

	/** The four footings: which foot leads, and whether the body is square to the foe or turned side-on. */
	public enum Footing {
		LEFT_SQUARE("left_square", true, false),
		LEFT_TURNED("left_turned", true, true),
		RIGHT_SQUARE("right_square", false, false),
		RIGHT_TURNED("right_turned", false, true);

		public final String id;
		public final boolean leftLead;
		public final boolean turned;

		Footing(String id, boolean leftLead, boolean turned) {
			this.id = id;
			this.leftLead = leftLead;
			this.turned = turned;
		}

		/** The footing with {@code leftLead} and {@code turned}. */
		public static Footing of(boolean leftLead, boolean turned) {
			return leftLead ? turned ? LEFT_TURNED : LEFT_SQUARE : turned ? RIGHT_TURNED : RIGHT_SQUARE;
		}

		/**
		 * The footing a blow leaves you in when it starts from this one, by its move's footing change: {@code same},
		 * {@code switch} (the other foot leads), {@code turn} (square to turned, or back) or {@code both}. Anything else
		 * is taken as {@code same}.
		 */
		public Footing after(String change) {
			return switch (change) {
				case "switch" -> of(!this.leftLead, this.turned);
				case "turn" -> of(this.leftLead, !this.turned);
				case "both" -> of(!this.leftLead, !this.turned);
				default -> this;
			};
		}

		/** The footing whose {@link #id} is {@code id}, or null. */
		public static @Nullable Footing byId(String id) {
			for (Footing footing : values()) {
				if (footing.id.equals(id)) {
					return footing;
				}
			}
			return null;
		}

		/** The footing at {@code ordinal}, or {@link #START} for one out of range. */
		public static Footing byOrdinal(int ordinal) {
			Footing[] all = values();
			return ordinal >= 0 && ordinal < all.length ? all[ordinal] : START;
		}
	}

	private static final StreamCodec<ByteBuf, Map<String, List<Integer>>> LISTS_SYNC = ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(
		HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()));

	/** Whether each player fights in the Footings stance. Saved, kept through an ordinary death; the owner's client sees it. */
	public static final AttachmentType<Boolean> STANCE = AttachmentRegistry.create(JaymosPowers.id("footings_stance"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/**
	 * Each player's moves for each footing, by string kind and then by footing ({@link Footing#id}). Saved, kept through an
	 * ordinary death; the owner's client sees it.
	 */
	public static final AttachmentType<Map<String, Map<String, List<Integer>>>> MOVES = AttachmentRegistry.create(JaymosPowers.id("footings_moves"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()))).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, Map<String, List<Integer>>, Map<String, Map<String, List<Integer>>>>map(HashMap::new,
				ByteBufCodecs.STRING_UTF8, LISTS_SYNC), AttachmentSyncPredicate.targetOnly()));

	/** The footing each player stands in ({@link Footing#ordinal}). Not saved; every client sees it, so the body starts from the right foot. */
	public static final AttachmentType<Integer> CURRENT = AttachmentRegistry.create(JaymosPowers.id("footing"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Client to server: fight in the Footings stance, or not. */
	public record UseStance(boolean on) implements CustomPacketPayload {
		public static final Type<UseStance> TYPE = new Type<>(JaymosPowers.id("footings_use"));
		public static final StreamCodec<ByteBuf, UseStance> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, UseStance::on, UseStance::new);

		@Override
		public Type<UseStance> type() {
			return TYPE;
		}
	}

	/** Client to server: set the moves of {@code footing} ({@link Footing#ordinal}) for the string kept as {@code kind}. */
	public record SetMoves(String kind, int footing, List<Integer> moves) implements CustomPacketPayload {
		public static final Type<SetMoves> TYPE = new Type<>(JaymosPowers.id("footings_moves"));
		public static final StreamCodec<ByteBuf, SetMoves> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, SetMoves::kind,
			ByteBufCodecs.VAR_INT, SetMoves::footing, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_MOVES)), SetMoves::moves, SetMoves::new);

		@Override
		public Type<SetMoves> type() {
			return TYPE;
		}
	}

	/** Client to server: step to {@code footing} ({@link Footing#ordinal}) without a blow. */
	public record Step(int footing) implements CustomPacketPayload {
		public static final Type<Step> TYPE = new Type<>(JaymosPowers.id("footings_step"));
		public static final StreamCodec<ByteBuf, Step> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Step::footing, Step::new);

		@Override
		public Type<Step> type() {
			return TYPE;
		}
	}

	private Footings() {
	}

	public static void init() {
		// the Within's editor reads and sets the stance through its link (both sides, so its Footings page shows on the client)
		FootingsLink.connect(new Link());
		PayloadTypeRegistry.serverboundPlay().register(UseStance.TYPE, UseStance.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetMoves.TYPE, SetMoves.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Step.TYPE, Step.CODEC);
		// (strings are set only in the Within: a client's ask from anywhere else is turned down)
		ServerPlayNetworking.registerGlobalReceiver(UseStance.TYPE, (payload, ctx) -> {
			if (com.jaymospowers.core.within.Within.inside(ctx.player())) {
				setUses(ctx.player(), payload.on());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(SetMoves.TYPE, (payload, ctx) -> {
			if (com.jaymospowers.core.within.Within.inside(ctx.player())) {
				setMoves(ctx.player(), payload.kind(), Footing.byOrdinal(payload.footing()), payload.moves());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, ctx) -> {
			if (com.jaymospowers.core.within.Within.inside(ctx.player())) {
				step(ctx.player(), Footing.byOrdinal(payload.footing()));
			}
		});
	}

	// ---- the stance ---------------------------------------------------------------------------------------------------

	/** Whether {@code player} fights in the Footings stance. Either side. */
	public static boolean uses(Player player) {
		return player.getAttachedOrElse(STANCE, false);
	}

	/** Puts {@code player} in the Footings stance, or takes them out of it; either way they stand in {@link #START}. */
	public static void setUses(ServerPlayer player, boolean on) {
		if (on) {
			player.setAttached(STANCE, true);
		} else {
			player.removeAttached(STANCE);
		}
		player.removeAttached(CURRENT);
	}

	// ---- the moves of each footing ------------------------------------------------------------------------------------

	/**
	 * {@code player}'s moves for {@code footing} in the string kept as {@code kind}, in order, at most {@link #MAX_MOVES}
	 * (empty where none are set: the engine then throws the normal string's blows from it). Either side.
	 */
	public static List<Integer> moves(Player player, String kind, Footing footing) {
		Map<String, List<Integer>> byFooting = player.getAttachedOrElse(MOVES, Map.of()).get(kind);
		List<Integer> moves = byFooting == null ? null : byFooting.get(footing.id);
		return moves == null ? List.of() : List.copyOf(moves);
	}

	/** {@code player}'s moves for every footing in the string kept as {@code kind} (an empty list where none are set). Either side. */
	public static Map<Footing, List<Integer>> allMoves(Player player, String kind) {
		Map<Footing, List<Integer>> out = new java.util.EnumMap<>(Footing.class);
		for (Footing footing : Footing.values()) {
			out.put(footing, moves(player, kind, footing));
		}
		return out;
	}

	/**
	 * Sets {@code player}'s moves for {@code footing} in the string kept as {@code kind}: the first {@link #MAX_MOVES} of
	 * {@code moves} that {@code player} may pick there ({@link StringPicks#mayPick}); the rest are left out. An empty list
	 * clears the footing. Returns the moves kept.
	 */
	public static List<Integer> setMoves(ServerPlayer player, String kind, Footing footing, List<Integer> moves) {
		List<Integer> kept = new ArrayList<>();
		for (int move : moves) {
			if (kept.size() >= MAX_MOVES) {
				break;
			}
			if (move != StringPicks.DEFAULT && StringPicks.mayPick(player, kind, move)) {
				kept.add(move);
			}
		}
		Map<String, Map<String, List<Integer>>> all = new HashMap<>(player.getAttachedOrElse(MOVES, Map.of()));
		Map<String, List<Integer>> byFooting = new HashMap<>(all.getOrDefault(kind, Map.of()));
		if (kept.isEmpty()) {
			byFooting.remove(footing.id);
		} else {
			byFooting.put(footing.id, List.copyOf(kept));
		}
		if (byFooting.isEmpty()) {
			all.remove(kind);
		} else {
			all.put(kind, Map.copyOf(byFooting));
		}
		player.setAttached(MOVES, Map.copyOf(all));
		return List.copyOf(kept);
	}

	// ---- the footing stood in -----------------------------------------------------------------------------------------

	/** The footing {@code player} stands in. Either side (every client sees it). */
	public static Footing current(Player player) {
		return Footing.byOrdinal(player.getAttachedOrElse(CURRENT, START.ordinal()));
	}

	/**
	 * A short step to {@code footing} without a blow. Not while a blow of the string is under way, nor during another
	 * step; the string's next blow waits until the step is done ({@link #STEP_TICKS}). Returns whether {@code player}
	 * stepped.
	 */
	public static boolean step(ServerPlayer player, Footing footing) {
		if (footing == current(player) || !player.isAlive() || StringEngine.busy(player)) {
			return false;
		}
		set(player, footing);
		StringEngine.stepped(player, STEP_TICKS);
		return true;
	}

	/** Puts {@code player} in {@code footing} (the engine, as a blow ends; a reset puts them back in {@link #START}). */
	static void set(ServerPlayer player, Footing footing) {
		if (footing == START) {
			player.removeAttached(CURRENT);
		} else {
			player.setAttached(CURRENT, footing.ordinal());
		}
	}

	/** The stance as the Within's editor sees it: footings as numbers in {@link Footing}'s order (FootingsLink's own). */
	private static final class Link implements FootingsLink {
		@Override
		public boolean uses(Player player) {
			return Footings.uses(player);
		}

		@Override
		public List<Integer> moves(Player player, String kind, int footing) {
			return Footings.moves(player, kind, Footing.byOrdinal(footing));
		}

		@Override
		public int current(Player player) {
			return Footings.current(player).ordinal();
		}

		@Override
		public int maxMoves() {
			return MAX_MOVES;
		}

		@Override
		public void setUses(ServerPlayer player, boolean on) {
			Footings.setUses(player, on);
		}

		@Override
		public void setMoves(ServerPlayer player, String kind, int footing, List<Integer> moves) {
			Footings.setMoves(player, kind, Footing.byOrdinal(footing), moves);
		}

		@Override
		public boolean step(ServerPlayer player, int footing) {
			return Footings.step(player, Footing.byOrdinal(footing));
		}
	}
}
