package com.jaymoskingdoms.client;

import com.jaymoskingdoms.TableTalk;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Sitting down with a companion ({@link TableTalk}, docs/Pawn-Plan.md row D4): they ask two or three things. Done tells
 * them, Leave it changes nothing.
 *
 * <p>Andy (2026-12-09, pick s2: table talk gets "the same trees too"). The answers are a wheel as a talk's are
 * ({@link TreeWheel}): their questions are Reply's ring, each opening to its answers (what you'd tell them now is lit, and
 * shows under the wheel), with Done last and Leave it in the middle; in a question's ring Back is in the middle, and right
 * click or Backspace goes back too.
 *
 * <p>Andy (2026-12-17, picks b3 and l2): the talk camera runs while you sit with them ({@link DialogueCinematic}), and
 * the wheel is a numbered list low in the middle ({@link TalkList}): Done its last question, Leave it (or Back) its last
 * row, a number key picking a row as a click does. Who they are sits under the top bar; what you'd tell them now, over the
 * list.
 */
final class TableTalkScreen extends Screen {
	private static final int W = 270;
	private static final String[] LEANINGS = {"biggest", "shooters", "weak", "guard", "medic", "first", "spoils", "backup", "scout"};

	private final TableTalk.OpenTable ask;
	private final List<String> seconds = new ArrayList<>();
	private final List<String> men = new ArrayList<>();
	private int second;
	private int chatter;
	private int style;
	private int man;
	private int lend;
	/** 0 as it is, 1 gather it, 2 a want with a purse, 3 no errands. */
	private int errand;
	private int purse = 1;
	private static final int[] PURSES = {1, 3, 5, 10};
	/** The questions, by the list's rows; Done; and the question open (-1: their questions). */
	private static final int SECOND = 0, CHATTER = 1, STYLE = 2, MEN = 3, LEND = 4, ERRAND = 5, PURSE = 6, DONE = 99;
	private int open = -1;
	private int pointed = TreeWheel.NONE, keyed = TreeWheel.NONE;
	private List<Integer> spokes = List.of();
	private long openedAt = net.minecraft.util.Util.getMillis(), pickedAt;

	TableTalkScreen(TableTalk.OpenTable ask) {
		super(Component.translatable("gui.jaymoskingdoms.table.title", ask.name()));
		this.ask = ask;
		// keep (their second as it is), then every other leaning but their main
		this.seconds.add(ask.second());
		for (String l : LEANINGS) {
			if (!l.equals(ask.main()) && !l.equals(ask.second())) {
				this.seconds.add(l);
			}
		}
		this.men.add("");
		for (String l : LEANINGS) {
			this.men.add(l);
		}
		this.man = Math.max(0, this.men.indexOf(ask.men()));
		this.chatter = ask.chatter();
		this.style = ask.style();
		this.lend = Math.max(0, ask.lend());
	}

	/** Who you're sitting with (the talk camera frames them). */
	int entityId() {
		return this.ask.entityId();
	}

	private boolean lends() {
		return this.ask.lend() >= 0;
	}

	private boolean errands() {
		return lends() && !this.ask.errand().getString().isEmpty();
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TableTalk.OpenTable.TYPE, (payload, context) -> context.client().gui.setScreen(new TableTalkScreen(payload)));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(null);
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private static Component leaning(String key) {
		return Component.translatable("gui.jaymoskingdoms.table.leaning." + key);
	}

	private Component secondLabel() {
		String s = this.seconds.get(this.second);
		return this.second == 0 ? Component.translatable("gui.jaymoskingdoms.table.keep", leaning(s)) : leaning(s);
	}

	private Component chatterLabel() {
		return Component.translatable("gui.jaymoskingdoms.table.chatter." + (this.chatter + 1));
	}

	private Component styleLabel() {
		return Component.translatable("gui.jaymoskingdoms.table.style." + this.style);
	}

	private Component lendLabel() {
		return Component.translatable("gui.jaymoskingdoms.table.lend." + this.lend);
	}

