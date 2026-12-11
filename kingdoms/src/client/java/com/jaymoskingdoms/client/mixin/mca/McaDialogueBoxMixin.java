package com.jaymoskingdoms.client.mixin.mca;

import com.mojang.blaze3d.platform.InputConstants;
import com.jaymoskingdoms.client.DialogueCinematic;
import com.jaymoskingdoms.client.TalkFirst;
import com.jaymoskingdoms.client.TalkLook;
import com.jaymoskingdoms.client.TalkWheel;
import com.jaymoskingdoms.client.TreeWheel;
import com.jaymoskingdoms.client.WheelCentre;
import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.hud.HudStyle;
import java.util.List;
import net.conczin.mca.client.gui.InteractScreen;
import net.conczin.mca.entity.VillagerLike;
import net.conczin.mca.resources.data.dialogue.Question;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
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
 * where they are): up to four on the four arms, more spaced evenly, {@link #PER_PAGE} at most, with the scroll wheel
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
 */
@Mixin(InteractScreen.class)
abstract class McaDialogueBoxMixin extends Screen {
	/**
	 * Most spokes on the wheel at once (the first ring's reply, Quests, topics and leave-taking all fit; {@link TalkFirst}
	 * keeps every other ring to {@link TalkFirst#PER_RING} with More...); past it, the scroll wheel would turn to the rest.
	 */
	@Unique
	private static final int PER_PAGE = 10;
	/** The wheel's right margin, its gap to the column above and the line box below, the label's padding and height, and widest label (GUI pixels). */
	@Unique
	private static final int RIGHT_GAP = 10, GAP = 6, LABEL_PAD = 4, LABEL_HIGH = 12, LABEL_MAX = 110;
	/** The wheel's radius at least and at most, and the dead middle where pointing picks nothing (GUI pixels). */
	@Unique
	private static final int RADIUS_MIN = 22, RADIUS_MAX = 46, DEAD = 7;
	/** The least radius the middle's lines ({@link WheelCentre}) are drawn in. */
	@Unique
	private static final int CENTRE_RADIUS = 34;
	/** The line under the wheel: its wrap width, most rows, and the room kept for it so the wheel never jumps (GUI pixels). */
	@Unique
	private static final int LINE_WIDTH = 190, LINE_ROWS = 3, LINE_ROOM = DialogueCinematic.BOX_PAD * 2 + (LINE_ROWS + 1) * 10 + 2;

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

	/** Which page of answers the wheel is on, how many there are, and where its middle and rim were last drawn. */
	@Unique
	private int jaymoskingdoms$page, jaymoskingdoms$pages, jaymoskingdoms$cx, jaymoskingdoms$cy, jaymoskingdoms$radius;
	/** The ring (MCA's page) the wheel last showed: a new one starts on its first spokes. */
	@Unique
	private String jaymoskingdoms$ring = "";
	/** The spokes last shown, and when they came up (a new ring springs open); when a spoke was last clicked (ms). */
	@Unique
	private String jaymoskingdoms$shown = "";
	@Unique
	private long jaymoskingdoms$openedAt, jaymoskingdoms$pickedAt;
	/** The radius of a first ring of slices at least and at most (GUI pixels). */
	@Unique
	private static final int SLICES_MIN = 34, SLICES_MAX = 62;
	/** The widest a first-ring slice's button is (its label cut past this). */
	@Unique
	private static final int SLICE_BUTTON_MAX = 170;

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
		this.jaymoskingdoms$page = 0;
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
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.dialogAnswerHover != null) {
			this.jaymoskingdoms$pickedAt = net.minecraft.util.Util.getMillis();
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

	/** (Andy's pick t9) Backspace goes back a ring, as right click does. */
	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$backKey(net.minecraft.client.input.KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		if (event.key() == InputConstants.KEY_BACKSPACE && jaymoskingdoms$back()) {
			cir.setReturnValue(true);
		}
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

	/** Scrolling over the wheel turns it to the next (or last) answers. */
	@Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$turn(double mouseX, double mouseY, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
		if (this.jaymoskingdoms$pages <= 1 || scrollY == 0.0) {
			return;
		}
		double dx = mouseX - this.jaymoskingdoms$cx, dy = mouseY - this.jaymoskingdoms$cy;
		double reach = this.jaymoskingdoms$radius + LABEL_MAX / 2.0;
		if (dx * dx + dy * dy <= reach * reach) {
			this.jaymoskingdoms$page = Math.floorMod(this.jaymoskingdoms$page + (scrollY < 0.0 ? 1 : -1), this.jaymoskingdoms$pages);
			cir.setReturnValue(true);
		}
	}

	/** The wheel, once the question is all out; the answer pointed at is what a click sends. */
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void jaymoskingdoms$answers(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		this.dialogAnswerHover = null;
		this.jaymoskingdoms$pages = 0;
		InteractScreen self = (InteractScreen)(Object)this;
		boolean talking = this.dialogQuestionText != null;
		// (Andy, 2026-11-25: every interaction through talk) MCA's answers, and the spokes that stand for its buttons
		List<String> spokes = new java.util.ArrayList<>(TalkFirst.spokes(self, talking ? this.dialogQuestionId : null, talking ? this.dialogAnswers : null));
		if (!self.getActiveScreen().equals(this.jaymoskingdoms$ring)) {
			this.jaymoskingdoms$ring = self.getActiveScreen();
			this.jaymoskingdoms$page = 0;
		}
		if (spokes.isEmpty() || !DialogueCinematic.answersUp()) {
			this.jaymoskingdoms$shown = "";
			return;
		}
		long now = net.minecraft.util.Util.getMillis();
		String shownKey = String.join("|", spokes);
		if (!shownKey.equals(this.jaymoskingdoms$shown)) {
			// (a new ring: it springs open)
			this.jaymoskingdoms$shown = shownKey;
			this.jaymoskingdoms$openedAt = now;
		}
		boolean pressed = now - this.jaymoskingdoms$pickedAt < TreeWheel.PICK_MS;
		// (Andy's pick t1) Leave in the middle of the first ring; Back in the middle of any other
		String hub = null;
		if (spokes.remove(com.jaymoskingdoms.Conversations.GOODBYE)) {
			hub = com.jaymoskingdoms.Conversations.GOODBYE;
		} else if (spokes.remove("jk:back")) {
			hub = "jk:back";
		}
		Component hubLabel = hub == null ? null : hub.equals(com.jaymoskingdoms.Conversations.GOODBYE)
			? Component.translatable("gui.jaymoskingdoms.talk.leave") : jaymoskingdoms$text(hub);
		// below the button column, above the line's room over the bottom bar
		int bar = Math.round(this.height * 0.11F);
		int top = bar + GAP;
		for (GuiEventListener l : this.children()) {
			if (l instanceof AbstractWidget w && w.visible && w.getX() > this.width / 2 && w.getRight() >= this.width - RIGHT_GAP - 1) {
				top = Math.max(top, w.getBottom() + GAP);
			}
		}
		int floor = this.height - bar - GAP - LINE_ROOM - GAP;
		String lit = null;
		if (TalkFirst.sliced()) {
			// (Andy's pick t8) the first ring: the trees as coloured slices; (Andy 2026-12-11) one word on each, and a slice
			// standing for one option has an arm out to it on a button
			int n = spokes.size();
			List<Component> names = new java.util.ArrayList<>();
			int[] accents = new int[n];
			String[] buttons = new String[n];
			boolean anyButton = false;
			for (int i = 0; i < n; i++) {
				names.add(TalkFirst.word(spokes.get(i)));
				accents[i] = TalkFirst.accent(spokes.get(i));
				String button = TalkFirst.button(spokes.get(i));
				buttons[i] = button == null ? null : Ui.cut(this.font, button, SLICE_BUTTON_MAX);
				anyButton |= button != null;
			}
			int reach = anyButton ? LABEL_HIGH + TreeWheel.SLICE_ARM : 0;
			int radius = Mth.clamp((floor - top - 4 - reach * 2) / 2, SLICES_MIN, SLICES_MAX);
			int cy = Math.max(top + reach + radius + 2, (top + floor) / 2);
			int cx = this.width - RIGHT_GAP - TreeWheel.sliceRightRoom(this.font, buttons) - radius - 6;
			this.jaymoskingdoms$cx = cx;
			this.jaymoskingdoms$cy = cy;
			this.jaymoskingdoms$radius = radius;
			int[][] boxes = TreeWheel.sliceBoxes(this.font, cx, cy, radius, buttons);
			int at = TreeWheel.sliceAt(mouseX, mouseY, cx, cy, radius, n, hub != null, boxes);
			lit = at == TreeWheel.HUB ? hub : at >= 0 ? spokes.get(at) : null;
			TreeWheel.slices(g, this.font, cx, cy, radius, names, accents, buttons, boxes, hubLabel, at, this.jaymoskingdoms$openedAt,
				pressed && lit != null, lit != null ? this.jaymoskingdoms$pickedAt : 0L);
		} else {
			// a tree's ring (or a page, or a question of their own): the options at the arms' ends, Back in the middle
			int pages = (spokes.size() + PER_PAGE - 1) / PER_PAGE;
			int page = Math.floorMod(this.jaymoskingdoms$page, pages);
			List<String> shown = spokes.subList(page * PER_PAGE, Math.min(spokes.size(), (page + 1) * PER_PAGE));
			int n = shown.size();
			String[] labels = new String[n];
			for (int i = 0; i < n; i++) {
				labels[i] = Ui.cut(this.font, jaymoskingdoms$text(shown.get(i)).getString(), LABEL_MAX);
			}
			int rightRoom = TreeWheel.rightRoom(this.font, labels);
			int radius = Mth.clamp((floor - top - LABEL_HIGH * 2 - 4) / 2, RADIUS_MIN, RADIUS_MAX);
			int cy = Math.max(top + LABEL_HIGH + radius + 2, (top + floor) / 2);
			int cx = this.width - RIGHT_GAP - rightRoom - 2 - radius;
			this.jaymoskingdoms$page = page;
			this.jaymoskingdoms$pages = pages;
			this.jaymoskingdoms$cx = cx;
			this.jaymoskingdoms$cy = cy;
			this.jaymoskingdoms$radius = radius;
			int[][] boxes = TreeWheel.boxes(this.font, cx, cy, radius, labels);
			int at = TreeWheel.armAt(mouseX, mouseY, cx, cy, radius, boxes, hub != null);
			lit = at == TreeWheel.HUB ? hub : at >= 0 ? shown.get(at) : null;
			// (Andy 2026-12-01) who they are, their mood and your hearts in the middle, when nothing else is there
			List<WheelCentre.Line> centre = hub == null && radius >= CENTRE_RADIUS && pages <= 1 && this.villager.asEntity() instanceof net.minecraft.world.entity.LivingEntity who
				? WheelCentre.lines(who, -1) : null;
			TreeWheel.arms(g, this.font, cx, cy, radius, labels, boxes, TalkFirst.ringAccent(), hubLabel, at, this.jaymoskingdoms$openedAt,
				pressed && lit != null, lit != null ? this.jaymoskingdoms$pickedAt : 0L, 0.0F, centre);
			if (pages > 1) {
				// which page of how many, under the wheel
				String pageText = (page + 1) + "/" + pages;
				TalkLook.text(g, this.font, pageText, cx - this.font.width(pageText) / 2 + 1, cy + radius + LABEL_HIGH + 4, TalkLook.FAINT);
			}
		}
		this.dialogAnswerHover = lit;

		// (Andy 2026-12-11) what's pointed at, summed up under the wheel: never the words you'll say, which come when you say them
		Component gist = lit == null ? null : TalkFirst.gist(lit);
		if (gist != null && Minecraft.getInstance().player != null) {
			TreeWheel.gistBox(g, this.font, TalkFirst.heading(self, lit), TalkFirst.accent(lit), gist, this.width - RIGHT_GAP, this.height - bar - GAP,
				LINE_WIDTH);
			return;
		}
		// (Andy 2026-11-27) nothing pointed at, with one who has a quest for you: the tip in its place, how to get to it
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
			int x1 = this.width - RIGHT_GAP, x0 = x1 - wide - DialogueCinematic.BOX_PAD * 2;
			int y1 = this.height - bar - GAP, y0 = y1 - DialogueCinematic.BOX_PAD * 2 - (rows.size() + 1) * rowHigh - 2;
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
