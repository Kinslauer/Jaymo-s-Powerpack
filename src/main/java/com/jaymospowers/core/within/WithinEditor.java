package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.moves.MoveData;
import com.jaymospowers.combat.strings.AbilityPlaces;
import com.jaymospowers.combat.strings.AbilityStarts;
import com.jaymospowers.combat.tail.TailMove;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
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
 * set here too.</li>
 * <li><b>Shadowboxing</b> ({@link #SHADOWBOX}; Andy, 2026-12-16: "within shadowboxing should spawn an opponent to fight
 * instead of throwing your combo"): an opponent stands up in the realm to fight you, as the three pickers beside the
 * button are set for this string ({@link #FOE}: who, how it fights, how hard): {@link WithinFoes}. Opening the editor
 * again sends your opponents away.</li>
 * </ul>
 * Everything an {@link Edit} asks is refused outside the Within. What's kept is in the pack's namespace, so Reincarnate
 * wipes it with the rest of the character; an ordinary death keeps it.
 */
public final class WithinEditor {
	/** What an {@link Edit} asks. */
	public static final int SIDE = 0, STANCE = 1, EXECUTION = 2, SHADOWBOX = 3,
		/** A picker beside Shadowbox ({@link WithinFoes#PICKS}): place 0 who (by place on the list sent), 1 how it fights, 2 how hard. */
		FOE = 4,
		/** Open the editor on another string (the editor's own switch, Andy's picks 2026-12-15: no walk back to the rack). */
		SWITCH = 8;
	/** A blow's version ({@link #SIDES}): as its clip was made (the right foot leads), or mirrored (the left). */
	public static final int RIGHT = 0, LEFT = 1;
	/**
	 * {@link #EXECUTION}: its place is the way the foe is ({@link ExecutionPicks#WHATS}, by place), its value what's asked
	 * ({@link ExecutionPicks#USUAL}, {@link ExecutionPicks#ANY} or {@link ExecutionPicks#THESE}), its list the finishers
	 * picked (by {@code Finishers.Kind} number).
	 */
	/** {@link #SHADOWBOX}'s place: from the String page. */
	public static final int LOOP = 0;
	/** The most numbers an {@link Edit}'s list carries. */
	public static final int LIST_MOST = 16;
	/** A footing a move's data doesn't know. */
	public static final String UNKNOWN = "";

	/** Each player's versions of each string's blows, by string kind: {@link #LEFT} or {@link #RIGHT} at each place. Saved; the owner's client sees it. */
	public static final AttachmentType<Map<String, List<Integer>>> SIDES = AttachmentRegistry.create(JaymosPowers.id("within_sides"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT.listOf())).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, List<Integer>, Map<String, List<Integer>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Server to the one at the rack: open the editor on the string kept as {@code kind} (empty: none to set; the stance
	 * ability and the rest are still there). {@code footings}: the footing change ({@link MoveData.Move#footing}) of each of
	 * the string's moves the move data knows, by pick. {@code foes}: who an opponent can be ({@link WithinFoes#roster}: the
	 * grey figure first, "", then each kind seen fighting), and {@code armed}, beside each, whether it holds weapons.
	 */
	public record Open(String kind, Map<Integer, String> footings, List<String> foes, List<Boolean> armed, List<AbilityRow> abilities,
		List<ExecutionRow> executions) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosPowers.id("within_editor_open"));
		public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Open::kind,
			ByteBufCodecs.<ByteBuf, Integer, String, Map<Integer, String>>map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.STRING_UTF8),
			Open::footings, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Open::foes, ByteBufCodecs.BOOL.apply(ByteBufCodecs.list()), Open::armed,
			AbilityRow.CODEC.apply(ByteBufCodecs.list()), Open::abilities, ExecutionRow.CODEC.apply(ByteBufCodecs.list()), Open::executions, Open::new);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/**
	 * One execution the Executions page offers for the string's weapon: the way the foe is ({@code what}, by place in
	 * {@link ExecutionPicks#WHATS}), the finisher ({@code Finishers.Kind} number), the Kingdoms perk it still needs
	 * ({@link ExecutionPicks.Option#lock}, "" for none), and whether it's what plays with nothing picked.
	 */
	public record ExecutionRow(int what, int kind, String lock, boolean usual) {
		public static final StreamCodec<ByteBuf, ExecutionRow> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, ExecutionRow::what,
			ByteBufCodecs.VAR_INT, ExecutionRow::kind, ByteBufCodecs.STRING_UTF8, ExecutionRow::lock, ByteBufCodecs.BOOL, ExecutionRow::usual,
			ExecutionRow::new);
	}

	/**
	 * One of {@code player}'s abilities, or a whole string's move, the editor lists for a string's places:
	 * its pick ({@link AbilityPlaces#pick}), its name, and the lang key of how to unlock it ("" when it can go in now).
	 */
	public record AbilityRow(int pick, String name, String lock) {
		public static final StreamCodec<ByteBuf, AbilityRow> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, AbilityRow::pick,
			ByteBufCodecs.STRING_UTF8, AbilityRow::name, ByteBufCodecs.STRING_UTF8, AbilityRow::lock, AbilityRow::new);
	}

	/**
	 * Client to server, from the editor: {@code what} ({@link #SIDE}, {@link #STANCE}, ...) for the string kept as
	 * {@code kind}, at {@code place}, set to {@code value}; {@code list} for an edit that needs more than one number.
	 */
	public record Edit(int what, String kind, int place, int value, List<Integer> list) implements CustomPacketPayload {
		public static final Type<Edit> TYPE = new Type<>(JaymosPowers.id("within_editor_edit"));
		public static final StreamCodec<ByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Edit::what,
			ByteBufCodecs.STRING_UTF8, Edit::kind, ByteBufCodecs.VAR_INT, Edit::place, ByteBufCodecs.VAR_INT, Edit::value,
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(LIST_MOST)), Edit::list, Edit::new);

		@Override
		public Type<Edit> type() {
			return TYPE;
		}
	}

	private WithinEditor() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, Edit.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (payload, ctx) -> edit(ctx.player(), payload));
	}

	// ---- opening it -----------------------------------------------------------------------------------------------------

	/** Opens the editor for {@code player} on the string kept as {@code kind} (empty: none); their opponents fade. */
	public static void open(ServerPlayer player, String kind) {
		if (!ServerPlayNetworking.canSend(player, Open.TYPE)) {
			return;
		}
		WithinFoes.dismiss(player);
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
		List<String> foes = WithinFoes.roster(player);
		List<Boolean> armed = new ArrayList<>(foes.size());
		for (String who : foes) {
			armed.add(WithinFoes.armed(who));
		}
		ServerPlayNetworking.send(player, new Open(kind, footings, foes, armed, abilities(player, kind), executions(player, kind)));
	}

	/** Every execution the Executions page offers for the string kept as {@code kind}, by way, with locks and the usual marked. */
	static List<ExecutionRow> executions(ServerPlayer player, String kind) {
		ItemStack sample = executionSample(player, kind);
		List<ExecutionRow> out = new ArrayList<>();
		for (int i = 0; i < ExecutionPicks.WHATS.size(); i++) {
			String what = ExecutionPicks.WHATS.get(i);
			List<Finishers.Kind> usual = ExecutionPicks.usual(player, what, sample);
			for (ExecutionPicks.Option option : ExecutionPicks.options(player, what, sample)) {
				out.add(new ExecutionRow(i, option.kind().ordinal(), option.lock(), usual.contains(option.kind())));
			}
		}
		return out;
	}

	/** The abilities and whole strings' moves {@code player} has to put in the string kept as {@code kind} (s4: locked ones too). */
	static List<AbilityRow> abilities(ServerPlayer player, String kind) {
		List<AbilityRow> out = new ArrayList<>();
		if (kind.isEmpty() || !StringPicks.keeps(player, kind)) {
			return out;
		}
		for (AbilityStarts.Entry entry : AbilityStarts.owned(player)) {
			if (!entry.placeable()) {
				continue;
			}
			MoveData.Move move = entry.move();
			AbilityStarts.Lock lock = AbilityStarts.lock(player, entry);
			out.add(new AbilityRow(AbilityPlaces.pick(entry.group, entry.id), move != null ? move.name() : entry.id,
				lock == null ? "" : "screen.jaymospowers.within.ability.locked." + lock.name().toLowerCase(java.util.Locale.ROOT)));
		}
		out.sort(java.util.Comparator.comparing(AbilityRow::name));
		return out;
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
				if (!edit.kind().isEmpty() && !mayView(player, edit.kind()) || edit.place() < 0 || edit.place() >= ExecutionPicks.WHATS.size()) {
					return;
				}
				List<Finishers.Kind> kinds = new ArrayList<>();
				for (int number : edit.list()) {
					kinds.add(Finishers.Kind.of(number));
				}
				ExecutionPicks.set(player, ExecutionPicks.WHATS.get(edit.place()), executionSample(player, edit.kind()), edit.value(), kinds);
			}
			case SHADOWBOX -> {
				if (mayEdit(player, edit.kind())) {
					WithinFoes.call(player, edit.kind());
				}
			}
			case FOE -> {
				if (mayEdit(player, edit.kind())) {
					WithinFoes.set(player, edit.kind(), edit.place(), edit.value());
				}
			}
			case SWITCH -> {
				if (mayView(player, edit.kind())) {
					open(player, edit.kind());
				}
			}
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

	// ---- the clips --------------------------------------------------------------------------------------------------

	/**
	 * The clip of {@code pick} in the string kept as {@code kind}: a weapon's attack, a tail move's; for a
	 * place left on default ({@code place} a key's, W 0 to S 3, or {@link StringPicks#FINISHER}; -1 for none), what the
	 * default string throws there: the swing of the key's shape ({@code combat.strings.Steer}), its last attack for the
	 * finisher. Null where there's no clip to play.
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
			if (place != StringPicks.FINISHER) {
				// (a key's place left on default throws the swing of its shape, combat.strings.Steer)
				com.jaymospowers.combat.strings.Steer.Shaped shaped = BetterCombatClash.steered(sample, place);
				if (shaped != null) {
					return shaped.animation().isEmpty() ? null : shaped.animation();
				}
			}
			index = place == StringPicks.FINISHER ? own - 1 : place % Math.max(1, own - 1);
		}
		String animation = attacks.get(index);
		return animation.isEmpty() ? null : animation;
	}
}
