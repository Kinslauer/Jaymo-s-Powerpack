package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.compat.BetterCombatClashClient;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.tail.TailMove;
import com.jaymospowers.combat.tail.TailMoves;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.within.FootingsLink;
import com.jaymospowers.core.within.Within;
import com.jaymospowers.core.within.WithinEditor;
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
 * round to the right, the bottom and the left, back to the first. Click a blow to pick it, then a move from the list on
 * the right (only moves you've learnt, by name) to put it there; right click a blow to put it back to default. Each blow
 * has a <b>version</b>, right or left (the clip as made, or mirrored), set on its button. Between each blow and the next
 * a mark says whether the link is <b>clean</b>: the foot the blow ends leading with (its footing change in the move data)
 * is the one the next starts from. Your figure in the middle acts out the blow picked, or the move under the mouse.</li>
 * <li><b>Footings</b>: the Footings stance's four footings round your figure, each with its own short list of moves and,
 * beside each move, where it leaves you (marked clean when that footing has moves to go on with). Step to a footing
 * without a blow from its box. Until the string engine connects the stance ({@link FootingsLink}) the page says so.</li>
 * <li><b>Stance</b>: your one stance ability ({@link StanceAbility}).</li>
 * <li><b>Executions</b>: for this weapon's kind, the finisher when a guard breaks and the Killing Cleave's kill
 * ({@link ExecutionPicks}), where there's more than one to choose from.</li>
 * </ul>
 * Arrows beside the title step to the next string on the rack (bare hands and each weapon), the server opening it afresh
 * ({@link WithinEditor#SWITCH}; Andy's picks, 2026-12-15), and the wraps open even with no bare-handed way of fighting
 * learnt: a boxing style not learnt yet shows its punches and default string, only to look at, until it's learnt.
 * Shadowbox plays the string (or the footings' path) in the realm ({@link WithinEditor#SHADOWBOX}). The server keeps every
 * pick and refuses them outside the Within; this shows them as it last said, and closes if you leave.
 */
public final class WithinEditorScreen extends Screen {
	static final int W = 412, H = 238, PAD = 6, TOP = 24, TAB_H = 14, BODY = TOP + TAB_H + 4;
	/** The compass's side (left) and the moves list (right). */
	static final int COMPASS_W = 250, LIST_ROW = 13;
	/** A blow's box on the compass, and the version button inside it. */
	static final int SLOT_W = 86, SLOT_H = 30, SIDE_W = 34;
	/** A footing's box on the Footings page. */
	static final int FOOT_W = 98, FOOT_H = 58;
	/** The figure's size, and how often (ticks) its move is played again. */
	/** The figure's size, and its demo swing's rest after the blow (ticks) and ease into the next (ticks). */
	static final int FIGURE = 30, PREVIEW_REST = 4, PREVIEW_FADE = 4;
	/** How a previewed swing is played: its length (ticks) and where its peak sits in it. */
	static final float PREVIEW_LENGTH = 14.0F, PREVIEW_UPSWING = 0.45F;

	enum Page { STRING, FOOTINGS, STANCE, EXECUTIONS }

	/** One move that can go in the string: its pick, its name, and its clip (null: none to play). */
	record Option(int pick, Component name, @Nullable String clip) {
	}

	/** A button drawn and clicked this frame: where, and what a left (or right) click does. */
	private record Hit(int x, int y, int w, int h, Runnable left, @Nullable Runnable right) {
	}

	/** Opens on the server's word ({@link WithinEditor.Open}). */
	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WithinEditor.Open.TYPE,
			(payload, context) -> context.client().gui.setScreen(new WithinEditorScreen(payload.kind(), payload.footings())));
	}

	private static Page page = Page.STRING;
	private String kind;
	private final Map<Integer, String> footings;
	private final List<Hit> hits = new ArrayList<>();
	/** The blow picked on the compass (0 to 3), the footing picked on the Footings page. */
	private int slot;
	private int footing = FootingsLink.START;
	private int scroll;
	/** What the figure acts out: its clip, mirrored or not, ticks till it's played again, and whether it could be played. */
	private @Nullable String preview;
	private boolean previewMirrored;
	private int previewIn;
	private boolean previewPlayed;
	/** What the figure should act out this frame (the blow picked, unless the mouse is over a move). */
	private @Nullable String wantClip;
	private boolean wantMirrored;
	/** Whether this string is only to look at this frame: a boxing style not learnt yet. */
	private boolean locked;

	WithinEditorScreen(String kind, Map<Integer, String> footings) {
		super(Component.translatable("screen.jaymospowers.within.editor"));
		this.kind = kind;
		this.footings = Map.copyOf(footings);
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
		// again once the blow is through and the arms are coming back (eased in from there, never a jump to a standing
		// figure), or as soon as a short clip is already over
		if (this.preview != null && (--this.previewIn <= 0 || this.previewPlayed && !BetterCombatClashClient.previewing(player))) {
			play(player);
		}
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

	/** Every move {@code player} may put in this string, as the server checks them: all of a weapon's attacks. */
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
				out.add(new Option(i, StringsStylesScreen.attackName(attacks.get(i), i), attacks.get(i)));
			}
		}
		for (TailMove move : TailMoves.pickable(player)) {
			out.add(new Option(move.pick(), Component.translatable("screen.jaymospowers.strings.tail_move",
				Component.translatable("tail.jaymospowers.move." + move.key())), move.clip == null ? null : JaymosPowers.MOD_ID + ":" + move.clip));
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

	/** The weapon's own attack the default string throws at {@code place}, near enough (-1: none). */
	private int defaultAttack(LocalPlayer player, int place) {
		if (!weapon()) {
			return -1;
		}
		int own = BetterCombatClash.own(sample(player));
		if (own <= 0) {
			return -1;
		}
		return place == StringPicks.FINISHER ? own - 1 : place % Math.max(1, own - 1);
	}

	/** The clip blow {@code place} throws (its pick's, or the default's), or null. */
	private @Nullable String clipAt(LocalPlayer player, List<Option> options, int place) {
		Option option = find(options, StringPicks.picks(player, this.kind).get(place));
		if (option != null) {
			return option.clip();
		}
		int at = defaultAttack(player, place);
		List<String> attacks = BetterCombatClash.attacks(sample(player));
		return at >= 0 && at < attacks.size() ? attacks.get(at) : null;
	}

	/** The footing change blow {@code place} makes ({@link WithinEditor#UNKNOWN} where the move data doesn't say). */
	private String changeAt(LocalPlayer player, int place) {
		int pick = StringPicks.picks(player, this.kind).get(place);
		if (pick == StringPicks.DEFAULT) {
			pick = defaultAttack(player, place);
		}
		return changeOf(pick);
	}

	private String changeOf(int pick) {
		return pick < 0 ? WithinEditor.UNKNOWN : this.footings.getOrDefault(pick, WithinEditor.UNKNOWN);
	}

	/** Whether the link from blow {@code place} to the next is clean (true), broken (false), or not known (null). */
	private @Nullable Boolean clean(LocalPlayer player, int place) {
		String change = changeAt(player, place);
		if (change.equals(WithinEditor.UNKNOWN)) {
			return null;
		}
		List<Integer> sides = WithinEditor.sides(player, this.kind);
		boolean endsLeft = (sides.get(place) == WithinEditor.LEFT) != WithinEditor.switches(change);
		boolean nextLeft = sides.get((place + 1) % StringPicks.BLOWS) == WithinEditor.LEFT;
		return endsLeft == nextLeft;
	}

	// ---- what the figure acts out ------------------------------------------------------------------------------------------

	private void want(@Nullable String clip, boolean mirrored) {
		this.wantClip = clip;
		this.wantMirrored = mirrored;
	}

	private void show(@Nullable String clip, boolean mirrored) {
		if (clip == null ? this.preview == null : clip.equals(this.preview) && mirrored == this.previewMirrored) {
			return;
		}
		this.preview = clip;
		this.previewMirrored = mirrored;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && clip != null) {
			play(player);
		}
	}

	private void play(LocalPlayer player) {
		this.previewIn = (int) PREVIEW_LENGTH + PREVIEW_REST;
		this.previewPlayed = this.preview != null
			&& BetterCombatClashClient.preview(player, this.preview, this.previewMirrored, PREVIEW_LENGTH, PREVIEW_UPSWING, PREVIEW_FADE);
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
						Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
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
		want(null, false);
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
			case FOOTINGS -> footingsPage(graphics, player, bx, by, bh, mouseX, mouseY);
			case STANCE -> stance(graphics, player, bx, by, W - 2 * PAD, mouseX, mouseY);
			case EXECUTIONS -> executions(graphics, player, bx, by, W - 2 * PAD, mouseX, mouseY);
		}
		show(this.wantClip, this.wantMirrored);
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
		if (at < 0 || hands.size() < 2) {
			return;
		}
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, 12);
		UiStyle.button(graphics, this.font, x, y, w, 12, Component.translatable("screen.jaymospowers.within.other_hands"), UiStyle.ACCENT, over, true);
		this.hits.add(new Hit(x, y, w, 12, () -> switchKind(hands.get((at + 1) % hands.size())),
			() -> switchKind(hands.get(Math.floorMod(at - 1, hands.size())))));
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

	/** Your own figure at {@code x, y} ({@code w} by {@code h}), turned a little to show the swing, or after the mouse over it. */
	private void figure(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int h, int mouseX, int mouseY) {
		UiStyle.recess(graphics, x, y, w, h);
		boolean over = UiStyle.over(mouseX, mouseY, x, y, w, h);
		float lookX = over ? mouseX : x + w / 2.0F - 60.0F, lookY = over ? mouseY : y + h / 3.0F;
		// the weapon whose string this is, in the hand the swing swings (a mirrored move is the other hand's)
		WithinFigure.begin(player, sample(player), this.previewMirrored ? player.getMainArm().getOpposite() : player.getMainArm());
		try {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x + 1, y + 1, x + w - 1, y + h - 1, FIGURE, 0.0625F, lookX, lookY, player);
		} finally {
			WithinFigure.end();
		}
		BetterCombatClashClient.figureDrawn(player);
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
		// the four blows: top, right, bottom, left
		int[][] at = {{cx - SLOT_W / 2, y + 4}, {x + cw - SLOT_W - 4, cy - SLOT_H / 2}, {cx - SLOT_W / 2, y + ch - SLOT_H - 4}, {x + 4, cy - SLOT_H / 2}};
		figure(graphics, player, cx - 28, y + SLOT_H + 10, 56, ch - 2 * SLOT_H - 20, mouseX, mouseY);
		want(clipAt(player, options, this.slot), sides.get(this.slot) == WithinEditor.LEFT);
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			slot(graphics, player, options, picks, sides, place, at[place][0], at[place][1], mouseX, mouseY);
		}
		// the links between them, on the diagonals: top to right, right to bottom, bottom to left, and left back to the top
		int[][] links = {{x + cw - 34, y + 20}, {x + cw - 34, y + ch - 28}, {x + 22, y + ch - 28}, {x + 22, y + 20}};
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			link(graphics, clean(player, place), links[place][0], links[place][1], mouseX, mouseY);
		}
		// the moves list
		list(graphics, player, options, x + cw + PAD, y, W - 2 * PAD - cw - PAD, ch, mouseX, mouseY,
			pick -> {
				if (!this.locked) {
					pick(player, this.slot, pick);
				}
			}, sides.get(this.slot) == WithinEditor.LEFT);
		// shadowbox, and the hint (a style not learnt yet: only the line saying so)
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
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.hint.string"), x + sw + 6, sy, W - 2 * PAD - sw - 6, 2,
			UiStyle.LINE, PowerScreen.COLOR_DIM, false);
	}

	/** One blow's box: its place and move, its version button and its footing change. */
	private void slot(GuiGraphicsExtractor graphics, LocalPlayer player, List<Option> options, List<Integer> picks, List<Integer> sides, int place,
		int x, int y, int mouseX, int mouseY) {
		boolean picked = place == this.slot, over = UiStyle.over(mouseX, mouseY, x, y, SLOT_W - SIDE_W - 2, SLOT_H);
		graphics.fill(x, y, x + SLOT_W, y + SLOT_H, picked ? UiStyle.ROW_PICKED : over ? UiStyle.ROW_HOVER : UiStyle.ROW);
		if (picked) {
			graphics.fill(x, y, x + SLOT_W, y + 1, UiStyle.GOLD);
			graphics.fill(x, y + SLOT_H - 1, x + SLOT_W, y + SLOT_H, UiStyle.GOLD);
		}
		Component head = Component.translatable(place == StringPicks.FINISHER ? "screen.jaymospowers.string_pick.finisher" : "screen.jaymospowers.string_pick.blow",
			place + 1);
		UiStyle.line(graphics, this.font, head, x + 3, y + 3, SLOT_W - SIDE_W - 6, picked ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_DIM);
		Option option = find(options, picks.get(place));
		Boxing.Style style = style();
		Component name = option != null ? option.name() : style != null
			? Component.translatable("screen.jaymospowers.strings.default_as", StringsStylesScreen.punchName(style.own(place)))
			: Component.translatable("screen.jaymospowers.string_pick.default");
		UiStyle.line(graphics, this.font, name, x + 3, y + 13, SLOT_W - 6, PowerScreen.COLOR_TEXT);
		String change = changeAt(player, place);
		Component how = Component.translatable("screen.jaymospowers.within.footing." + (change.isEmpty() ? "unknown" : change));
		UiStyle.line(graphics, this.font, how, x + 3, y + 22, SLOT_W - 6, PowerScreen.COLOR_DIM);
		int at = place;
		this.hits.add(new Hit(x, y, SLOT_W - SIDE_W - 2, SLOT_H, () -> this.slot = at, this.locked ? null : () -> pick(player, at, StringPicks.DEFAULT)));
		if (over) {
			want(clipAt(player, options, place), sides.get(place) == WithinEditor.LEFT);
		}
		// the version: right or left
		int sx = x + SLOT_W - SIDE_W - 2, sy = y + 2;
		boolean left = sides.get(place) == WithinEditor.LEFT, overSide = UiStyle.over(mouseX, mouseY, sx, sy, SIDE_W, 10);
		UiStyle.button(graphics, this.font, sx, sy, SIDE_W, 10, Component.translatable(left ? "screen.jaymospowers.within.left" : "screen.jaymospowers.within.right"),
			UiStyle.ACCENT, overSide && !this.locked, !this.locked);
		if (this.locked) {
			return;
		}
		this.hits.add(new Hit(sx, sy, SIDE_W, 10, () -> {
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

	/** A link's mark: clean, a reset of the feet, or not known. */
	private void link(GuiGraphicsExtractor graphics, @Nullable Boolean clean, int x, int y, int mouseX, int mouseY) {
		int color = clean == null ? PowerScreen.COLOR_DIM : clean ? UiStyle.GOOD : UiStyle.BAD;
		String key = clean == null ? "unknown" : clean ? "clean" : "broken";
		graphics.fill(x + 3, y, x + 9, y + 6, color);
		graphics.fill(x + 4, y - 1, x + 8, y + 7, color);
		UiStyle.lineCentred(graphics, this.font, Component.translatable("screen.jaymospowers.within.link." + key), x + 6, y + 9, 40, color);
		if (UiStyle.over(mouseX, mouseY, x - 8, y - 2, 28, 20)) {
			UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.link." + key + ".tip"), mouseX, mouseY);
		}
	}

	/** The moves list: a row a move (the figure acts out the one under the mouse); a click hands its pick to {@code put}. */
	private void list(GuiGraphicsExtractor graphics, LocalPlayer player, List<Option> options, int x, int y, int w, int h, int mouseX, int mouseY,
		java.util.function.IntConsumer put, boolean mirrored) {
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
		for (int i = 0; i < options.size(); i++, ry += LIST_ROW) {
			Option option = options.get(i);
			boolean over = UiStyle.over(mouseX, mouseY, x + 2, ry, w - 6, LIST_ROW - 1) && mouseY >= ly && mouseY < ly + lh;
			graphics.fill(x + 2, ry, x + w - 4, ry + LIST_ROW - 1, over ? UiStyle.ROW_HOVER : i % 2 == 0 ? UiStyle.ROW : UiStyle.ROW_ALT);
			UiStyle.line(graphics, this.font, option.name(), x + 5, ry + 2, w - 12, option.clip() != null ? PowerScreen.COLOR_TEXT : PowerScreen.COLOR_DIM);
			if (ry + LIST_ROW > ly && ry < ly + lh) {
				int top = Math.max(ry, ly), bottom = Math.min(ry + LIST_ROW - 1, ly + lh);
				int pick = option.pick();
				this.hits.add(new Hit(x + 2, top, w - 6, bottom - top, () -> put.accept(pick), null));
				if (over) {
					want(option.clip(), mirrored);
				}
			}
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, x + w - 3, ly, lh, lh, total, this.scroll);
	}

	// ---- the Footings page -------------------------------------------------------------------------------------------------

	private void footingsPage(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int h, int mouseX, int mouseY) {
		FootingsLink link = FootingsLink.get();
		if (link == null || this.kind.isEmpty()) {
			UiStyle.wrapped(graphics, this.font, Component.translatable(link == null ? "screen.jaymospowers.within.footings_coming"
				: "screen.jaymospowers.within.nothing_hung"), x + 4, y + 4, W - 2 * PAD - 8, 6, UiStyle.LINE, PowerScreen.COLOR_DIM, false);
			return;
		}
		if (this.locked) {
			lockedLine(graphics, x, y + 4, W - 2 * PAD);
			return;
		}
		List<Option> options = options(player);
		int cw = COMPASS_W, ch = h - 22;
		UiStyle.recess(graphics, x, y, cw, ch);
		int cx = x + cw / 2, cy = y + ch / 2;
		// the four footings: each next to the two one change away (a turn or a switch), the one across both
		int[] order = {FootingsLink.RIGHT_SQUARE, FootingsLink.RIGHT_TURNED, FootingsLink.LEFT_TURNED, FootingsLink.LEFT_SQUARE};
		int[][] at = {{cx - FOOT_W / 2, y + 3}, {x + cw - FOOT_W - 3, cy - FOOT_H / 2}, {cx - FOOT_W / 2, y + ch - FOOT_H - 3}, {x + 3, cy - FOOT_H / 2}};
		figure(graphics, player, cx - 24, y + FOOT_H + 6, 48, ch - 2 * FOOT_H - 12, mouseX, mouseY);
		int stood = link.current(player);
		for (int i = 0; i < order.length; i++) {
			footingBox(graphics, player, link, options, order[i], stood, at[i][0], at[i][1], mouseX, mouseY);
		}
		list(graphics, player, options, x + cw + PAD, y, W - 2 * PAD - cw - PAD, ch, mouseX, mouseY, pick -> {
			List<Integer> moves = new ArrayList<>(link.moves(player, this.kind, this.footing));
			if (moves.size() < Math.min(FootingsLink.MOST, link.maxMoves())) {
				moves.add(pick);
				send(WithinEditor.FOOT_MOVES, this.kind, this.footing, 0, moves);
			}
		}, FootingsLink.leftLead(this.footing));
		// the stance on or off, shadowbox its path, and the hint
		int sy = y + ch + 4;
		boolean uses = link.uses(player);
		int uw = 96;
		boolean overUse = UiStyle.over(mouseX, mouseY, x, sy, uw, 14);
		UiStyle.button(graphics, this.font, x, sy, uw, 14, Component.translatable(uses ? "screen.jaymospowers.within.footings_on" : "screen.jaymospowers.within.footings_off"),
			uses ? UiStyle.GOOD : UiStyle.ACCENT, overUse, true);
		this.hits.add(new Hit(x, sy, uw, 14, () -> send(WithinEditor.FOOT_USE, this.kind, 0, uses ? 0 : 1, List.of()), null));
		int sx = x + uw + 4, sw = 78;
		boolean overShadow = UiStyle.over(mouseX, mouseY, sx, sy, sw, 14);
		UiStyle.button(graphics, this.font, sx, sy, sw, 14, Component.translatable("screen.jaymospowers.within.shadowbox"), UiStyle.GOOD, overShadow, true);
		this.hits.add(new Hit(sx, sy, sw, 14, () -> {
			send(WithinEditor.SHADOWBOX, this.kind, WithinEditor.FOOTINGS, 0, List.of());
			onClose();
		}, null));
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.hint.footings"), sx + sw + 6, sy, W - 2 * PAD - (sx + sw + 6 - x), 2,
			UiStyle.LINE, PowerScreen.COLOR_DIM, false);
	}

	/** One footing's box: its name, a step to it without a blow, and its moves, each with where it leaves you. */
	private void footingBox(GuiGraphicsExtractor graphics, LocalPlayer player, FootingsLink link, List<Option> options, int footing, int stood, int x, int y,
		int mouseX, int mouseY) {
		boolean picked = footing == this.footing;
		boolean over = UiStyle.over(mouseX, mouseY, x, y, FOOT_W, 11);
		graphics.fill(x, y, x + FOOT_W, y + FOOT_H, picked ? UiStyle.ROW_PICKED : UiStyle.ROW);
		if (picked) {
			graphics.fill(x, y, x + FOOT_W, y + 1, UiStyle.GOLD);
		}
		UiStyle.line(graphics, this.font, footingName(footing), x + 3, y + 2, FOOT_W - 34, footing == stood ? UiStyle.GOOD : picked ? PowerScreen.COLOR_GOLD
			: PowerScreen.COLOR_TEXT);
		this.hits.add(new Hit(x, y, FOOT_W - 30, 11, () -> this.footing = footing, null));
		if (over) {
			UiStyle.tip(graphics, this.font, Component.translatable(footing == stood ? "screen.jaymospowers.within.footing_stood" : "screen.jaymospowers.within.footing_pick"),
				mouseX, mouseY);
		}
		// a step to it without a blow
		int sx = x + FOOT_W - 28, sy = y + 1;
		boolean here = footing == stood, overStep = UiStyle.over(mouseX, mouseY, sx, sy, 26, 10);
		UiStyle.button(graphics, this.font, sx, sy, 26, 10, Component.translatable("screen.jaymospowers.within.step"), UiStyle.ACCENT, overStep && !here, !here);
		if (!here) {
			this.hits.add(new Hit(sx, sy, 26, 10, () -> send(WithinEditor.FOOT_STEP, this.kind, 0, footing, List.of()), null));
			if (overStep) {
				UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.step.tip"), mouseX, mouseY);
			}
		}
		List<Integer> moves = link.moves(player, this.kind, footing);
		for (int i = 0; i < moves.size() && i < FootingsLink.MOST; i++) {
			int pick = moves.get(i), my = y + 13 + i * 11;
			Option option = find(options, pick);
			Component name = option != null ? option.name() : Component.literal("?");
			String change = changeOf(pick);
			int to = FootingsLink.after(footing, change);
			boolean known = !change.isEmpty(), flows = !link.moves(player, this.kind, to).isEmpty();
			int color = !known ? PowerScreen.COLOR_DIM : flows ? UiStyle.GOOD : UiStyle.BAD;
			boolean overMove = UiStyle.over(mouseX, mouseY, x + 2, my, FOOT_W - 4, 10);
			if (overMove) {
				graphics.fill(x + 2, my, x + FOOT_W - 2, my + 10, UiStyle.ROW_HOVER);
				want(option != null ? option.clip() : null, FootingsLink.leftLead(footing));
				UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.within.leads_to." + (known ? flows ? "clean" : "end" : "unknown"),
					footingName(to)), mouseX, mouseY);
			}
			UiStyle.line(graphics, this.font, name, x + 4, my + 1, FOOT_W - 24, PowerScreen.COLOR_TEXT);
			UiStyle.lineRight(graphics, this.font, Component.translatable("screen.jaymospowers.within.to." + to), x + FOOT_W - 3, my + 1, 18, color);
			int at = i;
			this.hits.add(new Hit(x + 2, my, FOOT_W - 4, 10, () -> this.footing = footing, () -> {
				List<Integer> less = new ArrayList<>(moves);
				less.remove(at);
				send(WithinEditor.FOOT_MOVES, this.kind, footing, 0, less);
			}));
		}
		if (moves.isEmpty()) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.footing_empty"), x + 4, y + 14, FOOT_W - 8, PowerScreen.COLOR_DIM);
		}
	}

	private static Component footingName(int footing) {
		return Component.translatable("screen.jaymospowers.within.footing_name." + footing);
	}

	// ---- the Stance page ---------------------------------------------------------------------------------------------------

	private void stance(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		StanceAbility.Ability now = StanceAbility.of(player);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.stance_title"), x + 2, y, w - 4, PowerScreen.COLOR_GOLD);
		y += 12;
		for (StanceAbility.Ability ability : StanceAbility.Ability.values()) {
			boolean in = ability == now, over = UiStyle.over(mouseX, mouseY, x, y, w, 30);
			graphics.fill(x, y, x + w, y + 30, in ? UiStyle.ROW_PICKED : over ? UiStyle.ROW_HOVER : UiStyle.ROW);
			UiStyle.line(graphics, this.font, Component.translatable(ability.key()), x + 4, y + 3, w - 8, in ? UiStyle.GOOD : PowerScreen.COLOR_TEXT);
			UiStyle.wrapped(graphics, this.font, Component.translatable(ability.key() + ".desc"), x + 4, y + 13, w - 8, 2, UiStyle.LINE, PowerScreen.COLOR_DIM, false);
			this.hits.add(new Hit(x, y, w, 30, () -> {
				send(WithinEditor.STANCE, this.kind, 0, ability.ordinal(), List.of());
				player.setAttached(StanceAbility.CHOSEN, ability);
			}, null));
			y += 32;
		}
		UiStyle.line(graphics, this.font, Component.translatable(StanceAbility.chosen(player) == null ? "screen.jaymospowers.within.stance_default"
			: "screen.jaymospowers.within.stance_hint", Component.translatable(StanceAbility.DEFAULT.key())), x + 2, y + 2, w - 4, PowerScreen.COLOR_DIM);
	}

	// ---- the Executions page -----------------------------------------------------------------------------------------------

	private void executions(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		ItemStack sample = WithinEditor.executionSample(player, this.kind);
		Component with = sample.isEmpty() ? Component.translatable("screen.jaymospowers.within.bare_hands") : sample.getHoverName();
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.executions_with", with), x + 2, y, w - 4, PowerScreen.COLOR_GOLD);
		y += 14;
		y = executionRow(graphics, player, sample, WithinEditor.BROKEN, ExecutionPicks.BROKEN, x, y, w, mouseX, mouseY, true);
		y = executionRow(graphics, player, sample, WithinEditor.CLEAVE, ExecutionPicks.CLEAVE, x, y + 6, w, mouseX, mouseY, false);
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.within.hint.executions"), x + 2, y + 6, w - 4, 3, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
	}

	/** One execution's choices as a row of buttons (with "at random" for a broken guard's); returns the y below it. */
	private int executionRow(GuiGraphicsExtractor graphics, LocalPlayer player, ItemStack sample, int place, String what, int x, int y, int w, int mouseX,
		int mouseY, boolean random) {
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.within.execution_" + (place == WithinEditor.CLEAVE ? "cleave" : "broken")),
			x + 2, y, w - 4, PowerScreen.COLOR_TEXT);
		y += 11;
		List<Finishers.Kind> options = ExecutionPicks.options(what, sample);
		Finishers.Kind picked = ExecutionPicks.picked(player, what, sample);
		if (options.size() < 2) {
			Component only = options.isEmpty() ? Component.translatable("screen.jaymospowers.within.execution_none")
				: Component.translatable("screen.jaymospowers.within.execution_only", executionName(options.get(0)));
			UiStyle.line(graphics, this.font, only, x + 6, y + 2, w - 8, PowerScreen.COLOR_DIM);
			return y + 14;
		}
		List<Finishers.@Nullable Kind> choices = new ArrayList<>(options);
		if (random) {
			choices.add(null);
		}
		int bw = (w - (choices.size() - 1) * 4) / choices.size();
		for (int i = 0; i < choices.size(); i++) {
			Finishers.Kind kind = choices.get(i);
			boolean in = kind == null ? picked == null || !options.contains(picked) : kind == picked
				|| !random && picked == null && kind == options.get(0);
			int bx = x + i * (bw + 4);
			boolean over = UiStyle.over(mouseX, mouseY, bx, y, bw, 16);
			Component label = kind == null ? Component.translatable("screen.jaymospowers.within.execution_random") : executionName(kind);
			UiStyle.button(graphics, this.font, bx, y, bw, 16, label, in ? UiStyle.GOOD : UiStyle.ACCENT, over, true);
			this.hits.add(new Hit(bx, y, bw, 16, () -> {
				send(WithinEditor.EXECUTION, this.kind, place, kind == null ? -1 : kind.ordinal(), List.of());
				Map<String, String> all = new HashMap<>(player.getAttachedOrElse(ExecutionPicks.PICKS, Map.of()));
				String key = what + ExecutionPicks.key(sample);
				if (kind == null) {
					all.remove(key);
				} else {
					all.put(key, kind.name());
				}
				player.setAttached(ExecutionPicks.PICKS, Map.copyOf(all));
			}, null));
		}
		return y + 20;
	}

	private static Component executionName(Finishers.Kind kind) {
		return Component.translatable("screen.jaymospowers.within.execution." + kind.name().toLowerCase(Locale.ROOT));
	}
}