	private Component errandLabel() {
		return switch (this.errand) {
			case 1 -> Component.translatable("gui.jaymoskingdoms.table.errand.yes", this.ask.errand());
			// (a name tag with a name on it: find that person)
			case 2 -> this.ask.errandCount() == 0 ? Component.translatable("gui.jaymoskingdoms.table.errand.find", this.ask.errand())
				: Component.translatable("gui.jaymoskingdoms.table.errand.want", this.ask.errandCount(), this.ask.errand());
			case 3 -> Component.translatable("gui.jaymoskingdoms.table.errand.none");
			default -> Component.translatable("gui.jaymoskingdoms.table.errand.no");
		};
	}

	private Component purseLabel() {
		return Component.translatable("gui.jaymoskingdoms.table.purse", PURSES[this.purse]);
	}

	private Component menLabel() {
		String m = this.men.get(this.man);
		return m.isEmpty() ? Component.translatable("gui.jaymoskingdoms.table.men.asis") : leaning(m);
	}

	/** Their questions, as they ask them. */
	private List<Integer> questions() {
		List<Integer> out = new ArrayList<>(List.of(SECOND, CHATTER, STYLE));
		if (this.ask.captain()) {
			out.add(MEN);
		}
		if (lends()) {
			out.add(LEND);
		}
		if (errands()) {
			out.add(ERRAND);
			out.add(PURSE);
		}
		return out;
	}

	private static Component question(int q) {
		return Component.translatable("gui.jaymoskingdoms.table.ask." + switch (q) {
			case SECOND -> "second";
			case CHATTER -> "chatter";
			case STYLE -> "style";
			case MEN -> "men";
			case LEND -> "lend";
			case ERRAND -> "errand";
			default -> "purse";
		});
	}

	/** How many answers question {@code q} has, the one you'd give now, and each one's words. */
	private int answers(int q) {
		return switch (q) {
			case SECOND -> this.seconds.size();
			case CHATTER, STYLE -> 3;
			case MEN -> this.men.size();
			case LEND, ERRAND -> 4;
			default -> PURSES.length;
		};
	}

	private int now(int q) {
		return switch (q) {
			case SECOND -> this.second;
			case CHATTER -> this.chatter + 1;
			case STYLE -> this.style;
			case MEN -> this.man;
			case LEND -> this.lend;
			case ERRAND -> this.errand;
			default -> this.purse;
		};
	}

	private void set(int q, int i) {
		switch (q) {
			case SECOND -> this.second = i;
			case CHATTER -> this.chatter = i - 1;
			case STYLE -> this.style = i;
			case MEN -> this.man = i;
			case LEND -> this.lend = i;
			case ERRAND -> this.errand = i == 1 && !this.ask.gather() ? 2 : i;
			default -> this.purse = i;
		}
	}

	private Component answer(int q, int i) {
		int was = now(q);
		set(q, i);
		Component c = switch (q) {
			case SECOND -> secondLabel();
			case CHATTER -> chatterLabel();
			case STYLE -> styleLabel();
			case MEN -> menLabel();
			case LEND -> lendLabel();
			case ERRAND -> errandLabel();
			default -> purseLabel();
		};
		set(q, was);
		return c;
	}

	/** The spokes now: their questions and Done, or the open question's answers (errand: gathering only if they can). */
	private List<Integer> ring() {
		List<Integer> out = new ArrayList<>();
		if (this.open < 0) {
			out.addAll(questions());
			out.add(DONE);
			return out;
		}
		for (int i = 0; i < answers(this.open); i++) {
			if (this.open == ERRAND && i == 1 && !this.ask.gather()) {
				continue;
			}
			out.add(i);
		}
		return out;
	}

