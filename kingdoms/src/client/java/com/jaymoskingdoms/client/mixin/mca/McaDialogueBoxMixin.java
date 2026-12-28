package com.jaymoskingdoms.client.mixin.mca;

import com.mojang.blaze3d.platform.InputConstants;
import com.jaymoskingdoms.client.DialogueCinematic;
import com.jaymoskingdoms.client.TalkFirst;
import com.jaymoskingdoms.client.TalkList;
import com.jaymoskingdoms.client.TalkLook;
import com.jaymoskingdoms.client.TalkWheel;
import com.jaymoskingdoms.client.TreeWheel;
import com.jaymoskingdoms.client.WheelCentre;
import com.jaymoskingdoms.client.hud.HudStyle;
import java.util.List;
import net.conczin.mca.client.gui.InteractScreen;
import net.conczin.mca.entity.VillagerLike;
import net.conczin.mca.resources.data.dialogue.Question;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy (2026-11-21): the villager's words in a box on the left, the answers on the right once they've finished speaking
 * ({@link DialogueCinematic}). MCA drew a dialogue question and its answers in the middle of the screen, over the
 * villager. Here the question goes to the box on the left, and the answers come up on the right only once the question
 * is all out.
 *
 * <p>Andy (2026-11-21): the answers as a "fallout 4 styled wheel extending in each direction with a response based on
 * your origin choices". The answers sit round a wheel below the button column (Introduce, Gift, Trade and the rest stay
 * where they are): up to four on the four arms, more spaced evenly, nine at most, with the scroll wheel
 * turning to the next ones. Each arm shows the answer's short label; pointing at it (its label, or its direction from
 * the middle) shows under the wheel the line your character says ({@link TalkWheel#line}), and picking it says that line
 * on camera. Clicking works as before: MCA sends the answer under the mouse.
 *
 * <p>Andy (2026-11-25): "I want all interactions accessible through talk". The wheel also carries a spoke for each of MCA's
 * buttons on the page laid out ({@link TalkFirst}): Family Tree and Ask of them... ahead of the talk's answers, and on Ask
 * of them... and the pages under it their buttons and Back. The column above holds Gift and Trade only.
 *
 * <p>Andy (2026-12-01): "the sections of the talk wheel should branch based on topic like the gif instead of scrolling
 * tabs". {@link TalkFirst} puts topics on the first ring and keeps every other ring short with More..., so the scroll
 * wheel's pages are only a last resort; the middle shows who they are, their mood and your hearts ({@link WheelCentre}).
 *
 * <p>Andy (2026-12-09, picks t8 and t9): the wheel looks and works like the ] wheel ({@link TreeWheel}): the first ring is
 * the trees as coloured slices with Leave in the middle; a tree's ring has its options at the arms' ends and Back in the
 * middle. A click opens a slice (pointing alone doesn't); right click or Backspace goes back.
 *
 * <p>Andy (2026-12-17, pick l2, after his clip of a talk by a campfire): the villager's words go in a box at the top
 * ({@link DialogueCinematic}), and the wheel becomes a numbered list low in the middle ({@link TalkList}): the same
 * trees, options, Leave and Back, each row whole and readable, picked by click or by its number key. "We can revert if i
 * dont like it": the paragraphs above say how the wheel worked.
 *
 * <p>Andy's picks t1, t2, t6 and t7 (2026-12-25, after "the talk and hails screen are too large and distracting"): the list
 * is short and on the right ({@link TalkList}), five rows then More then Leave; over it one line of who they are, with Gift
 * and Trade small at its end ({@link TalkChips}); MCA's own lines and icons on the left are hidden, and come back with the
 * full card while that line is pointed at. A list that has only just come up takes no click for a moment, so the click
 * that read the last line never picks an answer or Leave (Andy: "the screens also drop early due to mistaken left click
 * inputs").
 */
@Mixin(InteractScreen.class)
abstract class McaDialogueBoxMixin extends Screen {
	/** The quest tip's wrap width and most rows, and its gap over the list (GUI pixels). */
	@Unique
	private static final int LINE_WIDTH = 190, LINE_ROWS = 3, GAP = 6;

	@Shadow
	@Final
	private VillagerLike<?> villager;
	@Shadow
	private List<String> dialogAnswers;
	@Shadow
	private String dialogAnswerHover;
	@Shadow
	private List<FormattedCharSequence> dialogQuestionText;
	@Shadow
	private String dialogQuestionId;

	/** The list's More row is under the mouse (a click turns to the next rows). */
	@Unique
	private boolean jaymoskingdoms$morePointed;
	/** The rows last shown, and when they came up (a new list rises in); when a row was last picked (ms). */
	@Unique
	private String jaymoskingdoms$shown = "";
	@Unique
	private long jaymoskingdoms$openedAt, jaymoskingdoms$pickedAt;
	/** The rows' spokes as last drawn, and the hub's (Leave, Back; null for none), for the number keys. */
	@Unique
	private List<String> jaymoskingdoms$rows = List.of();
	@Unique
	private @Nullable String jaymoskingdoms$hub;
	/** The spoke a number key picked last, lit while the pick shows. */
	@Unique
	private @Nullable String jaymoskingdoms$keyed;

	protected McaDialogueBoxMixin(Component title) {
		super(title);
	}

	/** MCA's question and answers in the middle are skipped: the box and the wheel draw them. */
	@Redirect(method = "drawTextPopups", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/conczin/mca/client/gui/InteractScreen;dialogQuestionText:Ljava/util/List;"))
	private @Nullable List<FormattedCharSequence> jaymoskingdoms$noMiddle(InteractScreen self) {
		return null;
	}

	/** The question's words go to the box on the left. */
	@ModifyArg(method = "setLastPhrase", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/Font;split(Lnet/minecraft/network/chat/FormattedText;I)Ljava/util/List;"), index = 0)
	private FormattedText jaymoskingdoms$toBox(FormattedText text) {
		if (text instanceof Component said) {
			DialogueCinematic.said(this.villager.asEntity().getId(), said);
			// (Andy 2026-11-27) the wheel's first spoke answers it
			TalkFirst.said((InteractScreen)(Object)this, said);
		}
		return text;
	}

	/**
	 * Andy (2026-11-27): the player leaving the talk (Esc) ends it, where any other close goes back to the wheel after the
	 * reply ({@link DialogueCinematic#left}).
	 */
	@Inject(method = "onClose", at = @At("HEAD"))
	private void jaymoskingdoms$left(CallbackInfo ci) {
		DialogueCinematic.left();
	}

	/** A new question starts the wheel on its first answers. */
	@Inject(method = "setDialogue", at = @At("TAIL"))
	private void jaymoskingdoms$newQuestion(String question, List<String> answers, CallbackInfo ci) {
		// (Andy 2026-12-01) the first ring starts on its topics again
		TalkFirst.newQuestion();
		if (this.dialogQuestionText == null) {
			// (a talk gone back to the wheel brings answers with no new words, and to MCA no words is no talk: the wheel
			// stayed away and took no clicks)
			this.dialogQuestionText = List.of();
		}
	}

	/**
	 * (Andy, 2026-11-28) A click while their line types puts the rest of it out at once, and a click once it's out
	 * acknowledges it ({@link DialogueCinematic#click}); only then do the wheel and the buttons take clicks.
	 */
	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$line(MouseButtonEvent event, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
		if (DialogueCinematic.click()) {
			cir.setReturnValue(true);
		}
	}

	/**
	 * (Andy, 2026-11-25) A spoke that stands for one of MCA's buttons (Family Tree, Ask of them..., Back...) is done here,
	 * as the button would be: nothing goes to the villager's talk for it, and nothing is said on camera.
	 */
	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$spoke(MouseButtonEvent event, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
		InteractScreen self = (InteractScreen)(Object)this;
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && event.x() >= 0.0 && DialogueCinematic.answersUp()) {
			// (Andy's pick t7) Gift or Trade, small on the who-they-are line: pressed as the button it is
			int chip = TalkList.chip(event.x(), event.y());
			List<net.minecraft.client.gui.components.AbstractButton> chips = ((com.jaymoskingdoms.client.TalkChips)self).jaymoskingdoms$chips();
			if (chip >= 0 && chip < chips.size()) {
				net.minecraft.client.gui.components.AbstractButton b = chips.get(chip);
				if (b.active) {
					b.playDownSound(Minecraft.getInstance().getSoundManager());
					b.onPress(event);
				}
				cir.setReturnValue(true);
				return;
			}
			// (Andy 2026-12-25: mistaken clicks) a list only just up, or just turned, takes no click yet
			if (TalkList.over(event.x(), event.y()) && !TalkList.settled(this.jaymoskingdoms$openedAt)) {
				this.dialogAnswerHover = null;
				cir.setReturnValue(true);
				return;
			}
			// (Andy's pick t2) More: the next rows
			if (this.jaymoskingdoms$morePointed) {
				TalkList.more();
				cir.setReturnValue(true);
				return;
			}
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.dialogAnswerHover != null) {
			this.jaymoskingdoms$pickedAt = net.minecraft.util.Util.getMillis();
			if (event.x() >= 0.0) {
				this.jaymoskingdoms$keyed = null;
			}
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && jaymoskingdoms$back()) {
			cir.setReturnValue(true);
			return;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && TalkFirst.local(this.dialogAnswerHover)) {
			String spoke = this.dialogAnswerHover;
			this.dialogAnswerHover = null;
			TalkFirst.pick((InteractScreen)(Object)this, spoke);
			cir.setReturnValue(true);
		}
	}

	/**
	 * (Andy's pick t9) Backspace goes back a ring, as right click does. (Andy's pick l2, 2026-12-17) A number key picks that
	 * row of the list, as a click on it would.
	 */
	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$backKey(net.minecraft.client.input.KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (event.key() == InputConstants.KEY_BACKSPACE && jaymoskingdoms$back()) {
			cir.setReturnValue(true);
			return;
		}
		InteractScreen self = (InteractScreen)(Object)this;
		if (!DialogueCinematic.answersUp() || ((McaInteractScreenAccessor)self).jaymoskingdoms$giftMode()) {
			return;
		}
		int row = TalkList.key(event.key(), this.jaymoskingdoms$rows.size(), this.jaymoskingdoms$hub != null);
		if (row == TalkList.MORE) {
			TalkList.more();
			cir.setReturnValue(true);
			return;
		}
		String spoke = row == TreeWheel.HUB ? this.jaymoskingdoms$hub : row >= 0 ? this.jaymoskingdoms$rows.get(row) : null;
		if (spoke == null) {
			return;
		}
		// (off every button, so nothing but the row is clicked: MCA sends dialogAnswerHover, or a local spoke is done here)
		this.dialogAnswerHover = spoke;
		this.jaymoskingdoms$keyed = spoke;
		self.mouseClicked(new MouseButtonEvent(-1.0, -1.0, new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
		cir.setReturnValue(true);
	}

	/** Back a ring (a topic to its tree, a tree to the first ring, a page to the last), if the wheel is up and there's one to go back to. */
	@Unique
	private boolean jaymoskingdoms$back() {
		InteractScreen self = (InteractScreen)(Object)this;
		if (((com.jaymoskingdoms.client.mixin.mca.McaInteractScreenAccessor)self).jaymoskingdoms$giftMode() || !DialogueCinematic.answersUp()
			|| !TalkFirst.canGoBack(self)) {
			return false;
		}
		TalkFirst.pick(self, "jk:back");
		this.jaymoskingdoms$pickedAt = 0L;
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
			net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.35F, 0.3F));
		return true;
	}

	/** (Andy, 2026-11-25) Putting a gift away goes back to the talk, not to MCA's Interact page (a ring of the wheel now). */
	@ModifyArg(method = "keyPressed", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/client/gui/InteractScreen;setLayout(Ljava/lang/String;)V"), index = 0)
	private String jaymoskingdoms$giftAway(String layout) {
		return "interact".equals(layout) ? "main" : layout;
	}

	/** The answer picked: your line for it is what you say on camera. */
	@Inject(method = "mouseClicked", at = @At(value = "INVOKE", ordinal = 0,
		target = "Lnet/conczin/mca/network/Network;sendToServer(Lnet/conczin/mca/network/HandleablePayload;)V"))
	private void jaymoskingdoms$picked(MouseButtonEvent event, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
		Component line = TalkWheel.line(this.dialogAnswerHover);
		if (line != null) {
			DialogueCinematic.mine(line);
		}
	}

	/** Scrolling over the list turns it to the next (or last) answers. */
	@Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$turn(double mouseX, double mouseY, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
		if (DialogueCinematic.answersUp() && TalkList.scroll(mouseX, mouseY, scrollY)) {
			cir.setReturnValue(true);
		}
	}

	/**
	 * (Andy's pick t6) MCA's own lines on the left (name, trade, mood, personality, traits and ours under them) are hidden,
	 * and come back while the who-they-are line over the answers is pointed at; holding out a gift still shows MCA's.
	 */
	@Inject(method = "drawTextPopups", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noLines(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (!((McaInteractScreenAccessor)(Object)this).jaymoskingdoms$giftMode() && !TalkList.headPointed()) {
			ci.cancel();
		}
	}

	/** (Andy's pick t6) MCA's icons on the left (hearts, marriage, parents, genes) go and come back with its lines. */
	@Inject(method = "drawIcons", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$noIcons(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		if (!((McaInteractScreenAccessor)(Object)this).jaymoskingdoms$giftMode() && !TalkList.headPointed()) {
			ci.cancel();
		}
	}

	/**
	 * The answers as a numbered list low in the middle (Andy's pick l2, 2026-12-17: "the box and list allows for greater,
	 * readable detail"), once the question is all out; the row pointed at is what a click sends.
	 */
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymoskingdoms$answers(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		this.dialogAnswerHover = null;
		this.jaymoskingdoms$morePointed = false;
		this.jaymoskingdoms$rows = List.of();
		this.jaymoskingdoms$hub = null;
		InteractScreen self = (InteractScreen)(Object)this;
		boolean talking = this.dialogQuestionText != null;
		// (Andy, 2026-11-25: every interaction through talk) MCA's answers, and the rows that stand for its buttons
		List<String> spokes = new java.util.ArrayList<>(TalkFirst.spokes(self, talking ? this.dialogQuestionId : null, talking ? this.dialogAnswers : null));
		List<net.minecraft.client.gui.components.AbstractButton> buttons = ((com.jaymoskingdoms.client.TalkChips)self).jaymoskingdoms$chips();
		// (with no answers but Gift or Trade to offer, the list is its who-they-are line alone: the buttons stay in reach)
		if (spokes.isEmpty() && buttons.isEmpty() || !DialogueCinematic.answersUp()) {
			this.jaymoskingdoms$shown = "";
			TalkList.idle();
			return;
		}
		long now = net.minecraft.util.Util.getMillis();
		String shownKey = String.join("|", spokes);
		if (!shownKey.equals(this.jaymoskingdoms$shown)) {
			// (a new list: it rises in)
			this.jaymoskingdoms$shown = shownKey;
			this.jaymoskingdoms$openedAt = now;
		}
		boolean pressed = now - this.jaymoskingdoms$pickedAt < TreeWheel.PICK_MS;
		// (Andy's pick t1) Leave last on the first list; Back last on any other
		String hub = null;
		if (spokes.remove(com.jaymoskingdoms.Conversations.GOODBYE)) {
			hub = com.jaymoskingdoms.Conversations.GOODBYE;
		} else if (spokes.remove("jk:back")) {
			hub = "jk:back";
		}
		Component hubLabel = hub == null ? null : hub.equals(com.jaymoskingdoms.Conversations.GOODBYE)
			? Component.translatable("gui.jaymoskingdoms.talk.leave") : jaymoskingdoms$text(hub);
		boolean first = TalkFirst.sliced();
		List<TalkList.Entry> entries = new java.util.ArrayList<>();
		for (String spoke : spokes) {
			boolean opens = TalkFirst.opens(spoke);
			// (Andy's pick t8) the first list: the trees in their colours, each opening its own; (Andy 2026-12-11) a row standing
			// for one option shows that option's whole label, worded as on a tree's list (an MCA answer's from its question)
			String label = (first && opens ? TalkFirst.word(spoke) : jaymoskingdoms$text(spoke)).getString();
			// (a plain "no" was red until Andy's pick of 2026-12-27 gave red to cruel replies alone)
			int accent = first ? TalkFirst.accent(spoke) : opens ? TalkFirst.ringAccent() : 0;
			entries.add(new TalkList.Entry(label, accent, opens, false, com.jaymoskingdoms.Weighs.answer(spoke)));
		}
		// (Andy's picks t6, t7) who they are in one line over the list, Gift and Trade small at its end, the full card on pointing
		TalkList.Head head = null;
		if (this.villager.asEntity() instanceof net.minecraft.world.entity.LivingEntity who) {
			List<TalkList.Chip> chips = new java.util.ArrayList<>();
			for (net.minecraft.client.gui.components.AbstractButton b : buttons) {
				chips.add(new TalkList.Chip(b.getMessage(), b.active));
			}
			head = new TalkList.Head(WheelCentre.brief(who, -1), WheelCentre.lines(who, -1), chips);
		}
		String keyed = pressed ? this.jaymoskingdoms$keyed : null;
		int litRow = keyed == null ? -1 : keyed.equals(hub) ? TreeWheel.HUB : spokes.indexOf(keyed);
		int at = TalkList.draw(g, this.font, this.width, this.height, entries, hubLabel, TreeWheel.PLAIN, head, mouseX, mouseY, litRow,
			this.jaymoskingdoms$openedAt, pressed && (keyed != null || TalkList.over(mouseX, mouseY)), first ? TalkList.ROOT_PAGE : TalkList.PER_PAGE);
		String lit = at == TreeWheel.HUB ? hub : at >= 0 ? spokes.get(at) : null;
		this.jaymoskingdoms$morePointed = at == TalkList.MORE;
		this.jaymoskingdoms$rows = List.copyOf(spokes);
		this.jaymoskingdoms$hub = hub;
		this.dialogAnswerHover = lit;

		// (Andy 2026-12-11: "you should not be shown your exact wording on the right before your character says it"; his pick:
		// no box at all) nothing for what's pointed at: your words show only when your character says them
		// (Andy 2026-11-27) nothing pointed at, with one who has a quest for you: the tip over the list, how to get to it
		Component tip = lit == null ? TalkFirst.questTip(self) : null;
		if (tip != null && Minecraft.getInstance().player != null) {
			List<FormattedCharSequence> rows = this.font.split(tip, LINE_WIDTH - DialogueCinematic.BOX_PAD * 2);
			rows = rows.subList(0, Math.min(LINE_ROWS, rows.size()));
			Component name = Component.translatable("gui.jaymoskingdoms.talk.tip");
			int wide = this.font.width(name);
			for (FormattedCharSequence row : rows) {
				wide = Math.max(wide, this.font.width(row));
			}
			int rowHigh = this.font.lineHeight + 1;
			// (over the list, its right edge on the list's)
			int x1 = TalkList.right(), x0 = x1 - wide - DialogueCinematic.BOX_PAD * 2;
			int y1 = TalkList.top() - GAP;
			int y0 = y1 - DialogueCinematic.BOX_PAD * 2 - (rows.size() + 1) * rowHigh - 2;
			TalkLook.box(g, x0, y0, x1, y1);
			int y = y0 + DialogueCinematic.BOX_PAD;
			TalkLook.text(g, this.font, name.getVisualOrderText(), x0 + DialogueCinematic.BOX_PAD, y, HudStyle.GOLD);
			y += rowHigh + 2;
			for (FormattedCharSequence row : rows) {
				TalkLook.text(g, this.font, row, x0 + DialogueCinematic.BOX_PAD, y, TalkLook.TEXT);
				y += rowHigh;
			}
		}
	}

	@Unique
	private Component jaymoskingdoms$text(String answer) {
		if (TalkFirst.local(answer)) {
			return TalkFirst.label(answer);
		}
		return Component.translatable(Question.getTranslationKey(this.dialogQuestionId, answer));
	}
}
