package com.jaymoskingdoms.client;

import com.jaymoskingdoms.AskTopics;
import com.jaymoskingdoms.DialogueCue.Speaker;
import com.jaymoskingdoms.SaidLines;
import com.jaymoskingdoms.TalkNet;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Answering someone who came over to ask you something ({@code Approaches}), and every other question put to you with a
 * {@link TalkNet.Ask} (a witness to your crime, a guard's fine, a teacher, a helmsman...): what they said, and an answer per
 * button (greyed out when you can't: no coin for the fine, no food to give). The server does the rest. It never opens by
 * itself: the question comes as a hail over their head, and this opens when you right click them ({@link AskHails}).
 *
 * <p>Andy (2026-11-28): "i dont want to see this yellow gui anymore, especially after a crime, you should have to handle
 * everything through talk." There is no card: it is a talk, as MCA's with a villager is. The talk camera runs on them
 * ({@link DialogueCinematic}, with MCA in the pack), what they say goes in its box low on the left a few letters a tick,
 * and the answers stand in the dark purple column on the right, as on an illager's talk ({@link IllagerTalkScreen}),
 * once their line is out and you've clicked on it ({@link TypedLine}). The answer you pick is what you say on camera,
 * then their reply. Without MCA this screen draws the box itself.
 *
 * <p>A talk that can be asked anything ({@link AskTopics}) also has a box to type a question in under the answers (Enter
 * asks it); its follow-up questions are on the wheel with the rest.
 *
 * <p>Andy (2026-12-09, pick s1): the answers leave the column and go on a wheel as the talk's do ({@link TreeWheel}): they
 * are Reply's ring (the only tree here, so it opens straight into it), with Leave in the middle; past {@link #PER_RING}
 * the last spoke is More... and right click or Backspace comes back. Pointing at one shows the line you'd say for it.
 *
 * <p>Andy (2026-12-17, pick l2): the wheel is a numbered list low in the middle ({@link TalkList}), Leave its last row, a
 * number key picking a row as a click does; their words (without MCA, this screen's own box) at the top.
 *
 * <p>Andy (2026-12-25, picks q1 and r1): "Say that again?" is the last row before Leave: they say their words again, every
 * line of them, and the answers come back once you've read them. An answer that turns them down (refuse, decline, deny)
 * is shown in red ({@link #refusal}).
 */
final class TalkScreen extends Screen {
	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");
	/** The type box's width (the column is at least this wide when there is one). */
	static final int BOX_W = 160;

	private final TalkNet.Ask ask;
	private boolean answered, begun;
	/** (AskTopics) This talk takes a typed question. */
	private final boolean typed;
	private @org.jspecify.annotations.Nullable EditBox box;
	/** Without MCA (no talk camera): their line in this screen's own box. */
	private final TypedLine line = new TypedLine();
	/** Without MCA: their lines still to come after the one in the box, each up once the one before is clicked on. */
	private final java.util.ArrayDeque<Component> rest = new java.util.ArrayDeque<>();
	/** The type box, shown once their line is out and read. */
	private final List<AbstractWidget> column = new ArrayList<>();
	/** Most rows in the list at once (Leave's number key is then 0); where the shown ones start; the row pointed at; when the list came up and a pick was made (ms). */
	static final int PER_RING = TalkList.PER_PAGE + 1, MORE = -3;
	private int from;
	private int pointed = TreeWheel.NONE, keyed = TreeWheel.NONE;
	private List<Integer> spokes = List.of();
	private long openedAt = net.minecraft.util.Util.getMillis(), pickedAt;
	/** The next talk from this entity takes typing ({@link AskTopics.Typable}). */
	private static int typableId = -1;

	/** When you turned back to the other answers (ms; 0: you haven't): the box stays, its rows dead, till they come. */
	private long turnedAt;
	/** How long the box waits for them (ms) before the talk is given up. */
	private static final long TURNS_MS = AskHails.GOES_ON_MS;
	/** The last lines anyone said in the box and who, for Say that again on a list that came up with nothing said. */
	private static List<Component> lastSaid = List.of();
	private static int lastSaidBy = -1;

	private TalkScreen(TalkNet.Ask ask) {
		super(IntroNames.hide(ask.speaker()));
		// (an illager's words, as far as you know their tongue: IllagerWords; one you haven't met goes by what they are: IntroNames)
		List<Component> more = new ArrayList<>();
		for (Component line : ask.more()) {
			more.add(IllagerWords.resolve(line));
		}
		this.ask = new TalkNet.Ask(ask.entityId(), IntroNames.hide(ask.speaker()), IllagerWords.resolve(ask.words()), ask.options(), ask.enabled(),
			more);
		if (!this.ask.silent()) {
			lastSaid = this.ask.lines();
			lastSaidBy = ask.entityId();
		}
		this.typed = ask.entityId() == typableId;
		if (this.typed) {
			typableId = -1;
		}
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(AskTopics.Typable.TYPE, (payload, context) -> typableId = payload.entityId());
	}

	/**
	 * The talk box on a question that waits on you as a hail ({@link AskHails}): opened only when you right click them, never
	 * by itself (Andy, 2026-12-02).
	 */
	static void open(TalkNet.Ask ask) {
		AskHails.taken(ask.entityId());
		Minecraft.getInstance().gui.setScreen(new TalkScreen(ask));
	}

	/** Whether this box waits on {@code entityId}'s other answers. */
	boolean turning(int entityId) {
		return this.turnedAt != 0L && this.ask.entityId() == entityId;
	}

	/** Who this talk is with (their entity id). */
	int entityId() {
		return this.ask.entityId();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		if (!this.begun) {
			this.begun = true;
			if (MCA) {
				// the talk camera on them, and their words in its box (a talk with them already on keeps its camera)
				// (each of their lines in turn, clicked through: no "Go on." between them, Andy 2026-12-08)
				DialogueCinematic.start(Minecraft.getInstance(), this.ask.entityId());
				if (!this.ask.silent()) {
					DialogueCinematic.saidAll(this.ask.entityId(), this.ask.lines());
				}
			} else if (!this.ask.silent()) {
				// (their murmur under their words, Andy's pick d1)
				this.line.voice(this.minecraft == null || this.minecraft.level == null ? null : this.minecraft.level.getEntity(this.ask.entityId()));
				this.line.set(this.ask.words(), this.font, IllagerTalkScreen.BOX_WIDTH - IllagerTalkScreen.BOX_PAD * 2);
				this.rest.addAll(this.ask.more());
			}
		}
		this.column.clear();
		if (this.typed) {
			int wide = BOX_W;
			int right = this.width - IllagerTalkScreen.RIGHT_GAP;
			this.box = new EditBox(this.font, right - wide, this.height - IllagerTalkScreen.BOX_FOOT - IllagerTalkScreen.BUTTON_H, wide,
				IllagerTalkScreen.BUTTON_H, Component.translatable("talk.jaymoskingdoms.ask.box"));
			this.box.setMaxLength(AskTopics.LONGEST);
			this.box.setHint(Component.translatable("talk.jaymoskingdoms.ask.box"));
			addRenderableWidget(this.box);
			this.column.add(this.box);
		}
	}

	/** Say that again: the row after the answers (a spoke number past theirs). */
	private int again() {
		return this.ask.options().size();
	}

	/**
	 * (Andy's pick q1, 2026-12-25) Whether answer {@code spoke} turns them down: its words' key says refuse, decline, deny,
	 * reject or spurn (or "never" as a whole word of it), as the tax collector's "Turn the collector away" does. Shown in red.
	 */
	private boolean refusal(int spoke) {
		if (spoke < 0 || spoke >= this.ask.options().size()
			|| !(this.ask.options().get(spoke).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc)) {
			return false;
		}
		String key = tc.getKey().toLowerCase(java.util.Locale.ROOT);
		return REFUSAL.matcher(key).find();
	}

	private static final java.util.regex.Pattern REFUSAL = java.util.regex.Pattern.compile("(refuse|decline|deny|reject|spurn)|\\.never(\\.|$)");

	/** The spokes shown now: the answers from {@link #from}, with More... to the rest when they don't all fit. */
	private List<Integer> shown() {
		// (Andy's pick r1) the answers, then Say that again
		int n = this.ask.options().size() + 1;
		List<Integer> out = new ArrayList<>();
		if (n <= PER_RING) {
			for (int i = 0; i < n; i++) {
				out.add(i);
			}
			return out;
		}
		int start = Math.min(this.from, n - 1);
		for (int i = start; i < Math.min(n, start + PER_RING - 1); i++) {
			out.add(i);
		}
		out.add(MORE);
		return out;
	}

	private Component labelOf(int spoke) {
		return spoke == MORE ? Component.translatable("gui.jaymoskingdoms.talk.more")
			: spoke == again() ? Component.translatable("dialogue.main." + com.jaymoskingdoms.Replies.answer(com.jaymoskingdoms.Replies.AGAIN))
			: this.ask.options().get(spoke);
	}

	/** Whether the answers show: their line is all out and you've clicked on it. */
	private boolean answersUp() {
		return MCA ? DialogueCinematic.answersUp() : (this.ask.silent() || this.line.acked()) && this.rest.isEmpty();
	}

	/** A click (or Space) on their line: all of it at once while it types, else acknowledged. */
	private boolean clickLine() {
		if (MCA) {
			return DialogueCinematic.click();
		}
		if (!this.line.click()) {
			return false;
		}
		if (this.line.acked() && !this.rest.isEmpty()) {
			// (read: their next line comes up)
			this.line.set(this.rest.poll(), this.font, IllagerTalkScreen.BOX_WIDTH - IllagerTalkScreen.BOX_PAD * 2);
		}
		return true;
	}

	@Override
	public void tick() {
		if (this.turnedAt != 0L && net.minecraft.util.Util.getMillis() - this.turnedAt > TURNS_MS) {
			onClose();
			return;
		}
		if (!MCA) {
			this.line.tick();
		}
		if (this.box != null && answersUp() && getFocused() == null) {
			setFocused(this.box);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (clickLine()) {
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (!answersUp()) {
			return false;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			return back();
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return false;
		}
		// (Andy 2026-12-25: mistaken clicks) a list only just up, or just turned, takes no click yet
		if (TalkList.over(event.x(), event.y()) && !TalkList.settled(this.openedAt)) {
			return true;
		}
		return choose(this.pointed);
	}

	/** Picks row {@code row} of the list (or Leave, {@link TreeWheel#HUB}), by click or number key. */
	private boolean choose(int row) {
		if (this.turnedAt != 0L && row != TreeWheel.HUB) {
			return true;
		}
		if (row == TalkList.MORE) {
			return TalkList.more();
		}
		if (row == TreeWheel.HUB) {
			// (Leave, in the middle: the talk ends, unanswered)
			onClose();
			return true;
		}
		if (row < 0 || row >= this.spokes.size()) {
			return false;
		}
		this.keyed = row;
		int spoke = this.spokes.get(row);
		if (spoke == MORE) {
			this.from += PER_RING - 1;
			if (this.from >= this.ask.options().size() + 1) {
				this.from = 0;
			}
			this.openedAt = net.minecraft.util.Util.getMillis();
			click(1.35F);
			return true;
		}
		this.pickedAt = net.minecraft.util.Util.getMillis();
		if (spoke == again()) {
			sayAgain();
			return true;
		}
		if (!this.ask.enabled().get(spoke)) {
			return true;
		}
		pick(spoke);
		return true;
	}

	/**
	 * (Andy's picks r1, r2) Say that again: you ask (in words of your own, a new way each time), and they say every line of
	 * theirs again, word for word; the answers come back once you've read them. Nothing goes to the server: the question
	 * still waits on your answer.
	 */
	/** When Say that again was last picked on a question screen (game time), for the sigh on the next. */
	private static long againAt = Long.MIN_VALUE;
	private static int againId = -1;

	private void sayAgain() {
		// (Andy's pick r2) asked again within a short while, a sharp one sighs first ("I said...")
		Minecraft mc = Minecraft.getInstance();
		long now = mc.level == null ? 0L : mc.level.getGameTime();
		boolean row = againId == this.ask.entityId() && now >= againAt && now - againAt <= com.jaymoskingdoms.Replies.AGAIN_ROW;
		againAt = now;
		againId = this.ask.entityId();
		List<Component> lines = new ArrayList<>(!this.ask.silent() ? this.ask.lines() : lastSaidBy == this.ask.entityId() ? lastSaid : List.of());
		if (lines.isEmpty()) {
			return;
		}
		if (row && !lines.isEmpty() && mc.level != null && mc.level.getEntity(this.ask.entityId()) instanceof net.minecraft.world.entity.LivingEntity who
			&& "sharp".equals(com.jaymoskingdoms.RefusalHints.toneOf(who))) {
			lines.set(0, Component.translatable(com.jaymoskingdoms.Replies.AGAIN_SIGH + (int) Math.floorMod(now, 2L),
				com.jaymoskingdoms.Replies.unwrapAgain(lines.get(0))));
		}
		if (MCA) {
			Minecraft minecraft = mc;
			Component mine = TalkWheel.line(com.jaymoskingdoms.Replies.answer(com.jaymoskingdoms.Replies.AGAIN));
			DialogueCinematic.mine(mine != null ? mine : labelOf(again()));
			DialogueCinematic.cue(minecraft, this.ask.entityId(), Speaker.PLAYER);
			// (their turn once your line has had its moment)
			DialogueCinematic.cue(minecraft, this.ask.entityId(), Speaker.VILLAGER);
			DialogueCinematic.saidAll(this.ask.entityId(), lines);
		} else {
			this.line.set(lines.getFirst(), this.font, IllagerTalkScreen.BOX_WIDTH - IllagerTalkScreen.BOX_PAD * 2);
			this.rest.clear();
			this.rest.addAll(lines.subList(1, lines.size()));
		}
		this.from = 0;
	}

	/** Back from More...'s next answers to the first (right click, Backspace). */
	private boolean back() {
		if (this.from == 0) {
			return false;
		}
		this.from = Math.max(0, this.from - (PER_RING - 1));
		this.openedAt = net.minecraft.util.Util.getMillis();
		click(1.35F);
		return true;
	}

	private static void click(float pitch) {
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
			net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.3F));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = this.box != null && this.box.isFocused() && this.box.visible;
		if (!typing && event.key() == InputConstants.KEY_SPACE && clickLine()) {
			return true;
		}
		if (!typing && event.key() == InputConstants.KEY_BACKSPACE && back()) {
			return true;
		}
		if (!typing && answersUp()) {
			int row = TalkList.key(event.key(), this.spokes.size(), true);
			if (row != TreeWheel.NONE) {
				return choose(row);
			}
		}
		if (typing && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			String text = this.box.getValue().strip();
			if (!text.isEmpty()) {
				// the answer comes back as a new talk, which takes this one's place
				ClientPlayNetworking.send(new AskTopics.Typed(this.ask.entityId(), text));
				this.box.setValue("");
			}
			return true;
		}
		return super.keyPressed(event);
	}

	private void pick(int option) {
		this.answered = true;
		if (SaidLines.turnsBack(this.ask.options().get(option))) {
			// (Andy: "It shouldnt say 'ask something else' when i click that option, it should just show my other talk options")
			this.turnedAt = net.minecraft.util.Util.getMillis();
			ClientPlayNetworking.send(new TalkNet.Answer(this.ask.entityId(), option));
			AskHails.answeredInBox(this.ask.entityId());
			return;
		}
		if (MCA) {
			// what you picked, said in a line of its own (SaidLines; Andy 2026-12-09: "the player should always actually say
			// something different than what is written"), then their reply (DialogueCinematic)
			Component said = SaidLines.of(this.ask.options().get(option));
			DialogueCinematic.mine(said != null ? said : this.ask.options().get(option));
			DialogueCinematic.cue(Minecraft.getInstance(), this.ask.entityId(), Speaker.PLAYER);
		}
		ClientPlayNetworking.send(new TalkNet.Answer(this.ask.entityId(), option));
		AskHails.answeredInBox(this.ask.entityId());
		super.onClose();
	}

	/**
	 * (Andy 2026-12-10) A cut from outside shuts this box ({@link DialogueCinematic#broken}): its question is held for when
	 * they come back to it ({@link AskHails#hold}), not answered as left.
	 */
	void cutOff() {
		this.answered = true;
		AskHails.hold(this.ask);
		super.onClose();
	}

	@Override
	public void onClose() {
		if (!this.answered) {
			ClientPlayNetworking.send(new TalkNet.Answer(this.ask.entityId(), -1));
			if (MCA) {
				// (Andy, 2026-12-09: "Esc or Leave always ends the talk at once") shut unanswered, the talk is over, even one
				// this box was opened from: no waiting on a reply that isn't coming
				DialogueCinematic.left();
			}
		} else if (this.turnedAt != 0L) {
			AskHails.leftBox(this.ask.entityId());
			if (MCA) {
				DialogueCinematic.left();
			}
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
		boolean up = answersUp();
		for (AbstractWidget w : this.column) {
			w.visible = up;
		}
		this.pointed = TreeWheel.NONE;
		if (up && !this.listUp) {
			// (back after their line: a list just up again, Andy 2026-12-25, takes no click for a moment, TalkList#settled)
			this.openedAt = net.minecraft.util.Util.getMillis();
		}
		this.listUp = up;
		if (up) {
			list(graphics, mouseX, mouseY);
			if (this.box != null) {
				// (the type box over the list, its right edge on the list's: Andy's pick t1, the list on the right)
				this.box.setPosition(Math.max(2, TalkList.right() - this.box.getWidth()), TalkList.top() - TalkList.GAP - IllagerTalkScreen.BUTTON_H);
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (!MCA) {
			this.line.drawTop(graphics, this.font, this.title, IllagerTalkScreen.NAME_COLOR, a, this.width / 2, IllagerTalkScreen.BOX_MARGIN);
		}
	}

	/**
	 * The answers as a numbered list, Leave its last row. (Andy 2026-12-11) Nothing for the one pointed at: your words show
	 * only when you say them.
	 */
	private void list(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<Integer> now = shown();
		if (!now.equals(this.spokes)) {
			this.spokes = now;
			this.openedAt = net.minecraft.util.Util.getMillis();
		}
		List<TalkList.Entry> entries = new ArrayList<>();
		for (int spoke : now) {
			boolean answer = spoke != MORE && spoke != again();
			entries.add(new TalkList.Entry(labelOf(spoke).getString(), refusal(spoke) ? TreeWheel.NO : 0, spoke == MORE,
				answer && !this.ask.enabled().get(spoke)));
		}
		boolean pressed = net.minecraft.util.Util.getMillis() - this.pickedAt < TreeWheel.PICK_MS;
		this.pointed = TalkList.draw(graphics, this.font, this.width, this.height, entries, Component.translatable("gui.jaymoskingdoms.talk.leave"),
			TreeWheel.PLAIN, null, mouseX, mouseY, pressed ? this.keyed : -1, this.openedAt, pressed);
	}
}
