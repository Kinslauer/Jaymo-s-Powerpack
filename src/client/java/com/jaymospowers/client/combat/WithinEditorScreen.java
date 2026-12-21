package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.combat.SeenFighting;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.strings.AbilityPlaces;
import com.jaymospowers.combat.tail.TailMove;
import com.jaymospowers.combat.tail.TailMoves;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.within.Within;
import com.jaymospowers.core.within.WithinEditor;
import com.jaymospowers.core.within.WithinFoes;
import com.jaymospowers.core.within.WithinRack;
import com.jaymospowers.power.zfighter.ZFighterCombo;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The Within's string editor (Andy's picks for the editor, 2026-12-14), opened at a realm's weapon rack
 * ({@code core.within.WithinRack}, {@link WithinEditor#open}) and only there. Its pages, along the top:
 * <ul>
 * <li><b>String</b>: the string's four blows laid out like a compass round your own figure: the first at the top, then
 * round to the right, the bottom and the left, back to the first, faint grey arrows going round between them to show the
 * string loops. Click a blow to pick it, then a move from the list on the right (only moves you've learnt, by name) to
 * put it there; right click a blow to put it back to default. Each blow has a <b>version</b>, right or left (the clip as
 * made, or mirrored), set on its button. The arrow from each blow to the next turns red where the link isn't
 * <b>clean</b>: the foot the blow ends leading with (its footing change in the move data) isn't the one the next starts
 * from. Each blow's box is a small figure of you holding the blow at its hit, swinging it while the mouse is on the box;
 * the figure in the middle throws the whole string over and over, the box and arrow of the blow it's on lit gold, and with
 * the move under the mouse in the list dropped into the blow picked (Andy's picks, 2026-12-15). Names, footing changes
 * and links are in the boxes' hover boxes (T pins them), the help behind a "?".</li>
 * <li><b>Stance</b>: your one stance ability ({@link StanceAbility}).</li>
 * <li><b>Executions</b>: for this weapon's kind, a pick for each way a foe can be found (guard broken, downed, from
 * behind, from above, the Killing Cleave: {@link ExecutionPicks}), one, a mix or Random, each acted out by two stands
 * (Andy's picks, 2026-12-17, where the Footings page was).</li>
 * </ul>
 * Arrows beside the title step to the next string on the rack (bare hands and each weapon), the server opening it afresh
 * ({@link WithinEditor#SWITCH}; Andy's picks, 2026-12-15), and the wraps open even with no bare-handed way of fighting
 * learnt: a boxing style not learnt yet shows its punches and default string, only to look at, until it's learnt.
 * Shadowbox calls an opponent up in the realm to fight you ({@link WithinEditor#SHADOWBOX}, {@link WithinFoes}; Andy,
 * 2026-12-16); the three small pickers beside it set, for this
 * string, who it is, how it fights and how hard (left click the next, right click the one before). The server keeps every
 * pick and refuses them outside the Within; this shows them as it last said, and closes if you leave.
 */
public final class WithinEditorScreen extends Screen {
	static final int W = 412, H = 300, PAD = 6, TOP = 24, TAB_H = 14, BODY = TOP + TAB_H + 4;
	/** The compass's side (left) and the moves list (right). */
	static final int COMPASS_W = 250, LIST_ROW = 13;
	/** A blow's box on the compass, the version button inside it, and the strip along its top the button sits in. */
	static final int SLOT_W = 64, SLOT_H = 66, SIDE_W = 34, SLOT_HEAD = 13;
	/** The figures' sizes: the middle one's, a blow's. */
	static final int FIGURE = 30, SLOT_FIGURE = 22;
	/** The middle figure's box. */
	static final int MIDDLE_W = 60;
	/** The middle figure's breath after the string's last blow before it starts again, and its wait at a blow with no clip (ticks). */
	static final int BREATH = 20, NO_CLIP = 10;
	/** The figures' ids among {@link WithinFigures}: the middle, a blow's ({@code + place}). */
	static final int MIDDLE = 0, SLOT_FIGURES = 1;
	/** The Executions page's stands: the middle pair (the one finishing, then the one finished), and each choice's pair from here on. */
	static final int EXEC_MIDDLE = 40, EXEC_CELLS = 50;
	/** The Executions page: the ways' column, the middle box's height, a choice's box and the figures' sizes (pixels a block). */
	static final int WAY_W = 104, WAY_H = 18, SHOW_H = 100, CELL_H = 62, SHOW_SIZE = 28, CELL_SIZE = 14;
	/** The middle stands' breath between one execution and the next (ticks). */
	static final int SHOW_BREATH = 12;

	enum Page { STRING, STANCE, EXECUTIONS }

	/** A move not unlocked yet, greyed in the list. */
	private static final int LOCKED_INK = 0xFF55555F;

	/**
	 * One move that can go in the string: its pick, its name, its clip (null: none to play), and how to unlock it (null:
	 * it can go in now; an ability not unlocked yet shows greyed, not to be picked).
	 */
	record Option(int pick, Component name, @Nullable String clip, @Nullable Component lock) {
		Option(int pick, Component name, @Nullable String clip) {
			this(pick, name, clip, null);
		}
	}

	/** One blow the middle figure throws: its clip (null: none to play) and whether it's mirrored. */
	record Blow(@Nullable String clip, boolean mirrored) {
	}

	/** A button drawn and clicked this frame: where, and what a left (or right) click does. */
	private record Hit(int x, int y, int w, int h, Runnable left, @Nullable Runnable right) {
	}

	/** Opens on the server's word ({@link WithinEditor.Open}). */
	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WithinEditor.Open.TYPE,
			(payload, context) -> context.client().gui.setScreen(new WithinEditorScreen(payload.kind(), payload.footings(), payload.foes(), payload.armed(),
				payload.abilities(), payload.executions())));
	}

	private static Page page = Page.STRING;
	private String kind;
	private final Map<Integer, String> footings;
	/** Who an opponent can be (the grey figure first, ""), and whether each holds weapons, as the server sent them. */
	private final List<String> foes;
	private final List<Boolean> armed;
	/** The abilities and whole strings' moves the string can take, as the server sent them (locked ones too). */
	private final List<WithinEditor.AbilityRow> abilities;
	/** Every execution the Executions page offers for this weapon, by way, as the server sent them (locked ones too). */
	private final List<WithinEditor.ExecutionRow> executions;
	/** The way the foe is that the Executions page shows ({@link ExecutionPicks#WHATS}, by place). */
	private static int way = 1;
	/** The executions the middle stands act out on the Executions page, the one they're on (-1: a breath), and ticks till the next. */
	private List<Finishers.Kind> showing = List.of();
	private int showAt = -1, showIn = 1;
	private final List<Hit> hits = new ArrayList<>();
	/** The blow picked on the compass (0 to 3). */
	private int slot;
	private int scroll;
	/** The moving figures (made with the first frame). */
	private @Nullable WithinFigures figures;
	/** The blows the middle figure throws, the one it's on (-1: its breath before the first), and ticks till the next. */
	private List<Blow> string = List.of();
	private int playing = -1, playIn = 1;
	/** The move under the mouse in the list: last frame's (tried in the blow picked), and this frame's. */
	private @Nullable Option trying, tryingNext;
	/** Whether this string is only to look at this frame: a boxing style not learnt yet. */
	private boolean locked;

	WithinEditorScreen(String kind, Map<Integer, String> footings, List<String> foes, List<Boolean> armed, List<WithinEditor.AbilityRow> abilities,
		List<WithinEditor.ExecutionRow> executions) {
		super(Component.translatable("screen.jaymospowers.within.editor"));
		this.kind = kind;
		this.footings = Map.copyOf(footings);
		this.foes = List.copyOf(foes);
		this.abilities = List.copyOf(abilities);
		this.armed = List.copyOf(armed);
		this.executions = List.copyOf(executions);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - H) / 2);
	}

	@Override
	public void tick() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !Within.inside(player)) {
			onClose();
			return;
		}
		if (this.figures != null) {
			this.figures.tick();
			if (--this.playIn <= 0) {
				nextBlow(this.figures);
			}
			if (page == Page.EXECUTIONS && !this.figures.get(EXEC_MIDDLE).executing() && --this.showIn <= 0) {
				nextExecution(this.figures);
			}
		}
	}

	@Override
	public void removed() {
		this.figures = null;
		super.removed();
	}

	private WithinFigures figures(LocalPlayer player) {
		if (this.figures == null) {
			this.figures = new WithinFigures(player);
		}
		return this.figures;
	}

	// ---- the string's kind and its moves ----------------------------------------------------------------------------------

	private boolean weapon() {
		return !this.kind.isEmpty() && !this.kind.startsWith("#");
	}

	private ItemStack sample(LocalPlayer player) {
		return weapon() ? WithinRack.sample(player, this.kind) : ItemStack.EMPTY;
	}

	/** The string's name: the weapon's, or the bare hands' kind. */
	private Component kindName(LocalPlayer player) {
		if (this.kind.isEmpty()) {
			return Component.translatable("screen.jaymospowers.within.no_string");
		}
		if (this.kind.equals(StringPicks.ZFIGHTER)) {
			return Component.translatable("screen.jaymospowers.strings.zfighter");
		}
		if (this.kind.equals(StringPicks.TAIL)) {
			return Component.translatable("screen.jaymospowers.strings.tail");
		}
		Boxing.Style style = style();
		if (style != null) {
			return Component.translatable("screen.jaymospowers.strings.fists", Component.translatable("boxing.jaymospowers.style." + style.id));
		}
		ItemStack sample = sample(player);
		return sample.isEmpty() ? Component.literal(this.kind) : sample.getHoverName();
	}

	/**
	 * Whether the string open is a boxing style {@code player} hasn't learnt: shown, not set (Andy's picks, 2026-12-15).
	 * In creative none is ({@code Boxing#known}).
	 */
	private boolean locked(LocalPlayer player) {
		Boxing.Style style = style();
		return style != null && !Boxing.known(player, style);
	}

	private Boxing.@Nullable Style style() {
		return this.kind.startsWith("#fists/") ? Boxing.Style.byId(this.kind.substring(this.kind.indexOf('/') + 1)) : null;
	}

	/**
	 * Every move {@code player} may put in this string, as the server checks them: a weapon's own attacks, and the swings
	 * after them they've learnt ({@link StringPicks#open}).
	 */
	private List<Option> options(LocalPlayer player) {
		List<Option> out = new ArrayList<>();
		if (this.kind.isEmpty()) {
			return out;
		}
		Boxing.Style style = style();
		if (style != null) {
			for (Boxing.Punch punch : Boxing.pickable(player, style)) {
				out.add(new Option(punch.ordinal(), StringsStylesScreen.punchName(punch), null));
			}
		} else if (this.kind.equals(StringPicks.ZFIGHTER)) {
			for (int move : ZFighterCombo.pickableMoves(player)) {
				out.add(new Option(move, Component.translatable("screen.jaymospowers.strings.move." + move), null));
			}
		} else if (weapon()) {
			ItemStack sample = sample(player);
			List<String> attacks = BetterCombatClash.attacks(sample);
			for (int i = 0; i < attacks.size(); i++) {
				if (StringPicks.open(player, sample, i)) {
					out.add(new Option(i, StringsStylesScreen.attackName(attacks.get(i), i), attacks.get(i)));
				}
			}
		}
		for (TailMove move : TailMoves.pickable(player)) {
			out.add(new Option(move.pick(), Component.translatable("screen.jaymospowers.strings.tail_move",
				Component.translatable("tail.jaymospowers.move." + move.key())), move.clip == null ? null : JaymosPowers.MOD_ID + ":" + move.clip));
		}
		// (abilities in strings) your abilities and whole strings' moves, one to a place; the locked ones greyed with how to unlock them
		for (WithinEditor.AbilityRow row : this.abilities) {
			out.add(new Option(row.pick(), Component.translatable("screen.jaymospowers.within.ability", row.name()), null,
				row.lock().isEmpty() ? null : Component.translatable(row.lock())));
		}
		return out;
	}

	private static @Nullable Option find(List<Option> options, int pick) {
		for (Option option : options) {
			if (option.pick() == pick) {
				return option;
			}
		}
		return null;
	}

	/**
	 * The weapon's own attack the default string throws at {@code place}: a key's swing of its shape
	 * ({@code combat.strings.Steer}), its last attack for the finisher (-1: none, or a stock swing it hasn't got).
	 */
	private int defaultAttack(LocalPlayer player, int place) {
		if (!weapon()) {
			return -1;
		}
		int own = BetterCombatClash.own(sample(player));
		if (own <= 0) {
			return -1;
		}
		if (place != StringPicks.FINISHER) {
			com.jaymospowers.combat.strings.Steer.Shaped shaped = BetterCombatClash.steered(sample(player), place);
			if (shaped != null) {
				return shaped.index();
			}
		}
		// (a bow's set, combat.BowSet: its string by place, the jab again on S, the long shot to finish)
		if (com.jaymospowers.combat.BowSet.bowItem(sample(player))) {
			com.jaymospowers.combat.HammerSet.Swing swing = com.jaymospowers.combat.BowSet.STRING.get(Math.clamp(place, 0, StringPicks.FINISHER));
			return com.jaymospowers.combat.BowSet.OWN.indexOf(swing);
		}
		// (a hammer's or axe's set, combat.HammerSet: its string comes first, its finisher the last of it)
		java.util.List<com.jaymospowers.combat.HammerSet.Swing> set = com.jaymospowers.combat.HammerSet.string(sample(player));
		int string = set == null ? own : Math.min(own, set.size());
		return place == StringPicks.FINISHER ? string - 1 : place % Math.max(1, string - 1);
	}

	/** The clip blow {@code place} throws (its pick's, or the default's), or null. */
	private @Nullable String clipAt(LocalPlayer player, List<Option> options, int place) {
		Option option = find(options, StringPicks.picks(player, this.kind).get(place));
		if (option != null) {
			return option.clip();
		}
		if (weapon() && place != StringPicks.FINISHER) {
			// (a key's place left on default: its shape's swing, a stock one the weapon hasn't got among them)
			com.jaymospowers.combat.strings.Steer.Shaped shaped = BetterCombatClash.steered(sample(player), place);
			if (shaped != null) {
				return shaped.animation().isEmpty() ? null : shaped.animation();
			}
		}
		int at = defaultAttack(player, place);
		List<String> attacks = BetterCombatClash.attacks(sample(player));
		return at >= 0 && at < attacks.size() ? attacks.get(at) : null;
	}

	/**
	 * The footing change blow {@code place} makes ({@link WithinEditor#UNKNOWN} where the move data doesn't say), with the
	 * move under the mouse in the list tried in the blow picked.
	 */
	private String changeAt(LocalPlayer player, int place) {
		int pick = place == this.slot && this.trying != null ? this.trying.pick() : StringPicks.picks(player, this.kind).get(place);
		if (pick == StringPicks.DEFAULT) {
			pick = defaultAttack(player, place);
		}
		return changeOf(pick);
	}

	private String changeOf(int pick) {
		return pick < 0 ? WithinEditor.UNKNOWN : this.footings.getOrDefault(pick, WithinEditor.UNKNOWN);
	}

	/**
	 * Whether the link from blow {@code place} to the next with no key held (W, A, D, the finisher, round to W) is clean
	 * (true), broken (false), or not known (null; S, which has no fixed next).
	 */
	private @Nullable Boolean clean(LocalPlayer player, int place) {
		int next = nextInOrder(place);
		String change = changeAt(player, place);
		if (next < 0 || change.equals(WithinEditor.UNKNOWN)) {
			return null;
		}
		List<Integer> sides = WithinEditor.sides(player, this.kind);
		boolean endsLeft = (sides.get(place) == WithinEditor.LEFT) != WithinEditor.switches(change);
		boolean nextLeft = sides.get(next) == WithinEditor.LEFT;
		return endsLeft == nextLeft;
	}

	/** The place the string goes on to from {@code place} with no key held: W, A, D, the finisher, W again; -1 after S. */
	static int nextInOrder(int place) {
		if (place == StringPicks.FINISHER) {
			return 0;
		}
		if (place == StringPicks.IN_ORDER - 1) {
			return StringPicks.FINISHER;
		}
		return place < StringPicks.IN_ORDER - 1 ? place + 1 : -1;
	}

	/** The name of {@code place}'s box: its key (W, A, D, S) or the finisher. */
	static Component placeName(int place) {
		return Component.translatable(switch (place) {
			case 0 -> "screen.jaymospowers.string_pick.key.w";
			case 1 -> "screen.jaymospowers.string_pick.key.a";
			case 2 -> "screen.jaymospowers.string_pick.key.d";
			case 3 -> "screen.jaymospowers.string_pick.key.s";
			default -> "screen.jaymospowers.string_pick.finisher_short";
		});
	}

	/** The hover heading of {@code place}: "W blow", "Finisher (4th hit)" and so on. */
	static Component placeTitle(int place) {
		return place == StringPicks.FINISHER ? Component.translatable("screen.jaymospowers.string_pick.finisher")
			: Component.translatable("screen.jaymospowers.string_pick.key_blow", placeName(place));
	}

	// ---- what the middle figure acts out ------------------------------------------------------------------------------------

	/** The blows the middle figure throws, as they are this frame: a change starts it again from the first. */
	private void playString(List<Blow> blows) {
		if (!blows.equals(this.string)) {
			this.string = List.copyOf(blows);
			this.playing = -1;
			this.playIn = 1;
		}
	}

	/** The middle figure goes on to the next blow, or takes its breath after the last. */
	private void nextBlow(WithinFigures figures) {
		if (this.string.isEmpty() || ++this.playing >= this.string.size()) {
			this.playing = -1;
			this.playIn = BREATH;
			return;
		}
		Blow blow = this.string.get(this.playing);
		this.playIn = figures.get(MIDDLE).once(blow.clip(), blow.mirrored()) ? (int) WithinFigures.LENGTH + WithinFigures.REST : NO_CLIP;
	}

	/** The middle figure, in its box at {@code x, y} ({@code w} by {@code h}). */
	private void middle(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int h, int mouseX, int mouseY) {
		UiStyle.recess(graphics, x, y, w, h);
		WithinFigures.draw(graphics, figures(player).get(MIDDLE), sample(player), x, y, w, h, FIGURE, true, mouseX, mouseY);
	}

	/** A figure in a box, held at its hit or swinging over and over ({@code moving}). */
	private void boxFigure(GuiGraphicsExtractor graphics, LocalPlayer player, int id, Blow blow, boolean moving, int x, int y, int w, int h, int size) {
		WithinFigures.Figure figure = figures(player).get(id);
		if (moving) {
			figure.loop(blow.clip(), blow.mirrored());
		} else {
			figure.still(blow.clip(), blow.mirrored());
		}
		WithinFigures.draw(graphics, figure, sample(player), x, y, w, h, size, false, 0, 0);
	}

	/** A box's gold edge while the middle figure throws its blow. */
	private static void lit(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		graphics.fill(x, y, x + w, y + 1, UiStyle.GOLD);
		graphics.fill(x, y + h - 1, x + w, y + h, UiStyle.GOLD);
		graphics.fill(x, y, x + 1, y + h, UiStyle.GOLD);
		graphics.fill(x + w - 1, y, x + w, y + h, UiStyle.GOLD);
	}

	/**
	 * The three pickers beside Shadowbox, for this string ({@link WithinFoes#PICKS}): who the opponent is, how it fights (your
	 * string and the default one only for those that hold weapons) and how hard. Left click the next, right click the one
	 * before; the name in full in each one's hover box. Returns where the next thing on the row goes.
	 */
	private int pickers(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int whoW, int howW, int hardW, int mouseX, int mouseY) {
		WithinFoes.Pick pick = WithinFoes.pick(player, this.kind);
		int count = Math.max(1, this.foes.size());
		int whoAt = Math.max(0, this.foes.indexOf(pick.who()));
		boolean armed = whoAt >= this.armed.size() || this.armed.get(whoAt);
		Component who = whoAt == 0 || whoAt >= this.foes.size() ? Component.translatable("screen.jaymospowers.within.foe.grey")
			: SeenFighting.name(this.foes.get(whoAt));
		picker(graphics, x, y, whoW, who, "who", mouseX, mouseY,
			() -> send(WithinEditor.FOE, this.kind, 0, (whoAt + 1) % count, List.of()),
			() -> send(WithinEditor.FOE, this.kind, 0, (whoAt + count - 1) % count, List.of()));
		x += whoW + 3;
		int first = armed ? WithinFoes.YOURS : WithinFoes.OWN, modes = WithinFoes.MODES - first;
		int how = Mth.clamp(pick.how(), first, WithinFoes.MODES - 1);
		picker(graphics, x, y, howW, Component.translatable("screen.jaymospowers.within.foe.how." + how), "how", mouseX, mouseY,
			() -> send(WithinEditor.FOE, this.kind, 1, first + (how - first + 1) % modes, List.of()),
			() -> send(WithinEditor.FOE, this.kind, 1, first + (how - first + modes - 1) % modes, List.of()));
		x += howW + 3;
		int hard = Mth.clamp(pick.hard(), WithinFoes.LIGHT, WithinFoes.HARD);
		picker(graphics, x, y, hardW, Component.translatable("screen.jaymospowers.within.foe.hard." + hard), "hard", mouseX, mouseY,
			() -> send(WithinEditor.FOE, this.kind, 2, (hard + 1) % WithinFoes.LEVELS, List.of()),
			() -> send(WithinEditor.FOE, this.kind, 2, (hard + WithinFoes.LEVELS - 1) % WithinFoes.LEVELS, List.of()));
		return x + hardW + 3;
	}

	/** One picker: a small button showing what's picked; its hover box names the picker and what's picked in full. */
	private void picker(GuiGraphicsExtractor graphics, int x, int y, int w, Component shown, String which, int mouseX, int mouseY, Runnable next,
		Runnable back) {
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, 14);
		UiStyle.button(graphics, this.font, x, y, w, 14, shown, UiStyle.ACCENT, over, true);
		this.hits.add(new Hit(x, y, w, 14, next, back));
		if (over) {
			UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.foe." + which + "_tip", shown), mouseX, mouseY);
		}
	}

	/** A small "?" button whose hover box (T pins it) holds a page's help. */
	private void help(GuiGraphicsExtractor graphics, Component text, int x, int y, int mouseX, int mouseY) {
		boolean over = UiStyle.over(mouseX, mouseY, x, y, 14, 14);
		UiStyle.button(graphics, this.font, x, y, 14, 14, Component.literal("?"), UiStyle.ACCENT, over, true);
		if (over) {
			UiStyle.tip(graphics, this.font, text, mouseX, mouseY);
		}
	}

	// ---- sending -----------------------------------------------------------------------------------------------------------

	private static void send(int what, String kind, int place, int value, List<Integer> list) {
		if (ClientPlayNetworking.canSend(WithinEditor.Edit.TYPE)) {
			ClientPlayNetworking.send(new WithinEditor.Edit(what, kind, place, value, list));
		}
	}

	/** Puts {@code pick} at {@code place}: shown at once, the server's word follows. */
	private void pick(LocalPlayer player, int place, int pick) {
		if (!ClientPlayNetworking.canSend(StringPicks.Pick.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new StringPicks.Pick(this.kind, place, pick));
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, Map.of()));
		List<Integer> mine = new ArrayList<>(StringPicks.picks(player, this.kind));
		mine.set(place, pick);
		all.put(this.kind, List.copyOf(mine));
		player.setAttached(StringPicks.PICKS, Map.copyOf(all));
	}

	private void side(LocalPlayer player, int place, int side) {
		send(WithinEditor.SIDE, this.kind, place, side, List.of());
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(WithinEditor.SIDES, Map.of()));
		List<Integer> mine = new ArrayList<>(WithinEditor.sides(player, this.kind));
		mine.set(place, side);
		all.put(this.kind, List.copyOf(mine));
		player.setAttached(WithinEditor.SIDES, Map.copyOf(all));
	}

	// ---- input -------------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int button = event.button();
		if (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT) {
			for (Hit hit : List.copyOf(this.hits)) {
				if (UiStyle.over((int)event.x(), (int)event.y(), hit.x(), hit.y(), hit.w(), hit.h())) {
					Runnable run = button == InputConstants.MOUSE_BUTTON_RIGHT ? hit.right() : hit.left();
					if (run != null) {
						run.run();
						Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(com.jaymospowers.core.RetroSounds.EDITOR_PLACE, 1.0F, 0.25F));
						return true;
					}
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (x >= left() + PAD + COMPASS_W) {
			this.scroll -= (int)Math.signum(scrollY) * LIST_ROW;
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	// ---- drawing -----------------------------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		this.hits.clear();
		this.trying = this.tryingNext;
		this.tryingNext = null;
		LocalPlayer player = Minecraft.getInstance().player;
		int x = left(), y = top();
		UiStyle.window(graphics, x, y, W, H);
		if (player == null) {
			return;
		}
		this.locked = locked(player);
		Component title = Component.translatable("screen.jaymospowers.within.editor_of", kindName(player));
		int tw = Math.min(this.font.width(title), W - 160);
		switchButton(graphics, player, x + 6, y + 5, -1, mouseX, mouseY);
		UiStyle.line(graphics, this.font, title, x + 22, y + 8, tw + 2, PowerScreen.COLOR_GOLD);
		switchButton(graphics, player, x + 22 + tw + 5, y + 5, 1, mouseX, mouseY);
		handsButton(graphics, player, x + W - 112, y + 5, 104, mouseX, mouseY);
		UiStyle.rule(graphics, x + PAD, x + W - PAD, y + 20);
		tabs(graphics, x + PAD, y + TOP, mouseX, mouseY);
		int bx = x + PAD, by = y + BODY, bh = H - BODY - PAD;
		switch (page) {
			case STRING -> string(graphics, player, bx, by, bh, mouseX, mouseY);
			case STANCE -> stance(graphics, player, bx, by, W - 2 * PAD, mouseX, mouseY);
			case EXECUTIONS -> executions(graphics, player, bx, by, W - 2 * PAD, bh, mouseX, mouseY);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/**
	 * An arrow that steps {@code step} along the rack to the next string (bare hands, then each weapon, round again): the
	 * server opens it afresh, with what the client can't read itself (Andy's picks, 2026-12-15: "a switch in the editor's header").
	 */
	private void switchButton(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int step, int mouseX, int mouseY) {
		List<String> rack = WithinRack.kinds(player);
		if (rack.size() < 2) {
			return;
		}
		boolean over = UiStyle.over(mouseX, mouseY, x, y, 12, 12);
		UiStyle.button(graphics, this.font, x, y, 12, 12, Component.literal(step < 0 ? "<" : ">"), UiStyle.ACCENT, over, true);
		this.hits.add(new Hit(x, y, 12, 12, () -> {
			int at = WithinRack.viewHands(player).contains(this.kind) ? rack.indexOf(WithinRack.HANDS) : rack.indexOf(this.kind);
			String next = rack.get(Math.floorMod((at < 0 && step < 0 ? 0 : at) + step, rack.size()));
			send(WithinEditor.SWITCH, WithinRack.HANDS.equals(next) ? WithinRack.hands(player) : next, 0, 0, List.of());
		}, null));
	}

	/** A button that steps between the bare-handed strings, the boxing styles not learnt yet among them (no trip to the rack for each). */
	private void handsButton(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		List<String> hands = WithinRack.viewHands(player);
		int at = hands.indexOf(this.kind);
		if (at < 0) {
			// a weapon's string: the grip in its place
			gripButton(graphics, player, x, y, w, mouseX, mouseY);
			return;
		}
		if (hands.size() < 2) {
			return;
		}
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, 12);
		UiStyle.button(graphics, this.font, x, y, w, 12, Component.translatable("screen.jaymospowers.within.other_hands"), UiStyle.ACCENT, over, true);
		this.hits.add(new Hit(x, y, w, 12, () -> switchKind(hands.get((at + 1) % hands.size())),
			() -> switchKind(hands.get(Math.floorMod(at - 1, hands.size())))));
	}

	/**
	 * The grip, on or off (Andy, 2026-12-17: "there should also be a button to toggle the grip on the within combo screen"):
	 * the same kept choice as the ] wheel's Grip ({@code combat.Grip}), set here whatever is in hand.
	 */
	private void gripButton(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		if (this.kind.isEmpty() || !ClientPlayNetworking.canSend(com.jaymospowers.combat.Grip.Choose.TYPE)) {
			return;
		}
		boolean other = com.jaymospowers.combat.Grip.swapped(player);
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, 12);
		UiStyle.button(graphics, this.font, x, y, w, 12, Component.translatable(other ? "screen.jaymospowers.within.grip.other" : "screen.jaymospowers.within.grip.own"),
			other ? UiStyle.GOOD : UiStyle.ACCENT, over, true);
		Runnable flip = () -> ClientPlayNetworking.send(new com.jaymospowers.combat.Grip.Choose(!other));
		this.hits.add(new Hit(x, y, w, 12, flip, flip));
		if (over) {
			UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.grip.tip"), mouseX, mouseY);
		}
	}

	private void switchKind(String kind) {
		this.kind = kind;
		this.slot = 0;
		this.scroll = 0;
	}

	private void tabs(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY) {
		Page[] pages = Page.values();
		int w = (W - 2 * PAD - (pages.length - 1) * 4) / pages.length;
		for (int i = 0; i < pages.length; i++) {
			Page p = pages[i];
			int tx = x + i * (w + 4);
			boolean over = UiStyle.over(mouseX, mouseY, tx, y, w, TAB_H);
			UiStyle.button(graphics, this.font, tx, y, w, TAB_H, Component.translatable("screen.jaymospowers.within.page." + p.name().toLowerCase(Locale.ROOT)),
				p == page ? UiStyle.GOOD : UiStyle.ACCENT, over, true);
			this.hits.add(new Hit(tx, y, w, TAB_H, () -> {
				page = p;
				this.scroll = 0;
			}, null));
		}
	}

	// ---- the String page ---------------------------------------------------------------------------------------------------

	private void string(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int h, int mouseX, int mouseY) {
		if (this.kind.isEmpty()) {
			UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.nothing_hung"), x + 4, y + 4, W - 2 * PAD - 8, 6,
				UiStyle.LINE, PowerScreen.COLOR_DIM, false);
			return;
		}
		List<Option> options = options(player);
		List<Integer> picks = StringPicks.picks(player, this.kind);
		List<Integer> sides = WithinEditor.sides(player, this.kind);
		int cw = COMPASS_W, ch = h - 22;
		UiStyle.recess(graphics, x, y, cw, ch);
		int cx = x + cw / 2, cy = y + ch / 2;
		// the keys' blows where the keys sit (W top, A left, D right, S bottom), and the finisher in the corner below D
		int[][] at = {{cx - SLOT_W / 2, y + 4}, {x + 4, cy - SLOT_H / 2}, {x + cw - SLOT_W - 4, cy - SLOT_H / 2}, {cx - SLOT_W / 2, y + ch - SLOT_H - 4},
			{x + cw - SLOT_W - 4, y + ch - SLOT_H - 4}};
		// what each blow throws, the move under the mouse in the list tried in the blow picked: the middle throws them all
		List<Blow> blows = new ArrayList<>();
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			String clip = place == this.slot && this.trying != null ? this.trying.clip() : clipAt(player, options, place);
			blows.add(new Blow(clip, sides.get(place) == WithinEditor.LEFT));
		}
		playString(blows);
		middle(graphics, player, cx - MIDDLE_W / 2, y + SLOT_H + 10, MIDDLE_W, ch - 2 * SLOT_H - 20, mouseX, mouseY);
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			slot(graphics, player, options, picks, sides, blows.get(place), place, at[place][0], at[place][1], mouseX, mouseY);
		}
		// the moves list
		list(graphics, player, options, x + cw + PAD, y, W - 2 * PAD - cw - PAD, ch, mouseX, mouseY,
			pick -> {
				if (!this.locked) {
					pick(player, this.slot, pick);
				}
			});
		// shadowbox, and the help (a style not learnt yet: only the line saying so)
		int sy = y + ch + 4;
		if (this.locked) {
			lockedLine(graphics, x, sy, W - 2 * PAD);
			return;
		}
		int sw = 92;
		boolean over = UiStyle.over(mouseX, mouseY, x, sy, sw, 14);
		UiStyle.button(graphics, this.font, x, sy, sw, 14, Component.translatable("screen.jaymospowers.within.shadowbox"), UiStyle.GOOD, over, true);
		this.hits.add(new Hit(x, sy, sw, 14, () -> {
			send(WithinEditor.SHADOWBOX, this.kind, WithinEditor.LOOP, 0, List.of());
			onClose();
		}, null));
		int px = pickers(graphics, player, x + sw + 4, sy, 104, 92, 56, mouseX, mouseY);
		help(graphics, Component.translatable("screen.jaymospowers.within.hint.string"), px + 1, sy, mouseX, mouseY);
	}

	/** One blow's box: its number, its version button, and its figure; its move's name, footing change and link in its hover box. */
	private void slot(GuiGraphicsExtractor graphics, LocalPlayer player, List<Option> options, List<Integer> picks, List<Integer> sides, Blow blow, int place,
		int x, int y, int mouseX, int mouseY) {
		int sx = x + SLOT_W - SIDE_W - 2, sy = y + 2;
		boolean overSide = UiStyle.over(mouseX, mouseY, sx, sy, SIDE_W, 10);
		boolean picked = place == this.slot, over = UiStyle.over(mouseX, mouseY, x, y, SLOT_W, SLOT_H) && !overSide;
		graphics.fill(x, y, x + SLOT_W, y + SLOT_H, picked ? UiStyle.ROW_PICKED : over ? UiStyle.ROW_HOVER : UiStyle.ROW);
		UiStyle.line(graphics, this.font, placeName(place), x + 4, y + 3, sx - x - 6, picked ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_DIM);
		// held at its hit, swinging while the mouse is on it (or the move under the mouse in the list is tried in it)
		boxFigure(graphics, player, SLOT_FIGURES + place, blow, over || picked && this.trying != null, x + 1, y + SLOT_HEAD, SLOT_W - 2, SLOT_H - SLOT_HEAD - 1,
			SLOT_FIGURE);
		if (place == this.playing) {
			lit(graphics, x, y, SLOT_W, SLOT_H);
		}
		int at = place;
		this.hits.add(new Hit(x, y, SLOT_W, SLOT_H, () -> this.slot = at, this.locked ? null : () -> pick(player, at, StringPicks.DEFAULT)));
		if (over) {
			Component head = placeTitle(place);
			Option option = place == this.slot && this.trying != null ? this.trying : find(options, picks.get(place));
			Boxing.Style style = style();
			Component name = option != null ? option.name() : style != null
				? Component.translatable("screen.jaymospowers.strings.default_as", StringsStylesScreen.punchName(style.own(place)))
				: Component.translatable("screen.jaymospowers.string_pick.default");
			String change = changeAt(player, place);
			@Nullable Boolean clean = clean(player, place);
			UiStyle.hover(graphics, this.font, Component.translatable("screen.jaymospowers.within.blow_title", head, name), List.of(
				Component.translatable("screen.jaymospowers.within.footing." + (change.isEmpty() ? "unknown" : change)),
				Component.translatable(sides.get(place) == WithinEditor.LEFT ? "screen.jaymospowers.within.side.left_line" : "screen.jaymospowers.within.side.right_line"),
				Component.translatable("screen.jaymospowers.within.link." + linkKey(clean) + ".tip")), mouseX, mouseY);
		}
		// the version: right or left
		boolean left = sides.get(place) == WithinEditor.LEFT;
		UiStyle.button(graphics, this.font, sx, sy, SIDE_W, 10, Component.translatable(left ? "screen.jaymospowers.within.left" : "screen.jaymospowers.within.right"),
			UiStyle.ACCENT, overSide && !this.locked, !this.locked);
		if (this.locked) {
			return;
		}
		this.hits.add(0, new Hit(sx, sy, SIDE_W, 10, () -> {
			side(player, at, left ? WithinEditor.RIGHT : WithinEditor.LEFT);
			this.slot = at;
		}, null));
		if (overSide) {
			UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.side.tip"), mouseX, mouseY);
		}
	}

	/** The line under a boxing style not learnt yet: it's only to look at until it's learnt. */
	private void lockedLine(GuiGraphicsExtractor graphics, int x, int y, int w) {
		Boxing.Style style = style();
		Component name = style == null ? Component.empty() : Component.translatable("boxing.jaymospowers.style." + style.id);
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.locked", name), x + 2, y, w - 4, 2, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
	}

	private static String linkKey(@Nullable Boolean clean) {
		return clean == null ? "unknown" : clean ? "clean" : "broken";
	}

	/**
	 * The moves list: a row a move; a click hands its pick to {@code put}. The one under the mouse is tried in the blow
	 * picked: its box swings it and the middle figure throws it there.
	 */
	private void list(GuiGraphicsExtractor graphics, LocalPlayer player, List<Option> options, int x, int y, int w, int h, int mouseX, int mouseY,
		java.util.function.IntConsumer put) {
		UiStyle.recess(graphics, x, y, w, h);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.moves"), x + 4, y + 4, w - 8, PowerScreen.COLOR_GOLD);
		int ly = y + 15, lh = h - 17;
		if (options.isEmpty()) {
			UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.no_moves"), x + 4, ly + 2, w - 8, 8, UiStyle.LINE,
				PowerScreen.COLOR_DIM, false);
			return;
		}
		int total = options.size() * LIST_ROW;
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, total - lh));
		graphics.enableScissor(x + 1, ly, x + w - 1, ly + lh);
		int ry = ly - this.scroll;
		@Nullable Option lockedOver = null;
		for (int i = 0; i < options.size(); i++, ry += LIST_ROW) {
			Option option = options.get(i);
			boolean over = UiStyle.over(mouseX, mouseY, x + 2, ry, w - 6, LIST_ROW - 1) && mouseY >= ly && mouseY < ly + lh;
			graphics.fill(x + 2, ry, x + w - 4, ry + LIST_ROW - 1, over && option.lock() == null ? UiStyle.ROW_HOVER : i % 2 == 0 ? UiStyle.ROW : UiStyle.ROW_ALT);
			UiStyle.line(graphics, this.font, option.name(), x + 5, ry + 2, w - 12, option.lock() != null ? LOCKED_INK
				: option.clip() != null || option.pick() >= AbilityPlaces.BASE ? PowerScreen.COLOR_TEXT : PowerScreen.COLOR_DIM);
			if (ry + LIST_ROW > ly && ry < ly + lh) {
				if (option.lock() != null) {
					// greyed: not to be picked yet, its hover box says how to unlock it
					if (over) {
						lockedOver = option;
					}
					continue;
				}
				int top = Math.max(ry, ly), bottom = Math.min(ry + LIST_ROW - 1, ly + lh);
				int pick = option.pick();
				this.hits.add(new Hit(x + 2, top, w - 6, bottom - top, () -> put.accept(pick), null));
				if (over) {
					this.tryingNext = option;
				}
			}
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, x + w - 3, ly, lh, lh, total, this.scroll);
		if (lockedOver != null && lockedOver.lock() != null) {
			UiStyle.hoverLocked(graphics, this.font, lockedOver.name(), null, lockedOver.lock(), mouseX, mouseY);
		}
	}

	// ---- the Stance page ---------------------------------------------------------------------------------------------------

	private void stance(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		StanceAbility.Ability now = StanceAbility.of(player);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.stance_title"), x + 2, y, w - 4, PowerScreen.COLOR_GOLD);
		y += 12;
		// (Andy's picks, 2026-12-21: the five that meet a blow are Kingdoms skills; one not learnt is greyed, its hover box naming the skill)
		StanceAbility.@Nullable Ability lockedOver = null;
		for (StanceAbility.Ability ability : StanceAbility.Ability.values()) {
			boolean open = StanceAbility.learnt(player, ability);
			boolean in = ability == now, over = UiStyle.over(mouseX, mouseY, x, y, w, 30);
			graphics.fill(x, y, x + w, y + 30, in ? UiStyle.ROW_PICKED : over && open ? UiStyle.ROW_HOVER : UiStyle.ROW);
			UiStyle.line(graphics, this.font, Component.translatable(ability.key()), x + 4, y + 3, w - 8,
				!open ? LOCKED_INK : in ? UiStyle.GOOD : PowerScreen.COLOR_TEXT);
			UiStyle.wrapped(graphics, this.font, Component.translatable(ability.key() + ".desc"), x + 4, y + 13, w - 8, 2, UiStyle.LINE,
				open ? PowerScreen.COLOR_DIM : LOCKED_INK, false);
			if (open) {
				this.hits.add(new Hit(x, y, w, 30, () -> {
					send(WithinEditor.STANCE, this.kind, 0, ability.ordinal(), List.of());
					player.setAttached(StanceAbility.CHOSEN, ability);
				}, null));
			} else if (over) {
				lockedOver = ability;
			}
			y += 32;
		}
		UiStyle.line(graphics, this.font, Component.translatable(StanceAbility.chosen(player) == null ? "screen.jaymospowers.within.stance_default"
			: "screen.jaymospowers.within.stance_hint", Component.translatable(StanceAbility.DEFAULT.key())), x + 2, y + 2, w - 4, PowerScreen.COLOR_DIM);
		if (lockedOver != null) {
			UiStyle.hoverLocked(graphics, this.font, Component.translatable(lockedOver.key()), null, Component.translatable(
				"screen.jaymospowers.within.execution_lock", Component.translatable("skill.jaymoskingdoms.perk." + lockedOver.perk())), mouseX, mouseY);
		}
	}

	// ---- the Executions page -----------------------------------------------------------------------------------------------

	/**
	 * The Executions page (Andy's picks, 2026-12-17): for this weapon's kind, a pick for each way the foe can be when you
	 * finish them (the column on the left), the middle stands acting out what that way plays, and a box for each execution
	 * that can go there, its stands held at the killing blow until the mouse is on it. Left click one to use only it, right
	 * click to put it in a mix or take it out; Random plays any of them. One that needs a perk is greyed, its hover box
	 * naming the perk.
	 */
	private void executions(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int h, int mouseX, int mouseY) {
		ItemStack sample = WithinEditor.executionSample(player, this.kind);
		Component with = sample.isEmpty() ? Component.translatable("screen.jaymospowers.within.bare_hands") : sample.getHoverName();
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.executions_with", with), x + 2, y + 2, w - 22, PowerScreen.COLOR_GOLD);
		help(graphics, Component.translatable("screen.jaymospowers.within.hint.executions"), x + w - 14, y, mouseX, mouseY);
		y += 16;
		way = Mth.clamp(way, 0, ExecutionPicks.WHATS.size() - 1);
		// the ways, down the left; under them, what the one shown is set to
		for (int i = 0; i < ExecutionPicks.WHATS.size(); i++) {
			int wy = y + i * (WAY_H + 3), at = i;
			boolean over = UiStyle.over(mouseX, mouseY, x, wy, WAY_W, WAY_H);
			boolean any = !rows(i).isEmpty();
			UiStyle.button(graphics, this.font, x, wy, WAY_W, WAY_H, Component.translatable("screen.jaymospowers.within.way." + wayName(i)),
				i == way ? UiStyle.GOOD : UiStyle.ACCENT, over, any);
			this.hits.add(new Hit(x, wy, WAY_W, WAY_H, () -> way = at, null));
			if (over) {
				UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.way." + wayName(i) + ".tip"), mouseX, mouseY);
			}
		}
		String what = ExecutionPicks.WHATS.get(way);
		List<WithinEditor.ExecutionRow> rows = rows(way);
		int sy = y + ExecutionPicks.WHATS.size() * (WAY_H + 3) + 4;
		UiStyle.wrapped(graphics, this.font, setting(player, what, sample, rows), x + 2, sy, WAY_W - 2, 6, UiStyle.LINE, PowerScreen.COLOR_DIM, false);
		int rx = x + WAY_W + PAD, rw = w - WAY_W - PAD;
		if (rows.isEmpty()) {
			UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.execution_none"), rx + 4, y + 4, rw - 8, 4, UiStyle.LINE,
				PowerScreen.COLOR_DIM, false);
			return;
		}
		// the middle stands act out what plays this way just now
		showExecutions(shown(player, what, sample, rows));
		UiStyle.recess(graphics, rx, y, rw, SHOW_H);
		WithinFigures figures = figures(player);
		WithinFigures.drawPair(graphics, figures.get(EXEC_MIDDLE), figures.get(EXEC_MIDDLE + 1), victim(way), sample, rx, y, rw, SHOW_H, SHOW_SIZE);
		Finishers.Kind now = this.showAt >= 0 && this.showAt < this.showing.size() ? this.showing.get(this.showAt) : null;
		if (now != null) {
			UiStyle.line(graphics, this.font, executionName(now), rx + 4, y + SHOW_H - 11, rw - 8, PowerScreen.COLOR_TEXT);
		}
		// a box for each execution that can go here, and Random
		List<Finishers.Kind> picked = ExecutionPicks.picked(player, what, sample);
		boolean random = ExecutionPicks.random(player, what, sample) || picked.isEmpty() && rows.stream().noneMatch(WithinEditor.ExecutionRow::usual);
		int cw = (rw - 8) / 3, cy = y + SHOW_H + 4;
		for (int i = 0; i <= rows.size(); i++) {
			int cx = rx + i % 3 * (cw + 4), ry = cy + i / 3 * (CELL_H + 4);
			if (i == rows.size()) {
				randomBox(graphics, player, what, sample, random, cx, ry, cw, mouseX, mouseY);
			} else {
				executionBox(graphics, player, what, sample, rows.get(i), i, picked, random, cx, ry, cw, mouseX, mouseY);
			}
		}
	}

	/** One execution's box: its two stands, held at the killing blow or acting it out under the mouse, its name, and whether it's picked. */
	private void executionBox(GuiGraphicsExtractor graphics, LocalPlayer player, String what, ItemStack sample, WithinEditor.ExecutionRow row, int index,
		List<Finishers.Kind> picked, boolean random, int x, int y, int w, int mouseX, int mouseY) {
		Finishers.Kind kind = Finishers.Kind.of(row.kind());
		boolean open = row.lock().isEmpty();
		boolean in = picked.contains(kind), usual = picked.isEmpty() && !random && row.usual();
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, CELL_H);
		graphics.fill(x, y, x + w, y + CELL_H, in ? UiStyle.ROW_PICKED : over && open ? UiStyle.ROW_HOVER : UiStyle.ROW);
		WithinFigures figures = figures(player);
		WithinFigures.Figure executor = figures.get(EXEC_CELLS + index * 2);
		executor.execute(kind, over ? WithinFigures.Mode.LOOP : WithinFigures.Mode.STILL);
		WithinFigures.drawPair(graphics, executor, figures.get(EXEC_CELLS + index * 2 + 1), victim(way), sample, x, y, w, CELL_H - 11, CELL_SIZE);
		if (in) {
			lit(graphics, x, y, w, CELL_H);
		}
		int ink = !open ? LOCKED_INK : in ? UiStyle.GOOD : usual ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT;
		UiStyle.line(graphics, this.font, executionName(kind), x + 3, y + CELL_H - 10, w - 6, ink);
		if (!over) {
			return;
		}
		if (!open) {
			UiStyle.hoverLocked(graphics, this.font, executionName(kind), null, Component.translatable("screen.jaymospowers.within.execution_lock",
				Component.translatable("skill.jaymoskingdoms.perk." + row.lock())), mouseX, mouseY);
			return;
		}
		UiStyle.hover(graphics, this.font, executionName(kind), Component.translatable(in ? "screen.jaymospowers.within.execution_in"
			: usual ? "screen.jaymospowers.within.execution_usual" : "screen.jaymospowers.within.execution_out"), mouseX, mouseY);
		this.hits.add(new Hit(x, y, w, CELL_H, () -> setExecutions(player, what, sample, ExecutionPicks.THESE, List.of(kind)), () -> {
			// (right click: into the mix, or out of it; the last one out is back to the usual)
			List<Finishers.Kind> mix = new ArrayList<>(picked);
			if (!mix.remove(kind)) {
				mix.add(kind);
			}
			setExecutions(player, what, sample, mix.isEmpty() ? ExecutionPicks.USUAL : ExecutionPicks.THESE, mix);
		}));
	}

	/** Random's box: any of this way's executions, one each time. */
	private void randomBox(GuiGraphicsExtractor graphics, LocalPlayer player, String what, ItemStack sample, boolean random, int x, int y, int w, int mouseX,
		int mouseY) {
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, CELL_H);
		graphics.fill(x, y, x + w, y + CELL_H, random ? UiStyle.ROW_PICKED : over ? UiStyle.ROW_HOVER : UiStyle.ROW);
		if (random) {
			lit(graphics, x, y, w, CELL_H);
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.execution_random"), x + 4, y + CELL_H / 2 - 4, w - 8, 2,
			UiStyle.LINE, random ? UiStyle.GOOD : PowerScreen.COLOR_TEXT, false);
		this.hits.add(new Hit(x, y, w, CELL_H, () -> setExecutions(player, what, sample, ExecutionPicks.ANY, List.of()), null));
		if (over) {
			UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.execution_random.tip"), mouseX, mouseY);
		}
	}

	/** This way's executions, as the server sent them. */
	private List<WithinEditor.ExecutionRow> rows(int at) {
		List<WithinEditor.ExecutionRow> out = new ArrayList<>();
		for (WithinEditor.ExecutionRow row : this.executions) {
			if (row.what() == at) {
				out.add(row);
			}
		}
		return out;
	}

	/** What plays this way now: the picks, any of them at random, or the usual (any at random where there's no usual). */
	private static List<Finishers.Kind> shown(LocalPlayer player, String what, ItemStack sample, List<WithinEditor.ExecutionRow> rows) {
		List<Finishers.Kind> picked = ExecutionPicks.picked(player, what, sample);
		if (!picked.isEmpty()) {
			return picked;
		}
		List<Finishers.Kind> usual = new ArrayList<>(), open = new ArrayList<>();
		for (WithinEditor.ExecutionRow row : rows) {
			if (row.lock().isEmpty()) {
				open.add(Finishers.Kind.of(row.kind()));
			}
			if (row.usual()) {
				usual.add(Finishers.Kind.of(row.kind()));
			}
		}
		return ExecutionPicks.random(player, what, sample) || usual.isEmpty() ? open : usual;
	}

	/** The line under the ways: what the way shown is set to. */
	private Component setting(LocalPlayer player, String what, ItemStack sample, List<WithinEditor.ExecutionRow> rows) {
		if (rows.isEmpty()) {
			return Component.empty();
		}
		List<Finishers.Kind> picked = ExecutionPicks.picked(player, what, sample);
		if (ExecutionPicks.random(player, what, sample) || picked.isEmpty() && rows.stream().noneMatch(WithinEditor.ExecutionRow::usual)) {
			return Component.translatable("screen.jaymospowers.within.execution_set.random");
		}
		if (picked.size() > 1) {
			return Component.translatable("screen.jaymospowers.within.execution_set.mix", picked.size());
		}
		if (picked.size() == 1) {
			return Component.translatable("screen.jaymospowers.within.execution_set.one", executionName(picked.get(0)));
		}
		return Component.translatable("screen.jaymospowers.within.execution_set.usual");
	}

	/** The middle stands' executions, as they are this frame: a change starts them again from the first. */
	private void showExecutions(List<Finishers.Kind> kinds) {
		if (!kinds.equals(this.showing)) {
			this.showing = List.copyOf(kinds);
			this.showAt = -1;
			this.showIn = 1;
			if (this.figures != null) {
				this.figures.get(EXEC_MIDDLE).execute(null, WithinFigures.Mode.STILL);
			}
		}
	}

	/** The middle stands go on to the next execution, or take a breath after the last. */
	private void nextExecution(WithinFigures figures) {
		if (this.showing.isEmpty() || ++this.showAt >= this.showing.size()) {
			this.showAt = -1;
			this.showIn = SHOW_BREATH;
			figures.get(EXEC_MIDDLE).execute(null, WithinFigures.Mode.STILL);
			return;
		}
		figures.get(EXEC_MIDDLE).execute(this.showing.get(this.showAt), WithinFigures.Mode.ONCE);
		this.showIn = SHOW_BREATH;
	}

	/** Asks the server for {@code ask} for this way; shown at once, the server's word follows. */
	private void setExecutions(LocalPlayer player, String what, ItemStack sample, int ask, List<Finishers.Kind> kinds) {
		send(WithinEditor.EXECUTION, this.kind, ExecutionPicks.WHATS.indexOf(what), ask, kinds.stream().map(Finishers.Kind::ordinal).toList());
		Map<String, String> all = new HashMap<>(player.getAttachedOrElse(ExecutionPicks.PICKS, Map.of()));
		String key = what + ExecutionPicks.key(sample);
		if (ask == ExecutionPicks.ANY) {
			all.put(key, ExecutionPicks.RANDOM);
		} else if (ask == ExecutionPicks.THESE && !kinds.isEmpty()) {
			all.put(key, String.join(",", kinds.stream().map(Finishers.Kind::name).toList()));
		} else {
			all.remove(key);
		}
		player.setAttached(ExecutionPicks.PICKS, Map.copyOf(all));
	}

	/** How the one being finished is shown, by way. */
	private static WithinFigures.Victim victim(int at) {
		return switch (at) {
			case 0 -> WithinFigures.Victim.KNEELING;
			case 2 -> WithinFigures.Victim.AWAY;
			case 3 -> WithinFigures.Victim.FACE_DOWN;
			default -> WithinFigures.Victim.ON_BACK;
		};
	}

	private static String wayName(int at) {
		String what = ExecutionPicks.WHATS.get(at);
		return what.substring(0, what.length() - 1);
	}

	private static Component executionName(Finishers.Kind kind) {
		return Component.translatable("screen.jaymospowers.within.execution." + kind.name().toLowerCase(Locale.ROOT));
	}
}
