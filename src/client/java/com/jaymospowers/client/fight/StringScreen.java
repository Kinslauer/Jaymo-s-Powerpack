package com.jaymospowers.client.fight;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.core.within.WithinEditor;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Strings;
import com.jaymospowers.fight.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class StringScreen extends Screen {
	private static final int HEIGHT = 188;
	private final Style style;
	private final List<Integer> picks;

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WithinEditor.TYPE, (row, ctx) -> {
			if (row.style() < Style.values().length) {
				ctx.client().gui.setScreen(new StringScreen(Style.values()[row.style()], row.picks()));
			}
		});
	}

	private StringScreen(Style style, List<Integer> picks) {
		super(text("title", text(style.name().toLowerCase(Locale.ROOT))));
		this.style = style;
		this.picks = new ArrayList<>(picks);
	}

	private static Component text(String id, Object... args) {
		return Component.translatable("screen.jaymospowers.string." + id, args);
	}

	private int panelWidth() {
		return Math.min(354, this.width - 8);
	}

	private Component label(int i) {
		int choice = this.picks.get(i);
		if (i >= Strings.PLACES) {
			return choice < 0 ? text("none") : text("ability", choice + 1);
		}
		int move = choice < 0 ? Strings.usual(this.style, i) : choice;
		return choice < 0 ? text("default", move + 1) : text("move", move + 1, this.style.moves[move].duration());
	}

	@Override
	protected void init() {
		int width = panelWidth(), x = (this.width - width) / 2, y = (this.height - HEIGHT) / 2;
		int half = (width - 82) / 2;
		for (int i = 0; i < this.picks.size(); i++) {
			int slot = i;
			boolean link = i >= Strings.PLACES;
			int left = x + 68 + (link ? half + 5 : 0);
			addRenderableWidget(FlatButton.builder(label(i), button -> {
				int next = this.picks.get(slot) + 1;
				this.picks.set(slot, next >= (link ? 4 : this.style.moves.length) ? -1 : next);
				button.setMessage(label(slot));
			}).bounds(left, y + 38 + i % Strings.PLACES * 21, half, 18).build()).active = !link || FightModules.ABILITY_LINKS;
		}
		int third = (width - 22) / 3;
		addRenderableWidget(FlatButton.builder(text("cancel"), b -> onClose()).bounds(x + 7, y + 162, third, 18).build());
		addRenderableWidget(FlatButton.builder(text("spar"), b -> save(true)).bounds(x + 11 + third, y + 162, third, 18).build());
		addRenderableWidget(FlatButton.builder(text("save"), b -> save(false)).bounds(x + 15 + 2 * third, y + 162, third, 18).build());
	}

	private void save(boolean spar) {
		ClientPlayNetworking.send(new WithinEditor(this.style.ordinal(), List.copyOf(this.picks), spar));
		onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
		int width = panelWidth(), x = (this.width - width) / 2, y = (this.height - HEIGHT) / 2;
		UiStyle.panel(graphics, x, y, width, HEIGHT, UiStyle.ACCENT);
		UiStyle.header(graphics, this.font, x, y, width, null, this.title, text("hint"), UiStyle.ACCENT, 0);
		for (int i = 0; i < Strings.PLACES; i++) {
			UiStyle.line(graphics, this.font, text("slot" + i), x + 10, y + 43 + i * 21, 56, UiStyle.ACCENT);
		}
		UiStyle.line(graphics, this.font, text("keys"), x + 9, y + 146, width - 18, UiStyle.ACCENT);
		super.extractRenderState(graphics, mouseX, mouseY, partial);
	}
}
