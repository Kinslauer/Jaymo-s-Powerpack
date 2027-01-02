package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.jaymoskingdoms.starlight.boss.GatekeeperTalk;
import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The Gatekeeper's talk (our own screen after Eternal Starlight's dialogue, MIT, LeoMinecraftModding): his line, and the
 * answers to it. Challenge (he asks you're sure), trade (only once he's let you pass), send him off (he asks you're sure),
 * or never mind; and once worlds have met, face him with it, and, beaten for it, say what's to be done with him. Each line he says makes him gesture; whatever is chosen reaches him when the screen closes.
 */
final class GatekeeperScreen extends Screen {
	private static final int W = 260, PAD = 8, BUTTON_W = 120, GAP = 3;
	/** The most answers in one column. */
	private static final int ROWS = 7;
	/** What he fights with, by the patron he had it from: the Anvil-Father, the Huntsman, the Hearthkeeper, the Deep Mother, the Warden, the Sun, the Whisperer. */
	private static final List<String> PORTIONS = List.of("weapons", "bow", "rising", "gates", "watch", "root", "fire");

	private final GatekeeperTalk.Open open;
	private final int entity;
	private final boolean permitted;
	private Component line;
	/** Where the panel starts, so that the line and every answer under it fit on the screen. */
	private int top;
	private int choice = TheGatekeeper.NOTHING;

	GatekeeperScreen(GatekeeperTalk.Open open) {
		super(Component.translatable("entity.jaymoskingdoms.the_gatekeeper"));
		this.open = open;
		this.entity = open.entity();
		this.permitted = open.permitted();
		this.line = say(open.beaten() ? "beaten" : "intro");
	}

	private static Component say(String key) {
		return Component.translatable("gui.jaymoskingdoms.gatekeeper." + key);
	}

	private record Choice(String key, Runnable then) {
	}

	@Override
	protected void init() {
		this.intro();
	}

	private void show(Component line, List<Choice> choices) {
		this.line = line;
		ClientPlayNetworking.send(new GatekeeperTalk.Talk(this.entity));
		this.clearWidgets();
		// (one column, as wide as its longest answer; the seven patrons' portions two to a row)
		int columns = choices.size() > ROWS ? 2 : 1;
		int widest = choices.stream().mapToInt(c -> this.font.width(say(c.key()))).max().orElse(0) + PAD * 2;
		int w = Math.clamp(widest, BUTTON_W, (W - (columns - 1) * GAP) / columns);
		int rows = (choices.size() + columns - 1) / columns;
		int tall = PAD * 3 + Ui.LINE + this.lines().size() * Ui.LINE + rows * (Ui.BUTTON_H + GAP);
		this.top = Math.max(PAD, Math.min(this.height / 3, this.height - PAD - tall));
		int left = (this.width - columns * w - (columns - 1) * GAP) / 2;
		int y = this.textBottom() + PAD;
		for (int i = 0; i < choices.size(); i++) {
			Choice c = choices.get(i);
			this.addRenderableWidget(FlatButton.builder(say(c.key()), b -> c.then().run())
				.bounds(left + i % columns * (w + GAP), y + i / columns * (Ui.BUTTON_H + GAP), w, Ui.BUTTON_H).build()
				// (they stand under the panel, over whatever he stands before: a flat one's dark words were lost there)
				.vanilla());
		}
	}

	private void intro() {
		if (this.open.beaten()) {
			this.beaten();
			return;
		}
		List<Choice> choices = new ArrayList<>(List.of(
			new Choice("challenge", () -> this.show(say(this.permitted ? "rematch" : "challenge_confirm"),
				List.of(new Choice("challenge", () -> this.close(TheGatekeeper.CHALLENGE)), new Choice("do_not", this::intro)))),
			new Choice("trade", () -> {
				if (this.permitted) {
					this.close(TheGatekeeper.TRADE);
				} else {
					this.show(say("deny_trade"), List.of(new Choice("confirm", () -> this.close(TheGatekeeper.NOTHING))));
				}
			}),
			new Choice("leave", () -> this.show(say("leave_confirm"),
				List.of(new Choice("leave", () -> this.close(TheGatekeeper.LEAVE)), new Choice("do_not", this::intro)))),
			new Choice("nothing", () -> this.show(say("farewell"), List.of(new Choice("confirm", () -> this.close(TheGatekeeper.NOTHING)))))));
		if (this.open.wrong() != 0) {
			choices.addFirst(new Choice("accuse", () -> this.show(say("accused"), List.of(
				new Choice("why", () -> this.taken("why_answer")),
				new Choice("fight", () -> this.close(TheGatekeeper.ACCUSE)), new Choice("not_yet", this::intro)))));
		}
		// (he says whose he is to anybody; what it means only comes out once he's faced with what he did)
		choices.add(choices.size() - 2, new Choice("serve", () -> this.show(say("serve_answer"), List.of(new Choice("back", this::intro)))));
		if (this.open.quietHand()) {
			choices.addFirst(new Choice("quiet_hand", () -> this.show(say("quiet_answer"), List.of(new Choice("back", this::intro)))));
		}
		this.show(say("intro"), choices);
	}

	/** Faced with it, he says {@code key}, and can be asked how he took what he has from the patrons ({@link GatekeeperTalk}) or pressed on why he breaks worlds. */
	private void taken(String key) {
		this.show(say(key), List.of(
			new Choice("how", () -> this.taken("how_answer")),
			new Choice("portions", () -> this.portions("portions_answer")),
			// (once he's told of those he killed, what he had from them)
			key.equals("killed_answer") ? new Choice("theirs", () -> this.taken("theirs_answer")) : new Choice("killed", () -> this.taken("killed_answer")),
			new Choice("know", () -> this.taken("know_answer")),
			key.equals("worse_answer") ? new Choice("lying", () -> this.taken("lying_answer")) : new Choice("worse", () -> this.taken("worse_answer")),
			new Choice("fight", () -> this.close(TheGatekeeper.ACCUSE)),
			new Choice("not_yet", this::intro)));
	}

	/** What each of the seven he fooled gave him, and the Truth, which he couldn't fool. */
	private void portions(String key) {
		List<Choice> choices = new ArrayList<>();
		for (String of : PORTIONS) {
			choices.add(new Choice("portion." + of, () -> this.portions("portion." + of + ".answer")));
		}
		choices.add(new Choice("portion.truth", () -> this.portions("portion.truth.answer")));
		choices.add(new Choice("back", () -> this.taken("how_answer")));
		this.show(say(key), choices);
	}

	/** Beaten in earnest: he undoes it, or is finished by whoever beat him. */
	private void beaten() {
		boolean joined = this.open.wrong() == 2, lost = this.open.wrong() == 1;
		List<Choice> choices = new ArrayList<>();
		if (joined || lost) {
			choices.add(new Choice(joined ? "free_joined" : "free_lost", () -> this.close(TheGatekeeper.FREE)));
		} else {
			choices.add(new Choice("spare", () -> this.close(TheGatekeeper.FREE)));
		}
		if (this.open.mine()) {
			choices.add(new Choice("slay", () -> this.show(say("slay_confirm"), List.of(new Choice("slay", () -> this.close(TheGatekeeper.SLAY)), new Choice("do_not", this::intro)))));
		}
		choices.add(new Choice("not_yet", () -> this.close(TheGatekeeper.NOTHING)));
		this.show(say(joined ? "beaten_joined" : lost ? "beaten_lost" : "beaten"), choices);
	}

	private void close(int choice) {
		this.choice = choice;
		this.onClose();
	}

	@Override
	public void removed() {
		ClientPlayNetworking.send(new GatekeeperTalk.Answer(this.entity, this.choice));
		super.removed();
	}

	private List<FormattedCharSequence> lines() {
		return this.font.split(this.line, W - PAD * 2);
	}

	private int textBottom() {
		return this.top + PAD * 2 + Ui.LINE + this.lines().size() * Ui.LINE;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = (this.width - W) / 2, y = this.top;
		List<FormattedCharSequence> lines = this.lines();
		Ui.panel(graphics, x, y, W, PAD * 2 + Ui.LINE + lines.size() * Ui.LINE + 2, Ui.GOLD);
		Ui.line(graphics, this.font, this.title, x + PAD, y + PAD - 2, W - PAD * 2, Ui.GOLD);
		for (int i = 0; i < lines.size(); i++) {
			graphics.text(this.font, lines.get(i), x + PAD, y + PAD + Ui.LINE + 2 + i * Ui.LINE, Ui.DIM);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
