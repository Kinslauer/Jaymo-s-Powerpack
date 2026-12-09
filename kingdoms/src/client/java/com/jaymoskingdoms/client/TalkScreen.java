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
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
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
 * asks it); its follow-up questions are in the column with the rest.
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
	/** The column's buttons (and the type box), shown once their line is out and read. */
	private final List<AbstractWidget> column = new ArrayList<>();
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
		List<Button> rows = new ArrayList<>();
		for (int i = 0; i < this.ask.options().size(); i++) {
			int option = i;
			Button b = Button.builder(this.ask.options().get(i), button -> pick(option)).build();
			b.active = this.ask.enabled().get(i);
			rows.add(b);
		}
		// as wide as the longest label needs, never narrower than MCA's, never past a third of the screen
		int cap = Math.max(IllagerTalkScreen.MIN_WIDTH, Math.min(IllagerTalkScreen.MAX_WIDTH, this.width / 3));
		int want = this.typed ? BOX_W : IllagerTalkScreen.MIN_WIDTH;
		for (Button b : rows) {
			want = Math.max(want, this.font.width(b.getMessage()) + IllagerTalkScreen.LABEL_PAD);
		}
		int wide = Math.min(want, Math.max(cap, this.typed ? BOX_W : 0));
		int right = this.width - IllagerTalkScreen.RIGHT_GAP, left = right - wide;
		int y = IllagerTalkScreen.TOP;
		for (Button b : rows) {
			b.setRectangle(wide, IllagerTalkScreen.BUTTON_H, left, y);
			if (this.font.width(b.getMessage()) > wide - 4) {
				b.setTooltip(Tooltip.create(b.getMessage()));
			}
			addRenderableWidget(b);
			this.column.add(b);
			y += IllagerTalkScreen.ROW;
		}
		if (this.typed) {
			this.box = new EditBox(this.font, left, y, wide, IllagerTalkScreen.BUTTON_H, Component.translatable("talk.jaymoskingdoms.ask.box"));
			this.box.setMaxLength(AskTopics.LONGEST);
			this.box.setHint(Component.translatable("talk.jaymoskingdoms.ask.box"));
			addRenderableWidget(this.box);
			this.column.add(this.box);
		}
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
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = this.box != null && this.box.isFocused() && this.box.visible;
		if (!typing && event.key() == InputConstants.KEY_SPACE && clickLine()) {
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
		if (up) {
			IllagerTalkScreen.panel(graphics, this.column);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (!MCA) {
			this.line.draw(graphics, this.font, this.title, IllagerTalkScreen.NAME_COLOR, a, IllagerTalkScreen.BOX_MARGIN,
				this.height - IllagerTalkScreen.BOX_FOOT);
		}
	}
}