	private void done() {
		ClientPlayNetworking.send(new TableTalk.SetTable(this.ask.entityId(), this.second == 0 ? "" : this.seconds.get(this.second), this.chatter,
			this.style, this.men.get(this.man), lends() ? this.lend : -1, this.errand, this.purse));
		onClose();
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
			return back();
		}
		if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			return false;
		}
		// (Andy 2026-12-25: mistaken clicks) a list only just up, or just turned, takes no click yet
		if (TalkList.over(event.x(), event.y()) && !TalkList.settled(this.openedAt)) {
			return true;
		}
		return choose(this.pointed);
	}

	/** Picks row {@code row} of the list (or the last row's Leave it or Back, {@link TreeWheel#HUB}), by click or number key. */
	private boolean choose(int row) {
		if (row == TalkList.MORE) {
			return TalkList.more();
		}
		if (row == TreeWheel.HUB) {
			this.pickedAt = net.minecraft.util.Util.getMillis();
			this.keyed = row;
			if (!back()) {
				onClose();
			}
			return true;
		}
		if (row < 0 || row >= this.spokes.size()) {
			return false;
		}
		this.pickedAt = net.minecraft.util.Util.getMillis();
		this.keyed = row;
		int spoke = this.spokes.get(row);
		if (this.open < 0) {
			if (spoke == DONE) {
				done();
			} else {
				this.open = spoke;
			}
		} else {
			// (an answer given: back to their questions)
			set(this.open, spoke);
			this.open = -1;
		}
		return true;
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE && back()) {
			return true;
		}
		int row = TalkList.key(event.key(), this.spokes.size(), true);
		if (row != TreeWheel.NONE) {
			return choose(row);
		}
		return super.keyPressed(event);
	}

	private boolean back() {
		if (this.open < 0) {
			return false;
		}
		this.open = -1;
		return true;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// (none, as a talk's: the camera on the two of you stays in view)
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// who they are and how close you are, under the top bar
		int x = left(), y = Math.round(this.height * DialogueCinematic.BAR_SHARE) + 6, h = 46;
		Ui.panel(graphics, x, y, W, h, Ui.GOLD);
		Ui.line(graphics, this.font, this.title, x + 9, y + 8, W - 18, Ui.GOLD);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.table.main", leaning(this.ask.main())), x + 10, y + 20, W - 20, Ui.DIM);
		int bond = Math.max(0, Math.min(100, this.ask.bond()));
		Ui.line(graphics, this.font, Component.translatable(bond >= 60 ? "gui.jaymoskingdoms.table.bond.close" : bond >= 25
			? "gui.jaymoskingdoms.table.bond.warm" : "gui.jaymoskingdoms.table.bond.new"), x + 10, y + 32, 120, Ui.TEXT);
		Ui.bar(graphics, x + 130, y + 34, W - 140, 4, bond / 100.0F, Ui.GOOD);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		// the list: their questions (Reply's), or one question's answers
		List<Integer> now = ring();
		if (!now.equals(this.spokes) || this.open != this.lastOpen) {
			this.spokes = now;
			this.lastOpen = this.open;
			this.openedAt = net.minecraft.util.Util.getMillis();
		}
		List<TalkList.Entry> entries = new ArrayList<>();
		for (int spoke : now) {
			Component label = this.open >= 0 ? answer(this.open, spoke) : spoke == DONE ? Component.translatable("gui.jaymoskingdoms.table.done") : question(spoke);
			entries.add(new TalkList.Entry(label.getString(), this.open < 0 && spoke != DONE ? TreeWheel.REPLY : 0, this.open < 0 && spoke != DONE, false));
		}
		boolean pressed = net.minecraft.util.Util.getMillis() - this.pickedAt < TreeWheel.PICK_MS;
		int lit = pressed ? this.keyed : -1;
		if (lit == -1 && this.open >= 0) {
			// (what you'd tell them now, lit while nothing else is pointed at)
			lit = now.indexOf(now(this.open));
		}
		Component hub = Component.translatable(this.open >= 0 ? "gui.jaymoskingdoms.talk.back" : "gui.jaymoskingdoms.table.leave");
		this.pointed = TalkList.draw(graphics, this.font, this.width, this.height, entries, hub, TreeWheel.PLAIN, null, mouseX, mouseY, lit,
			this.openedAt, pressed);
		// a question pointed at: what you'd tell them now, over the list
		if (this.open < 0 && this.pointed >= 0 && this.pointed < now.size() && now.get(this.pointed) != DONE) {
			int q = now.get(this.pointed);
			Component line = answer(q, now(q));
			int w = Math.min(W, this.font.width(line) + 16);
			int top = TalkList.top() - 16 - TalkList.GAP;
			// (over the list, its right edge on the list's: Andy's pick t1, the list on the right)
			int tx = Math.max(2, TalkList.right() - w);
			Ui.panel(graphics, tx, top, w, 16, TreeWheel.REPLY);
			Ui.line(graphics, this.font, line, tx + 8, top + 4, w - 16, Ui.TEXT);
		}
	}

	/** The question open when the ring last sprang open. */
	private int lastOpen = -2;
}
