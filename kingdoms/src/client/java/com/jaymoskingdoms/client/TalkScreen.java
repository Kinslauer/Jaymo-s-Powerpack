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
	/** Most spokes on the wheel at once; where the shown ones start; the spoke pointed at; when the ring came up and a pick was made (ms). */
	static final int PER_RING = 8, RADIUS = 40, MORE = -3;
	private int from;
	private int pointed = TreeWheel.NONE;
	private List<Integer> spokes = List.of();
	private long openedAt = net.minecraft.util.Util.getMillis(), pickedAt;
	/** The next talk from this entity takes typing ({@link AskTopics.Typable}). */
	private static int typableId = -1;

	private TalkScreen(TalkNet.Ask ask) {
		super(IntroNames.hide(ask.speaker()));
		// (an illager's words, as far as you know their tongue: IllagerWords; one you haven't met goes by what they are: IntroNames)
		List<Component> more = new ArrayList<>();
		for (Component line : ask.more()) {
			more.add(IllagerWords.resolve(line));
		}
		this.ask = new TalkNet.Ask(ask.entityId(), IntroNames.hide(ask.speaker()), IllagerWords.resolve(ask.words()), ask.options(), ask.enabled(),
			more);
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
				DialogueCinematic.saidAll(this.ask.entityId(), this.ask.lines());
			} else {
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

	/** The spokes shown now: the answers from {@link #from}, with More... to the rest when they don't all fit. */
	private List<Integer> shown() {
		int n = this.ask.options().size();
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
		return spoke == MORE ? Component.translatable("gui.jaymoskingdoms.talk.more") : this.ask.options().get(spoke);
	}

	/** Whether the answers show: their line is all out and you've clicked on it. */
	private boolean answersUp() {
		return MCA ? DialogueCinematic.answersUp() : this.line.acked() && this.rest.isEmpty();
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
		if (this.pointed == TreeWheel.HUB) {
			// (Leave, in the middle: the talk ends, unanswered)
			onClose();
			return true;
		}
		if (this.pointed < 0 || this.pointed >= this.spokes.size()) {
			return false;
		}
		int spoke = this.spokes.get(this.pointed);
		if (spoke == MORE) {
			this.from += PER_RING - 1;
			if (this.from >= this.ask.options().size()) {
				this.from = 0;
			}
			this.openedAt = net.minecraft.util.Util.getMillis();
			click(1.35F);
			return true;
		}
		if (!this.ask.enabled().get(spoke)) {
			return true;
		}
		this.pickedAt = net.minecraft.util.Util.getMillis();
		pick(spoke);
		return true;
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
		if (MCA) {
			// what you picked, said in a line of its own (SaidLines; Andy 2026-12-09: "the player should always actually say
			// something different than what is written"), then their reply (DialogueCinematic)
			Component said = SaidLines.of(this.ask.options().get(option));
			DialogueCinematic.mine(said != null ? said : this.ask.options().get(option));
			DialogueCinematic.cue(Minecraft.getInstance(), this.ask.entityId(), Speaker.PLAYER);
		}
		ClientPlayNetworking.send(new TalkNet.Answer(this.ask.entityId(), option));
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
		}
		super.onClose();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// (none, as MCA's: the world and the one you're talking to stay in view)
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		boolean up = answersUp();
		for (AbstractWidget w : this.column) {
			w.visible = up;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		this.pointed = TreeWheel.NONE;
		if (up) {
			wheel(graphics, mouseX, mouseY);
		}
		if (!MCA) {
			this.line.draw(graphics, this.font, this.title, IllagerTalkScreen.NAME_COLOR, a, IllagerTalkScreen.BOX_MARGIN,
				this.height - IllagerTalkScreen.BOX_FOOT);
		}
	}

	/** The answers on Reply's ring, Leave in the middle; the one pointed at summed up under it. */
	private void wheel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<Integer> now = shown();
		if (!now.equals(this.spokes)) {
			this.spokes = now;
			this.openedAt = net.minecraft.util.Util.getMillis();
		}
		String[] labels = new String[now.size()];
		boolean[] dim = new boolean[now.size()];
		for (int i = 0; i < labels.length; i++) {
			labels[i] = Ui.cut(this.font, labelOf(now.get(i)).getString(), TreeWheel.LABEL_MAX);
			dim[i] = now.get(i) != MORE && !this.ask.enabled().get(now.get(i));
		}
		int cx = this.width - IllagerTalkScreen.RIGHT_GAP - TreeWheel.rightRoom(this.font, labels) - 2 - RADIUS;
		int cy = Math.max(RADIUS + TreeWheel.LABEL_HIGH + 12, this.height * 2 / 5);
		int[][] boxes = TreeWheel.boxes(this.font, cx, cy, RADIUS, labels);
		this.pointed = TreeWheel.armAt(mouseX, mouseY, cx, cy, RADIUS, boxes, true);
		boolean pressed = net.minecraft.util.Util.getMillis() - this.pickedAt < TreeWheel.PICK_MS;
		TreeWheel.arms(graphics, this.font, cx, cy, RADIUS, labels, boxes, dim, TreeWheel.REPLY, Component.translatable("gui.jaymoskingdoms.talk.leave"),
			this.pointed, this.openedAt, pressed, this.pickedAt, 0.0F, null);
		if (this.pointed >= 0 && this.pointed < now.size() && now.get(this.pointed) != MORE && Minecraft.getInstance().player != null) {
			// (Andy 2026-12-11) the answer summed up (its label, whole), never the words you'll say for it
			Component shownLabel = this.ask.options().get(now.get(this.pointed));
			int bottom = this.box != null ? this.box.getY() - 4 : this.height - IllagerTalkScreen.BOX_FOOT;
			TreeWheel.gistBox(graphics, this.font, Component.translatable("gui.jaymoskingdoms.talk.tree.reply"), TreeWheel.REPLY, shownLabel,
				this.width - IllagerTalkScreen.RIGHT_GAP, bottom, 190);
		}
	}
}
