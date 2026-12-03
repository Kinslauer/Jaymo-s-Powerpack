package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Lineage;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * (0.7.184) The lineage prompt ({@link Lineage}): sneak-using your own child, a teen or older, asks whether to progress
 * your bloodline's story and live on as them, in the Kingdoms screens' look (amber). Your things go down to the child or
 * stay with your elder; Not yet (or Esc) leaves everything as it is.
 */
final class LineageScreen extends Screen {
	static final int W = 300, PAD = 10, BUTTON_H = 16, GAP = 4;
	/** The lineage's accent: a warm amber. */
	static final int ACCENT = 0xFFD08A4A;

	private final Lineage.Ask ask;
	private List<FormattedCharSequence> lines = List.of();
	/** Each paragraph on screen: its first and last line, and what its hover box says (empty: none). */
	private final List<Para> paras = new ArrayList<>();

	private record Para(Component text, List<Component> tip, int from, int to) {
	}
	private boolean answered;

	LineageScreen(Lineage.Ask ask) {
		super(Component.translatable("gui.jaymoskingdoms.lineage.title"));
		this.ask = ask;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Lineage.Ask.TYPE, (payload, context) -> context.client().gui.setScreen(new LineageScreen(payload)));
	}

	@Override
	protected void init() {
		// (on the card: who you become, and the question; what becomes of your old self and your power is the first line's hover box)
		List<Component> text = new ArrayList<>();
		List<List<Component>> tips = new ArrayList<>();
		Component child = Component.literal(this.ask.child());
		text.add(this.ask.heritage().isEmpty() ? Component.translatable("gui.jaymoskingdoms.lineage.you_become_plain", child)
			: Component.translatable("gui.jaymoskingdoms.lineage.you_become", child, Component.translatable("heritage.jaymoskingdoms." + this.ask.heritage())));
		List<Component> after = new ArrayList<>();
		after.add(Component.translatable("gui.jaymoskingdoms.lineage.elder"));
		if (!this.ask.power().isEmpty()) {
			after.add(Component.translatable("gui.jaymoskingdoms.lineage.power", Component.translatable(this.ask.power()), child));
		}
		tips.add(after);
		text.add(Component.translatable("gui.jaymoskingdoms.lineage.things"));
		tips.add(List.of());
		List<FormattedCharSequence> out = new ArrayList<>();
		this.paras.clear();
		for (int i = 0; i < text.size(); i++) {
			int from = out.size();
			out.addAll(this.font.split(text.get(i), W - 2 * PAD));
			this.paras.add(new Para(text.get(i), tips.get(i), from, out.size()));
			out.add(FormattedCharSequence.EMPTY);
		}
		this.lines = out;
		int x = left() + PAD, y = top() + panelH() - PAD - 2 * BUTTON_H - GAP, bw = (W - 2 * PAD - GAP) / 2;
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.lineage.hand_down"), b -> answer(Lineage.HAND_DOWN))
			.bounds(x, y, bw, BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.lineage.elder_keeps"), b -> answer(Lineage.ELDER_KEEPS))
			.bounds(x + bw + GAP, y, bw, BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.lineage.not_yet"), b -> onClose())
			.bounds(x, y + BUTTON_H + GAP, W - 2 * PAD, BUTTON_H).build());
	}

	private void answer(int choice) {
		this.answered = true;
		ClientPlayNetworking.send(new Lineage.Answer(choice));
		onClose();
	}

	@Override
	public void removed() {
		if (!this.answered) {
			ClientPlayNetworking.send(new Lineage.Answer(Lineage.NOT_YET));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		Ui.panel(graphics, x, y, W, panelH(), ACCENT);
		Ui.line(graphics, this.font, this.title, x + PAD, y + 8, W - 2 * PAD, ACCENT);
		Ui.rule(graphics, x + 6, x + W - 6, y + 21);
		int ly = y + 27;
		for (FormattedCharSequence line : this.lines) {
			graphics.text(this.font, line, x + PAD, ly, Ui.TEXT);
			ly += Ui.LINE;
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		for (Para p : this.paras) {
			if (!p.tip().isEmpty() && Ui.over(mouseX, mouseY, x + PAD, y + 27 + p.from() * Ui.LINE, W - 2 * PAD, (p.to() - p.from()) * Ui.LINE)) {
				Ui.hover(graphics, this.font, p.text(), p.tip(), mouseX, mouseY);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int panelH() {
		return 27 + this.lines.size() * Ui.LINE + 2 * BUTTON_H + GAP + PAD + 4;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}
}
