package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Hearings;
import com.jaymoskingdoms.client.ui.FlatButton;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/**
 * The sentence paper (Andy's picks h5, h6, 2026-12-17, after Sword Hero's): opened at the end of a hearing
 * ({@link Hearings.Paper}). The realm and who judged, each charge (how many times, witnessed or its own evidence; one with
 * nobody left to speak to it struck through), then the sentence and the choice: pay the amercement and take half the lashes,
 * take all the lashes, or bribe the court out of them. A village's paper is the stocks instead of lashes; what the record adds
 * (days in the cells, banishment) is written under it; the block has nothing to choose. Esc doesn't put it away: the court
 * waits a minute, then it's all the lashes.
 */
final class SentencePaperScreen extends Screen {
	static final int W = 300, PAD = 10, BUTTON_H = 16, GAP = 4;
	/** Parchment and ink. */
	static final int ACCENT = 0xFFC9A66B, STRUCK = 0xFF8A8072;

	private final Hearings.Paper paper;
	private final long opened = System.currentTimeMillis();
	private List<Row> rows = List.of();
	private boolean answered;

	private record Row(FormattedCharSequence text, int color) {
	}

	SentencePaperScreen(Hearings.Paper paper) {
		super(Component.translatable("gui.jaymoskingdoms.paper.title", paper.realm()));
		this.paper = paper;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Hearings.Paper.TYPE, (payload, context) -> context.client().gui.setScreen(new SentencePaperScreen(payload)));
	}

	@Override
	protected void init() {
		Hearings.Paper p = this.paper;
		List<Row> out = new ArrayList<>();
		int wrap = W - 2 * PAD;
		add(out, Component.translatable("gui.jaymoskingdoms.paper.judged", p.ruler()), Ui.TEXT, wrap);
		out.add(new Row(FormattedCharSequence.EMPTY, Ui.TEXT));
		add(out, Component.translatable("gui.jaymoskingdoms.paper.charges"), ACCENT, wrap);
		for (Hearings.Line line : p.charges()) {
			MutableComponent name = Hearings.chargeName(line.cry()).copy();
			Component times = line.count() > 1 ? Component.translatable("gui.jaymoskingdoms.paper.times", line.count()) : Component.empty();
			Component how = Component.translatable(line.dropped() ? "gui.jaymoskingdoms.paper.dropped"
				: line.witnessed() ? "gui.jaymoskingdoms.paper.witnessed" : "gui.jaymoskingdoms.paper.evidence");
			MutableComponent row = Component.translatable("gui.jaymoskingdoms.paper.charge", name, times, how);
			if (line.dropped()) {
				row = row.withStyle(ChatFormatting.STRIKETHROUGH);
			}
			add(out, row, line.dropped() ? STRUCK : Ui.TEXT, wrap);
		}
		out.add(new Row(FormattedCharSequence.EMPTY, Ui.TEXT));
		add(out, Component.translatable("gui.jaymoskingdoms.paper.sentence"), ACCENT, wrap);
		if (p.block()) {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.block"), 0xFFE06050, wrap);
		} else if (p.village()) {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.stocks", p.fine(), minutes(p.half()), minutes(p.lashes())), Ui.TEXT, wrap);
		} else {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.lashes", p.fine(), p.half(), p.lashes()), Ui.TEXT, wrap);
		}
		if (!p.block() && p.days() > 0) {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.days", p.days()), Ui.TEXT, wrap);
		}
		if (!p.block() && p.banish()) {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.banish", p.realm()), Ui.TEXT, wrap);
		}
		if (!p.block() && p.bribable()) {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.bribe_line", p.bribe()), STRUCK, wrap);
		}
		if (!p.block() && !p.canPay()) {
			add(out, Component.translatable("gui.jaymoskingdoms.paper.cant_pay"), STRUCK, wrap);
		}
		this.rows = out;
		int x = left() + PAD, y = top() + panelH() - PAD - BUTTON_H;
		if (p.block()) {
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.paper.submit_block"), b -> answer(Hearings.LASHES))
				.bounds(x, y, W - 2 * PAD, BUTTON_H).build());
			return;
		}
		int bw = (W - 2 * PAD - 2 * GAP) / 3;
		FlatButton bribe = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.paper.bribe"), b -> answer(Hearings.BRIBE))
			.bounds(x, y, bw, BUTTON_H).build());
		bribe.active = p.bribable();
		FlatButton pay = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.paper.pay"), b -> answer(Hearings.PAY))
			.bounds(x + bw + GAP, y, bw, BUTTON_H).build());
		pay.active = p.canPay();
		addRenderableWidget(FlatButton.builder(Component.translatable(p.village() ? "gui.jaymoskingdoms.paper.submit_stocks" : "gui.jaymoskingdoms.paper.submit"),
			b -> answer(Hearings.LASHES)).bounds(x + 2 * (bw + GAP), y, bw, BUTTON_H).build());
	}

	private static int minutes(int lashes) {
		return Math.max(1, lashes / 5);
	}

	private void add(List<Row> out, Component text, int color, int wrap) {
		for (FormattedCharSequence line : this.font.split(text, wrap)) {
			out.add(new Row(line, color));
		}
	}

	private void answer(int choice) {
		if (this.answered) {
			return;
		}
		this.answered = true;
		ClientPlayNetworking.send(new Hearings.Answer(choice));
		onClose();
	}

	private int secondsLeft() {
		return (int) Math.max(0L, this.paper.seconds() - (System.currentTimeMillis() - this.opened) / 1000L);
	}

	@Override
	public void tick() {
		if (secondsLeft() <= 0 && !this.answered) {
			// (the court's minute is up: it's decided without you)
			this.answered = true;
			onClose();
		}
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		Ui.panel(graphics, x, y, W, panelH(), ACCENT);
		Ui.line(graphics, this.font, this.title, x + PAD, y + 8, W - 2 * PAD - 30, ACCENT);
		String left = Integer.toString(secondsLeft());
		graphics.text(this.font, Component.literal(left), x + W - PAD - this.font.width(left), y + 8, STRUCK);
		Ui.rule(graphics, x + 6, x + W - 6, y + 21);
		int ly = y + 27;
		for (Row row : this.rows) {
			graphics.text(this.font, row.text(), x + PAD, ly, row.color());
			ly += Ui.LINE;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int panelH() {
		return 27 + this.rows.size() * Ui.LINE + BUTTON_H + 2 * PAD;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}
}
