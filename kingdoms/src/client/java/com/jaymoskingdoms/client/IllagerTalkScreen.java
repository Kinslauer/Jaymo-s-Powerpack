package com.jaymoskingdoms.client;

import com.jaymoskingdoms.DialogueCue.Speaker;
import com.jaymoskingdoms.IllagerCard;
import com.jaymoskingdoms.TalkNet;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Talking with an illager ({@link IllagerCard}), laid out like MCA's villager screen as Kingdoms shapes it (Andy,
 * 2026-11-23: "these pillager interactions should look and work just like MCA"). MCA's own screen can't be opened for
 * an illager (it is made for MCA's villagers and asks MCA's server about them), so this one follows it: who they are in
 * tooltip-style lines down the top left (name, what they are, mood, nature, how they take you) with the hearts icon
 * under them (pointing at it shows how many), and the buttons in one column on the right in the dark purple panel
 * ({@code McaButtonColumnMixin}), with MCA's {@code <<} back arrow to its left.
 * <ul>
 * <li>The first page has Talk, Interact and Trade, as MCA's. Talk opens what you can say (their name, a chat, what they
 * want, word of their hold, goodbye); Interact opens Gift, Talk Them Round and buying off the posters.</li>
 * <li>Gift is MCA's gift mode: the buttons go grey, the scroll wheel walks the hotbar, and Enter or the right mouse button
 * gives what you now hold; {@code <<} or Escape leaves gift mode.</li>
 * <li>A parley, the trade list and Talk Them Round's moves stand straight in the column.</li>
 * <li>The screen stays open from one answer to the next, as MCA's does: an answer greys the column until their reply
 * (the next card) comes, which takes its place where you were. An answer that ends the talk (goodbye, a parley's way
 * out, a threat) shuts it, as does a reply that never comes ({@link #WAIT_TICKS}).</li>
 * <li>With MCA in the pack the talk's letterbox camera runs as for a villager ({@link DialogueCinematic}): what they say
 * goes in its box low on the left, and the column comes up once they've finished saying it. Without MCA this screen
 * draws the box itself.</li>
 * <li>(Andy, 2026-11-28) Every line they say is a {@link TypedLine}: a click while it types finishes it, and the column
 * comes up only once it's out and you've clicked on it ("Click to continue" under it till then).</li>
 * </ul>
 * Picks go back as {@link TalkNet.Answer} with the option's place on the card.
 *
 * <p>Andy (2026-12-09, pick s2: illager talk gets "the same trees too"). The column is a wheel as a villager's talk is
 * ({@link TreeWheel}): the first ring's slices are Ask (Talk's questions: their name, a chat, what they want, word of their
 * hold) and Favours (Interact's: Gift, Talk Them Round, the posters; and Trade), with goodbye (Leave) in the middle; a
 * tree with one option shows it in its place. A parley, the trade list and Talk Them Round's moves are Reply's ring, with
 * the way back in the middle. Right click or Backspace goes back a ring (in gift mode right click still gives).
 *
 * <p>Andy (2026-12-17, pick l2): the wheel is a numbered list low in the middle ({@link TalkList}), the same trees and
 * answers, Leave or the way back as its last row, a number key picking a row as a click does; their words go at the top.
 */
final class IllagerTalkScreen extends Screen {
	/** MCA's column: right edge 10 in from the screen's, at least 80 wide, rows from y 10, 21 apart (with our column mixin). */
	static final int RIGHT_GAP = 10, MIN_WIDTH = 80, MAX_WIDTH = 150, LABEL_PAD = 12, TOP = 10, ROW = 21, BUTTON_H = 20;
	/** The panel's margin round the column, the back arrow's size and its gap to the panel. */
	static final int PANEL_PAD = TalkLook.VANILLA ? 5 : 3, ARROW = 20, ARROW_GAP = 2;
	/** MCA's info lines: x, the first line's y, and the step between lines. */
	static final int INFO_X = 10, INFO_Y = 28, INFO_STEP = 17;
	/** MCA's heart icon: where it sits (screen pixels, drawn 1.5 times over) and how far pointing at it reaches. */
	static final int HEART_X = 20, HEART_Y = 120, HEART_HOVER = 24;
	static final float ICON_SCALE = 1.5F;
	/** MCA's red, black and gold hearts in its icon sheet (when MCA is in the pack), and the hearts that make a gold one. */
	static final Identifier MCA_ICONS = Identifier.fromNamespaceAndPath("mca", "textures/gui.png");
	static final int RED_U = 80, BLACK_U = 96, GOLD_U = 112, GOLD_HEARTS = 100;
	/** Without MCA, the game's own hearts. */
	static final Identifier HEART = Identifier.withDefaultNamespace("hud/heart/full"), HEART_BLACK = Identifier.withDefaultNamespace("hud/heart/withered_full"),
		HEART_GOLD = Identifier.withDefaultNamespace("hud/heart/absorbing_full");
	/** Mood colours, spiteful to pleased. */
	static final ChatFormatting[] MOOD_COLORS = {ChatFormatting.RED, ChatFormatting.GOLD, ChatFormatting.WHITE, ChatFormatting.GREEN, ChatFormatting.DARK_GREEN};
	/** How long an answer waits for their reply before the screen shuts (ticks). */
	static final int WAIT_TICKS = 60;
	/** The words box when this screen draws it (no MCA): its margin, width, padding, and gap above the screen's foot. */
	static final int BOX_MARGIN = 10, BOX_WIDTH = 220, BOX_PAD = 6, BOX_FOOT = 40, NAME_COLOR = 0xFFFFD27A;

	private enum Page {
		MAIN, TALK, INTERACT
	}

	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");
	/** A reply that comes for a talk just shut (Escape while it was on its way) doesn't open it again: whose, and until when (ms). */
	static final long SHUT_MS = 3000L;
	private static int shutOn = -1;
	private static long shutUntil;

	private IllagerCard card;
	private Page page = Page.MAIN;
	private boolean gift;
	/** Ticks until a gift asked for goes out, so the hotbar slot scrolled to reaches the server first (-1: none). */
	private int giftIn = -1;
	/** Ticks since an answer went out with no card back yet (-1: not waiting). */
	private int waiting = -1;
	/** Something they said since the last answer, for the box (it stands over the card's own words). */
	private boolean heard;
	/** The words box (when this screen draws it): what was last said, typed out and waiting for its click. */
	private final TypedLine said = new TypedLine();
	private boolean saidSet;
	private Component firstWords;
	/** The column's buttons on this page, for the panel. */
	private final List<AbstractWidget> column = new ArrayList<>();
	/** The wheel: spokes that open a tree (on the first ring), its radius, and what's on it now (option places, or a tree). */
	static final int TREE_ASK = -10, TREE_FAVOURS = -11, LEAVE = -12, RADIUS = 40, SLICES = 48;
	/** The widest a first-ring slice's button is (its label cut past this). */
	static final int SLICE_BUTTON_MAX = 170;
	private List<Integer> spokes = List.of();
	private int hubSpoke = LEAVE;
	private int pointed = TreeWheel.NONE, keyed = TreeWheel.NONE;
	private long openedAt = net.minecraft.util.Util.getMillis(), pickedAt;

	private IllagerTalkScreen(IllagerCard card) {
		super(card.name());
		this.card = card;
		this.firstWords = IllagerWords.resolve(card.words());
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(IllagerCard.TYPE, (card, context) -> {
			if (context.client().gui.screen() instanceof IllagerTalkScreen open && open.card.entityId() == card.entityId()) {
				open.update(card);
			} else if (card.entityId() != shutOn || System.currentTimeMillis() > shutUntil) {
				context.client().gui.setScreen(new IllagerTalkScreen(card));
				if (MCA) {
					// the talk camera, as for a villager, and their first words in its box
					DialogueCinematic.start(context.client(), card.entityId());
					DialogueCinematic.said(card.entityId(), IllagerWords.resolve(card.words()));
				}
			}
		});
	}

	/** Whether this screen is open on {@code entityId}. */
	static boolean with(int entityId) {
		return Minecraft.getInstance().gui.screen() instanceof IllagerTalkScreen open && open.card.entityId() == entityId;
	}

	/** {@code entityId} said {@code text} (SpeechBubbles): if it's the illager this screen is open on, it goes in the words box. */
	static void heard(int entityId, Component text) {
		if (Minecraft.getInstance().gui.screen() instanceof IllagerTalkScreen open && open.card.entityId() == entityId) {
			open.say(text);
			open.heard = true;
		}
	}

	/** The illager this screen is open on (for {@link DialogueCinematic}'s camera). */
	int speaker() {
		return this.card.entityId();
	}

	/** Their next card (their reply to an answer): in this screen's place, on the same page where it can be. */
	private void update(IllagerCard next) {
		boolean wasPaged = paged(this.card);
		this.card = next;
		this.waiting = -1;
		if (!paged(next) || !wasPaged) {
			this.page = Page.MAIN;
			this.gift = false;
		}
		if (!this.heard) {
			this.say(IllagerWords.resolve(next.words()));
			if (MCA) {
				DialogueCinematic.said(next.entityId(), IllagerWords.resolve(next.words()));
			}
		}
		this.heard = false;
		if (MCA) {
			DialogueCinematic.cue(Minecraft.getInstance(), next.entityId(), Speaker.VILLAGER);
		}
		rebuildWidgets();
	}

	/** Whether the card is MCA's pages (Talk, Interact, Trade), not a list standing straight in the column. */
	private static boolean paged(IllagerCard card) {
		for (String slot : card.slots()) {
			if (!slot.equals(IllagerCard.LIST) && !slot.equals(IllagerCard.BACK)) {
				return true;
			}
		}
		return false;
	}

	private boolean any(String... slots) {
		for (String slot : this.card.slots()) {
			for (String s : slots) {
				if (slot.equals(s)) {
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Without MCA: {@code text} in this screen's own box, typed out (the same words again leave it as it is). */
	private void say(Component text) {
		if (MCA) {
			return;
		}
		Component now = this.said.text();
		if (now == null || !now.getString().equals(TalkMarks.parse(text).getString())) {
			// (their murmur under their words, Andy's pick d1)
			this.said.voice(this.minecraft == null || this.minecraft.level == null ? null : this.minecraft.level.getEntity(this.card.entityId()));
			this.said.set(text, this.font, BOX_WIDTH - BOX_PAD * 2);
		}
	}

	/** Whether the column shows: their line is all out and clicked on. */
	private static boolean answersUp(IllagerTalkScreen screen) {
		return MCA ? DialogueCinematic.answersUp() : screen.said.acked();
	}

	@Override
	protected void init() {
		if (!this.saidSet) {
			this.saidSet = true;
			say(this.firstWords);
		}
		this.column.clear();
	}

	/** The options of the card in any of {@code slots}, by their place on it. */
	private List<Integer> inSlots(String... slots) {
		List<Integer> out = new ArrayList<>();
		for (int i = 0; i < this.card.options().size(); i++) {
			for (String slot : slots) {
				if (this.card.slots().get(i).equals(slot)) {
					out.add(i);
				}
			}
		}
		return out;
	}

	/** Goodbye: the option on Talk's page that ends the talk (it stands in the middle as Leave), or -1. */
	private int goodbye() {
		int found = -1;
		for (int i : inSlots(IllagerCard.TALK)) {
			if (this.card.ends().get(i)) {
				found = i;
			}
		}
		return found;
	}

	/** What a tree's ring holds: Ask, Talk's questions less goodbye; Favours, Gift, Interact's and the main page's (Trade). */
	private List<Integer> tree(Page page) {
		if (page == Page.TALK) {
			List<Integer> out = inSlots(IllagerCard.TALK);
			out.remove(Integer.valueOf(goodbye()));
			return out;
		}
		List<Integer> out = inSlots(IllagerCard.GIFT, IllagerCard.INTERACT);
		out.addAll(inSlots(IllagerCard.MAIN));
		return out;
	}

	/** The spokes on the wheel now, and what stands in the middle ({@link #hubSpoke}). */
	private List<Integer> ring() {
		List<Integer> out = new ArrayList<>();
		if (!paged(this.card)) {
			// a parley, the trade list, the moves: Reply's ring, the way back (or Leave) in the middle
			this.hubSpoke = LEAVE;
			for (int i = 0; i < this.card.options().size(); i++) {
				if (this.card.slots().get(i).equals(IllagerCard.BACK)) {
					this.hubSpoke = i;
				} else {
					out.add(i);
				}
			}
			return out;
		}
		if (this.page != Page.MAIN) {
			List<Integer> in = tree(this.page);
			if (in.size() >= 2) {
				this.hubSpoke = TREE_ASK - 100;
				return in;
			}
			this.page = Page.MAIN;
		}
		int bye = goodbye();
		this.hubSpoke = bye >= 0 ? bye : LEAVE;
		List<Integer> ask = tree(Page.TALK), favours = tree(Page.INTERACT);
		if (ask.size() == 1) {
			out.add(ask.getFirst());
		} else if (ask.size() > 1) {
			out.add(TREE_ASK);
		}
		if (favours.size() == 1) {
			out.add(favours.getFirst());
		} else if (favours.size() > 1) {
			out.add(TREE_FAVOURS);
		}
		return out;
	}

	/** The first ring is showing (slices), not a tree's ring or a list. */
	private boolean sliced() {
		return paged(this.card) && this.page == Page.MAIN;
	}

	private Component labelOf(int spoke) {
		return switch (spoke) {
			case TREE_ASK -> Component.translatable("gui.jaymoskingdoms.talk.tree.ask");
			case TREE_FAVOURS -> Component.translatable("gui.jaymoskingdoms.talk.tree.favours");
			case LEAVE -> Component.translatable("gui.jaymoskingdoms.talk.leave");
			case TREE_ASK - 100 -> Component.translatable("gui.jaymoskingdoms.talk.back");
			default -> spoke >= 0 && this.card.slots().get(spoke).equals(IllagerCard.BACK) ? Component.translatable("gui.jaymoskingdoms.talk.back")
				: spoke >= 0 && spoke == goodbye() ? Component.translatable("gui.jaymoskingdoms.talk.leave") : this.card.options().get(spoke);
		};
	}

	/** A tree's one word, by its colour ({@link #accentOf}): Ask, Favours or Reply. */
	private static Component treeWord(int accent) {
		return Component.translatable("gui.jaymoskingdoms.talk.tree." + (accent == TreeWheel.ASK ? "ask" : accent == TreeWheel.FAVOURS ? "favours" : "reply"));
	}

	private int accentOf(int spoke) {
		if (spoke == TREE_ASK || spoke >= 0 && this.card.slots().get(spoke).equals(IllagerCard.TALK)) {
			return TreeWheel.ASK;
		}
		if (spoke == TREE_FAVOURS || spoke >= 0 && !this.card.slots().get(spoke).equals(IllagerCard.LIST)) {
			return TreeWheel.FAVOURS;
		}
		return TreeWheel.REPLY;
	}

	/** A spoke (or the middle) taken. */
	private void take(int spoke) {
		if (this.waiting >= 0 || this.gift) {
			return;
		}
		this.pickedAt = net.minecraft.util.Util.getMillis();
		if (spoke == LEAVE) {
			onClose();
		} else if (spoke == TREE_ASK) {
			turn(Page.TALK);
		} else if (spoke == TREE_FAVOURS) {
			turn(Page.INTERACT);
		} else if (spoke == TREE_ASK - 100) {
			back();
		} else if (spoke >= 0 && this.card.enabled().get(spoke)) {
			if (this.card.slots().get(spoke).equals(IllagerCard.GIFT)) {
				this.gift = true;
				rebuildWidgets();
			} else {
				pick(spoke);
			}
		}
	}

	/** Back a ring (a tree to the first ring, gift mode to the talk); false when there's nowhere back to go. */
	private boolean back() {
		if (this.gift) {
			this.gift = false;
			rebuildWidgets();
			return true;
		}
		if (paged(this.card) && this.page != Page.MAIN) {
			turn(Page.MAIN);
			return true;
		}
		return false;
	}

	/**
	 * The answers as a numbered list low in the middle, once their line is out (Andy's pick l2, 2026-12-17; dimmed in gift
	 * mode or while their answer is on its way). The first list is the trees, Ask and Favours, in their colours (a tree with
	 * one answer shows it whole in its place); Leave, or the way back, is the last row.
	 */
	private void list(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		List<Integer> now = ring();
		if (!now.equals(this.spokes)) {
			this.spokes = now;
			this.openedAt = net.minecraft.util.Util.getMillis();
		}
		boolean still = this.gift || this.waiting >= 0;
		boolean pressed = net.minecraft.util.Util.getMillis() - this.pickedAt < TreeWheel.PICK_MS;
		boolean first = sliced();
		int ringAccent = !paged(this.card) ? TreeWheel.REPLY : this.page == Page.TALK ? TreeWheel.ASK : TreeWheel.FAVOURS;
		List<TalkList.Entry> entries = new ArrayList<>();
		for (int spoke : now) {
			boolean tree = spoke == TREE_ASK || spoke == TREE_FAVOURS;
			int accent = first ? accentOf(spoke) : 0;
			String label = (tree ? treeWord(accentOf(spoke)) : labelOf(spoke)).getString();
			entries.add(new TalkList.Entry(label, first ? accent : tree ? ringAccent : 0, tree, still || spoke >= 0 && !this.card.enabled().get(spoke)));
		}
		int at = TalkList.draw(g, this.font, this.width, this.height, entries, labelOf(this.hubSpoke), TreeWheel.PLAIN, null, mouseX, mouseY,
			pressed ? this.keyed : -1, this.openedAt, pressed);
		this.pointed = still ? TreeWheel.NONE : at;
	}

	/** The card's answers in {@code slot}, as buttons. */
	private List<Button> slotted(String slot) {
		List<Button> list = new ArrayList<>();
		for (int i = 0; i < this.card.options().size(); i++) {
			if (this.card.slots().get(i).equals(slot)) {
				list.add(answer(this.card.options().get(i), i));
			}
		}
		return list;
	}

	private Button answer(Component label, int option) {
		Button b = Button.builder(label, btn -> pick(option)).build();
		b.active = this.card.enabled().get(option);
		return b;
	}

	private void turn(Page to) {
		this.page = to;
		rebuildWidgets();
	}

	/** Answers with option {@code option}: the column greys until their reply, or the screen shuts if it ends the talk. */
	private void pick(int option) {
		ClientPlayNetworking.send(new TalkNet.Answer(this.card.entityId(), option));
		this.heard = false;
		boolean ends = this.card.ends().get(option);
		// (no camera hold after a parley's way out or a threat: lost, they come for you at once)
		if (MCA && !(ends && !paged(this.card))) {
			DialogueCinematic.cue(Minecraft.getInstance(), this.card.entityId(), Speaker.PLAYER);
		}
		if (ends) {
			shut();
			return;
		}
		this.waiting = 0;
		rebuildWidgets();
	}

	/** In gift mode: give what's held, once the hotbar slot has gone to the server (it goes on the game's tick). */
	private void give() {
		if (this.giftIn < 0) {
			this.giftIn = 2;
		}
	}

	private void giveNow() {
		Player self = Minecraft.getInstance().player;
		if (self == null || self.getMainHandItem().isEmpty() || this.waiting >= 0) {
			return;
		}
		for (int i = 0; i < this.card.slots().size(); i++) {
			if (this.card.slots().get(i).equals(IllagerCard.GIFT)) {
				pick(i);
				return;
			}
		}
	}

	@Override
	public void tick() {
		if (!MCA) {
			this.said.tick();
		}
		if (this.giftIn >= 0 && --this.giftIn < 0) {
			giveNow();
		}
		if (this.waiting >= 0 && ++this.waiting > WAIT_TICKS) {
			shut();
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		// (as MCA's: the scroll wheel walks the hotbar, so a gift can be picked with the screen up)
		Player self = Minecraft.getInstance().player;
		if (self != null && dy != 0.0) {
			this.giftIn = this.giftIn >= 0 ? 2 : -1; // (a gift on its way waits for the new slot)
			int slot = self.getInventory().getSelectedSlot();
			self.getInventory().setSelectedSlot(dy < 0.0 ? (slot + 1) % 9 : (slot + 8) % 9);
		}
		return super.mouseScrolled(x, y, dx, dy);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// (a click on their line, while it types or waits to be read, is for the line)
		if (!this.gift && (MCA ? DialogueCinematic.click() : this.said.click())) {
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (this.gift && event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			give();
			return true;
		}
		if (!answersUp(this)) {
			return false;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			return back();
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			// (Andy 2026-12-25: mistaken clicks) a list only just up, or just turned, takes no click yet
			if (TalkList.over(event.x(), event.y()) && !TalkList.settled(this.openedAt)) {
				return true;
			}
			return choose(this.pointed);
		}
		return false;
	}

	/** Takes row {@code row} of the list (or the last row's Leave or way back, {@link TreeWheel#HUB}), by click or number key. */
	private boolean choose(int row) {
		if (row == TalkList.MORE) {
			return TalkList.more();
		}
		if (row == TreeWheel.HUB) {
			this.keyed = row;
			take(this.hubSpoke);
			return true;
		}
		if (row >= 0 && row < this.spokes.size()) {
			this.keyed = row;
			take(this.spokes.get(row));
			return true;
		}
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.gift && event.key() == InputConstants.KEY_ESCAPE) {
			this.gift = false;
			rebuildWidgets();
			return true;
		}
		if (event.key() == InputConstants.KEY_BACKSPACE && back()) {
			return true;
		}
		if (!this.gift && this.waiting < 0 && answersUp(this)) {
			int row = TalkList.key(event.key(), this.spokes.size(), true);
			if (row != TreeWheel.NONE) {
				return choose(row);
			}
		}
		if (this.gift && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			give();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		if (this.waiting < 0) {
			// (no answer on its way: tell them you've gone; one on its way already closed the menu)
			ClientPlayNetworking.send(new TalkNet.Answer(this.card.entityId(), -1));
		}
		shut();
	}

	private void shut() {
		if (this.waiting >= 0) {
			shutOn = this.card.entityId();
			shutUntil = System.currentTimeMillis() + SHUT_MS;
		}
		super.onClose();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// (none, as MCA's: the world and the one you're talking to stay in view)
	}

	/** Whether the list was up last frame. */
	private boolean listUp;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// the column comes up once they've finished saying their line (DialogueCinematic), as on a villager's screen
		boolean up = answersUp(this);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		this.pointed = TreeWheel.NONE;
		if (up && !this.listUp) {
			// (back after their line: a list just up again, Andy 2026-12-25, takes no click for a moment, TalkList#settled)
			this.openedAt = net.minecraft.util.Util.getMillis();
		}
		this.listUp = up;
		if (up) {
			list(graphics, mouseX, mouseY);
		}
		info(graphics);
		hearts(graphics, mouseX, mouseY);
		if (!MCA) {
			box(graphics, a);
		}
	}

	/** The panel behind {@code column} (not the back arrow), in the talk look ({@link TalkLook}), as {@code McaButtonColumnMixin} draws MCA's. */
	static void panel(GuiGraphicsExtractor g, List<AbstractWidget> column) {
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
		for (AbstractWidget w : column) {
			if (w.getWidth() > ARROW) {
				x0 = Math.min(x0, w.getX());
				y0 = Math.min(y0, w.getY());
				x1 = Math.max(x1, w.getRight());
				y1 = Math.max(y1, w.getBottom());
			}
		}
		if (x0 > x1) {
			return;
		}
		x0 -= PANEL_PAD;
		y0 -= PANEL_PAD;
		x1 += PANEL_PAD;
		y1 += PANEL_PAD;
		TalkLook.box(g, x0, y0, x1, y1);
	}

	/** MCA's lines down the top left: name (in gift mode, how to give and what you hold), what they are, mood, nature, regard. */
	private void info(GuiGraphicsExtractor g) {
		List<Component> lines = new ArrayList<>();
		if (this.gift) {
			lines.add(Component.translatable("illager_talk.jaymoskingdoms.screen.give"));
			Player self = Minecraft.getInstance().player;
			ItemStack held = self == null ? ItemStack.EMPTY : self.getMainHandItem();
			lines.add(held.isEmpty() ? Component.translatable("illager_talk.jaymoskingdoms.screen.holding_none")
				: Component.translatable("illager_talk.jaymoskingdoms.screen.holding", held.getHoverName()));
		} else {
			lines.add(IntroNames.hide(this.card.name()));
			if (!this.card.kind().getString().equals(this.card.name().getString())) {
				lines.add(this.card.kind());
			}
		}
		int step = Math.max(0, Math.min(MOOD_COLORS.length - 1, this.card.moodStep()));
		lines.add(Component.translatable("illager_talk.jaymoskingdoms.screen.mood", this.card.mood()).withStyle(MOOD_COLORS[step]));
		lines.add(Component.translatable("illager_talk.jaymoskingdoms.screen.nature", this.card.nature()).withStyle(ChatFormatting.WHITE));
		lines.add(Component.translatable("illager_talk.jaymoskingdoms.screen.attitude", this.card.attitude()).withStyle(ChatFormatting.WHITE));
		int y = INFO_Y;
		for (Component line : lines) {
			tooltip(g, List.of(line), INFO_X, y);
			y += INFO_STEP;
		}
	}

	/** MCA's heart: red, black when they bear you ill will, gold at the most; pointing at it shows how many. */
	private void hearts(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int hearts = this.card.hearts();
		if (MCA) {
			g.pose().pushMatrix();
			g.pose().scale(ICON_SCALE, ICON_SCALE);
			g.blit(RenderPipelines.GUI_TEXTURED, MCA_ICONS, (int) (HEART_X / ICON_SCALE), (int) (HEART_Y / ICON_SCALE),
				hearts < 0 ? BLACK_U : hearts >= GOLD_HEARTS ? GOLD_U : RED_U, 0, 16, 16, 256, 256);
			g.pose().popMatrix();
		} else {
			g.blitSprite(RenderPipelines.GUI_TEXTURED, hearts < 0 ? HEART_BLACK : hearts >= GOLD_HEARTS ? HEART_GOLD : HEART, HEART_X, HEART_Y, 18, 18);
		}
		if (mouseX > HEART_X && mouseX < HEART_X + HEART_HOVER && mouseY > HEART_Y && mouseY < HEART_Y + HEART_HOVER) {
			tooltip(g, List.of(Component.translatable("illager_talk.jaymoskingdoms.screen.hearts", hearts)), HEART_X + 16, HEART_Y + 20);
		}
	}

	/** A tooltip-style label at {@code x, y}, as MCA draws its lines. */
	private void tooltip(GuiGraphicsExtractor g, List<Component> text, int x, int y) {
		List<ClientTooltipComponent> parts = new ArrayList<>();
		for (Component c : text) {
			parts.add(ClientTooltipComponent.create(c.getVisualOrderText()));
		}
		g.tooltip(this.font, parts, x, y, DefaultTooltipPositioner.INSTANCE, null, false);
	}

	/** Without MCA (no talk camera): their name and last words in a box at the top in the middle, as the camera's box. */
	private void box(GuiGraphicsExtractor g, float partial) {
		this.said.drawTop(g, this.font, IntroNames.hide(this.card.name()), NAME_COLOR, partial, this.width / 2, BOX_MARGIN);
	}
}
