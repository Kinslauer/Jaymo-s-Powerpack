package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.moves.MoveData;
import com.jaymospowers.combat.tail.TailMove;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The string editor of the Within (Andy's picks for the editor, 2026-12-14): strings are set only in the Within, at the
 * weapon rack of a realm ({@link WithinRack}), and nowhere else (the character menu's Strings and Styles tab only shows
 * them; {@link StringPicks} takes a pick only from someone inside). This is its server side; the screen is the client's
 * {@code client.combat.WithinEditorScreen}.
 * <ul>
 * <li><b>Opening it</b>: the rack sends {@link Open} with the string chosen at its peg and what the client can't read
 * itself: the footing each of its moves leaves you in (the move data is the server's, {@link MoveData}).</li>
 * <li><b>The string's blows</b> go through {@link StringPicks}'s own payload, as before. Beside each blow its
 * <b>version</b> is kept here ({@link #SIDES}): the move thrown as its clip was made, leading with the right foot, or the
 * left version, the clip mirrored. A link from one blow to the next is clean when the foot the first ends leading with is
 * the one the next starts from (the editor marks each link).</li>
 * <li><b>The stance ability</b> ({@link StanceAbility#set}) and <b>the execution picks</b> ({@link ExecutionPicks}) are
 * set here too, and <b>the Footings stance</b> through {@link FootingsLink}, once the string engine connects it.</li>
 * <li><b>Shadowboxing</b> ({@link #SHADOWBOX}): your string played in the realm, blow by blow, each swing at nothing
 * ({@link BetterCombatClash#shadow}), seen by whoever is in the realm with you.</li>
 * </ul>
 * Everything an {@link Edit} asks is refused outside the Within. What's kept is in the pack's namespace, so Reincarnate
 * wipes it with the rest of the character; an ordinary death keeps it.
 */
public final class WithinEditor {
	/** What an {@link Edit} asks. */
	public static final int SIDE = 0, STANCE = 1, EXECUTION = 2, SHADOWBOX = 3, STOP = 4, FOOT_USE = 5, FOOT_MOVES = 6, FOOT_STEP = 7,
		/** Open the editor on another string (the editor's own switch, Andy's picks 2026-12-15: no walk back to the rack). */
		SWITCH = 8;
	/** A blow's version ({@link #SIDES}): as its clip was made (the right foot leads), or mirrored (the left). */
	public static final int RIGHT = 0, LEFT = 1;
	/** {@link #EXECUTION}'s place: a broken guard's standing finisher, or the Killing Cleave's kill. */
	public static final int BROKEN = 0, CLEAVE = 1;
	/** {@link #SHADOWBOX}'s place: the string as it loops, or the Footings stance's path. */
	public static final int LOOP = 0, FOOTINGS = 1;
	/** A footing a move's data doesn't know. */
	public static final String UNKNOWN = "";

	/** Shadowboxing: ticks from one blow's start to the next's, the peak of each, how many times round the string, and the most blows of a Footings path. */
	static final int SHADOW_EVERY = 16, SHADOW_IMPACT = 7, SHADOW_LOOPS = 2, SHADOW_PATH = 8;

	/** Each player's versions of each string's blows, by string kind: {@link #LEFT} or {@link #RIGHT} at each place. Saved; the owner's client sees it. */
	public static final AttachmentType<Map<String, List<Integer>>> SIDES = AttachmentRegistry.create(JaymosPowers.id("within_sides"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf())).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Server to the one at the rack: open the editor on the string kept as {@code kind} (empty: none to set; the stance
	 * ability and the rest are still there). {@code footings}: the footing change ({@link MoveData.Move#footing}) of each of
	 * the string's moves the move data knows, by pick.
	 */
	public record Open(String kind, Map<Integer, String> footings) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosPowers.id("within_editor_open"));
		public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Open::kind,
			ByteBufCodecs.<ByteBuf, Integer, String, Map<Integer, String>>map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.STRING_UTF8),
			Open::footings, Open::new);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server, from the editor: {@code what} ({@link #SIDE}, {@link #STANCE}, ...) for the string kept as
	 * {@code kind}, at {@code place}, set to {@code value}; {@code list} for a footing's moves.
	 */
	public record Edit(int what, String kind, int place, int value, List<Integer> list) implements CustomPacketPayload {
		public static final Type<Edit> TYPE = new Type<>(JaymosPowers.id("within_editor_edit"));
		public static final StreamCodec<ByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Edit::what,
			ByteBufCodecs.STRING_UTF8, Edit::kind, ByteBufCodecs.VAR_INT, Edit::place, ByteBufCodecs.VAR_INT, Edit::value,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(FootingsLink.MOST)), Edit::list, Edit::new);

		@Override
		public Type<Edit> type() {
			return TYPE;
		}
	}

	/** One swing of a shadowboxing: its clip, mirrored or not. */
	record Swing(String animation, boolean mirrored) {
	}

	/** A shadowboxing under way: its swings, the next one's place, and when it's due (game time). */
	private static final class Shadow {
		final List<Swing> swings;
		int at;
		long next;

		Shadow(List<Swing> swings, long next) {
			this.swings = swings;
			this.next = next;
		}
	}

	private static final Map<UUID, Shadow> SHADOWS = new HashMap<>();

	private WithinEditor() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, Edit.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (payload, ctx) -> edit(ctx.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(WithinEditor::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SHADOWS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SHADOWS.clear());
	}

	// ---- opening it -----------------------------------------------------------------------------------------------------

	/** Opens the editor for {@code player} on the string kept as {@code kind} (empty: none). */
	public static void open(ServerPlayer player, String kind) {
		if (!ServerPlayNetworking.canSend(player, Open.TYPE)) {
			return;
		}
		Map<Integer, String> footings = new HashMap<>();
		if (!kind.isEmpty() && !kind.startsWith("#")) {
			ItemStack sample = WithinRack.sample(player, kind);
			int count = BetterCombatClash.attacks(sample).size();
			for (int i = 0; i < count; i++) {
				MoveData.Move move = BetterCombatClash.move(sample, i);
				if (move != null) {
					footings.put(i, move.footing());
				}
			}
		}
		ServerPlayNetworking.send(player, new Open(kind, footings));
	}

	// ---- what's kept ----------------------------------------------------------------------------------------------------

	/** {@code player}'s versions of the blows of the string kept as {@code kind}, {@link StringPicks#BLOWS} long. Either side. */
	public static List<Integer> sides(Player player, String kind) {
		List<Integer> saved = player.getAttachedOrElse(SIDES, Map.of()).get(kind);
		List<Integer> out = new ArrayList<>(StringPicks.BLOWS);
		for (int i = 0; i < StringPicks.BLOWS; i++) {
			out.add(saved != null && i < saved.size() && saved.get(i) == LEFT ? LEFT : RIGHT);
		}
		return out;
	}

	/** Whether {@code change}, a move's footing change, puts the other foot in front. */
	public static boolean switches(String change) {
		return "switch".equals(change) || "both".equals(change);
	}

	/** Whether {@code player} may set the string kept as {@code kind}: one the rack would hang for them. */
	static boolean mayEdit(Player player, String kind) {
		return !kind.isEmpty() && (WithinRack.kinds(player).contains(kind) || WithinRack.handKinds(player).contains(kind));
	}

	/**
	 * Whether {@code player} may open the string kept as {@code kind} in the editor: one they may set ({@link #mayEdit}), or
	 * an unlearnt boxing style's, to look at ({@link WithinRack#viewHands}).
	 */
	public static boolean mayView(Player player, String kind) {
		return mayEdit(player, kind) || WithinRack.viewHands(player).contains(kind);
	}

	/** An item of the kind whose executions the string kept as {@code kind} makes: bare hands (empty) for a bare-handed string. */
	public static ItemStack executionSample(Player player, String kind) {
		return kind.isEmpty() || kind.startsWith("#") ? ItemStack.EMPTY : WithinRack.sample(player, kind);
	}

	// ---- the edits ------------------------------------------------------------------------------------------------------

	private static void edit(ServerPlayer player, Edit edit) {
		if (!Within.inside(player)) {
			return;
		}
		switch (edit.what()) {
			case SIDE -> {
				if (mayEdit(player, edit.kind()) && edit.place() >= 0 && edit.place() < StringPicks.BLOWS) {
					setSide(player, edit.kind(), edit.place(), edit.value() == LEFT ? LEFT : RIGHT);
				}
			}
			case STANCE -> {
				StanceAbility.Ability[] all = StanceAbility.Ability.values();
				StanceAbility.set(player, edit.value() >= 0 && edit.value() < all.length ? all[edit.value()] : null);
			}
			case EXECUTION -> {
				// (a bare-handed string's executions are bare hands', whichever style is open, learnt or not)
				if (!edit.kind().isEmpty() && !mayView(player, edit.kind())) {
					return;
				}
				Finishers.Kind[] all = Finishers.Kind.values();
				Finishers.Kind kind = edit.value() >= 0 && edit.value() < all.length ? all[edit.value()] : null;
				ExecutionPicks.set(player, edit.place() == CLEAVE ? ExecutionPicks.CLEAVE : ExecutionPicks.BROKEN, executionSample(player, edit.kind()), kind);
			}
			case SHADOWBOX -> {
				if (mayEdit(player, edit.kind())) {
					shadowbox(player, edit.kind(), edit.place() == FOOTINGS);
				}
			}
			case STOP -> SHADOWS.remove(player.getUUID());
			case SWITCH -> {
				if (mayView(player, edit.kind())) {
					open(player, edit.kind());
				}
			}
			case FOOT_USE, FOOT_MOVES, FOOT_STEP -> footings(player, edit);
			default -> {
			}
		}
	}

	private static void setSide(ServerPlayer player, String kind, int place, int side) {
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(SIDES, Map.of()));
		List<Integer> mine = sides(player, kind);
		mine.set(place, side);
		if (mine.stream().allMatch(s -> s == RIGHT)) {
			all.remove(kind);
		} else {
			all.put(kind, List.copyOf(mine));
		}
		if (all.isEmpty()) {
			player.removeAttached(SIDES);
		} else {
			player.setAttached(SIDES, Map.copyOf(all));
		}
	}

	/** The Footings stance's edits, handed to the engine's side ({@link FootingsLink}); nothing until it's connected. */
	private static void footings(ServerPlayer player, Edit edit) {
		FootingsLink link = FootingsLink.get();
		if (link == null) {
			return;
		}
		switch (edit.what()) {
			case FOOT_USE -> link.setUses(player, edit.value() != 0);
			case FOOT_MOVES -> {
				if (mayEdit(player, edit.kind()) && edit.place() >= 0 && edit.place() < FootingsLink.COUNT) {
					link.setMoves(player, edit.kind(), edit.place(), edit.list());
				}
			}
			case FOOT_STEP -> {
				if (edit.value() >= 0 && edit.value() < FootingsLink.COUNT) {
					link.step(player, edit.value());
				}
			}
			default -> {
			}
		}
	}

	// ---- shadowboxing ---------------------------------------------------------------------------------------------------

	/**
	 * Plays {@code player}'s string kept as {@code kind}: its four blows twice round ({@link #SHADOW_LOOPS}), each in the
	 * version set for it; or, {@code path}, the Footings stance's path from the footing a fighter starts in, each footing's
	 * moves in turn, mirrored where the left foot leads, until a footing with no moves or {@link #SHADOW_PATH} blows.
	 * Moves with no clip to play (a boxing style's punches, a Z Fighter's moves) are left out.
	 */
	static void shadowbox(ServerPlayer player, String kind, boolean path) {
		List<Swing> swings = new ArrayList<>();
		if (path) {
			FootingsLink link = FootingsLink.get();
			if (link != null) {
				int footing = FootingsLink.START;
				int[] next = new int[FootingsLink.COUNT];
				for (int blow = 0; blow < SHADOW_PATH; blow++) {
					List<Integer> moves = link.moves(player, kind, footing);
					if (moves.isEmpty()) {
						break;
					}
					int pick = moves.get(next[footing]++ % moves.size());
					String animation = animation(player, kind, pick, -1);
					if (animation != null) {
						swings.add(new Swing(animation, FootingsLink.leftLead(footing)));
					}
					footing = FootingsLink.after(footing, footing(player, kind, pick));
				}
			}
		} else {
			List<Integer> picks = StringPicks.picks(player, kind);
			List<Integer> sides = sides(player, kind);
			for (int loop = 0; loop < SHADOW_LOOPS; loop++) {
				for (int place = 0; place < StringPicks.BLOWS; place++) {
					String animation = animation(player, kind, picks.get(place), place);
					if (animation != null) {
						swings.add(new Swing(animation, sides.get(place) == LEFT));
					}
				}
			}
		}
		if (swings.isEmpty()) {
			SHADOWS.remove(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.shadow_none").withStyle(ChatFormatting.GRAY));
			return;
		}
		SHADOWS.put(player.getUUID(), new Shadow(swings, player.level().getGameTime()));
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.shadow").withStyle(ChatFormatting.AQUA));
	}

	/**
	 * The clip of {@code pick} in the string kept as {@code kind}: a weapon's attack, a tail move's; for a
	 * place left on default ({@code place} 0 to 3; -1 for none), the weapon's own attack the default string throws there,
	 * near enough (its first attacks in turn, its last for the finisher). Null where there's no clip to play.
	 */
	static @Nullable String animation(ServerPlayer player, String kind, int pick, int place) {
		TailMove tail = TailMove.ofPick(pick);
		if (tail != null) {
			return tail.clip == null ? null : JaymosPowers.MOD_ID + ":" + tail.clip;
		}
		if (kind.startsWith("#")) {
			return null;
		}
		ItemStack sample = WithinRack.sample(player, kind);
		List<String> attacks = BetterCombatClash.attacks(sample);
		int own = BetterCombatClash.own(sample);
		int index = pick;
		if (index < 0 || index >= attacks.size()) {
			if (place < 0 || own <= 0) {
				return null;
			}
			index = place == StringPicks.FINISHER ? own - 1 : place % Math.max(1, own - 1);
		}
		String animation = attacks.get(index);
		return animation.isEmpty() ? null : animation;
	}

	/** The footing change of {@code pick} in the string kept as {@code kind}, from the move data ({@link #UNKNOWN} where it has none). */
	static String footing(ServerPlayer player, String kind, int pick) {
		if (pick < 0 || kind.startsWith("#")) {
			return UNKNOWN;
		}
		MoveData.Move move = BetterCombatClash.move(WithinRack.sample(player, kind), pick);
		return move == null ? UNKNOWN : move.footing();
	}

	private static void tick(MinecraftServer server) {
		if (SHADOWS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Shadow>> it = SHADOWS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Shadow> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Shadow shadow = e.getValue();
			if (player == null || !player.isAlive() || !Within.inside(player) || shadow.at >= shadow.swings.size()) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			if (now < shadow.next) {
				continue;
			}
			Swing swing = shadow.swings.get(shadow.at++);
			if (!BetterCombatClash.shadow(player, swing.animation(), swing.mirrored(), SHADOW_IMPACT)) {
				it.remove();
				continue;
			}
			player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.25F, 1.3F);
			shadow.next = now + SHADOW_EVERY;
		}
	}
}
