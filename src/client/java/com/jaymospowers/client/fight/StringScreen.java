package com.jaymospowers.client.fight;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.core.within.WithinEditor;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Fists;
import com.jaymospowers.fight.Move;
import com.jaymospowers.fight.Strings;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

public final class StringScreen extends Screen {
	private static final int HEIGHT = 210;
	private final Style style;
	private final List<Integer> picks;
	/** What each place cycles through: every stroke of a weapon's, or the bare-handed blows its owner has learnt. */
	private final List<Integer> offers;
	private boolean otherGrip;
	private final WithinEditor.Page page;
	private int slot;
	private Move showing;
	private long began;

	public static void register() {
		ExecutionsScreen.register();
		ClientPlayNetworking.registerGlobalReceiver(WithinEditor.Page.TYPE, (page, ctx) -> {
			WithinEditor row = page.row();
			if (row.style() < Style.values().length) {
				ctx.client().gui.setScreen(new StringScreen(Style.values()[row.style()], page));
			}
		});
	}

	private StringScreen(Style style, WithinEditor.Page page) {
		super(text("title", text(style.name().toLowerCase(Locale.ROOT))));
		this.style = style;
		this.page = page;
		this.picks = new ArrayList<>(page.row().picks());
		this.offers = style == Style.FIST ? page.row().offers() : java.util.stream.IntStream.range(0, style.moves.length).boxed().toList();
		var player = net.minecraft.client.Minecraft.getInstance().player;
		this.otherGrip = player != null && com.jaymospowers.fight.Wield.swapped(player);
	}

	private static Component text(String id, Object... args) {
		return Component.translatable("screen.jaymospowers.string." + id, args);
	}

	private int panelWidth() {
		return Math.min(468, this.width - 8);
	}

	private int figureWidth() {
		return Math.clamp(panelWidth() - 350, 76, 112);
	}

	private Component label(int i) {
		int choice = this.picks.get(i);
		if (i >= Strings.PLACES) {
			return choice < 0 ? text("none") : text("ability", choice + 1);
		}
		if (this.style == Style.FIST) {
			return choice < 0 ? text("auto") : text("blow." + this.style.moves[choice].clip().name().toLowerCase(Locale.ROOT));
		}
		int move = choice < 0 ? Strings.usual(this.style, i) : choice;
		return choice < 0 ? text("default", move + 1) : text("move", move + 1, this.style.moves[move].duration());
	}

	@Override
	protected void init() {
		int width = panelWidth(), x = (this.width - width) / 2, y = (this.height - HEIGHT) / 2;
		int half = (width - 87 - figureWidth()) / 2;
		for (int i = 0; i < this.picks.size(); i++) {
			int slot = i;
			boolean link = i >= Strings.PLACES;
			int left = x + 68 + (link ? half + 5 : 0);
			addRenderableWidget(FlatButton.builder(label(i), button -> {
				this.slot = slot % Strings.PLACES;
				int now = this.picks.get(slot), at = link ? now : this.offers.indexOf(now);
				this.picks.set(slot, at + 1 >= (link ? 4 : this.offers.size()) ? -1 : link ? at + 1 : this.offers.get(at + 1));
				button.setMessage(label(slot));
			}).bounds(left, y + 38 + i % Strings.PLACES * 21, half, 18).build()).active = !link || FightModules.ABILITY_LINKS;
		}
		int wide = (width - 22) / 3;
		addRenderableWidget(FlatButton.builder(grip(), b -> {
			this.otherGrip = !this.otherGrip;
			ClientPlayNetworking.send(new com.jaymospowers.fight.Wield.Choose(this.otherGrip));
			b.setMessage(grip());
		}).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.jaymospowers.within.grip.tip")))
			.bounds(x + 7, y + 162, wide, 18).build()).active = FightModules.GRIPS;
		addRenderableWidget(FlatButton.builder(text("bare"), b -> {
			send(false);
			ClientPlayNetworking.send(new WithinEditor.Ask(Style.FIST.ordinal()));
		}).bounds(x + 11 + wide, y + 162, wide, 18).build()).active = FightModules.FISTS && this.style != Style.FIST;
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.within.page.executions"), b -> {
			send(false);
			ExecutionsScreen.open(this.style);
		}).bounds(x + 15 + 2 * wide, y + 162, wide, 18).build()).active = FightModules.EXECUTIONS;
		int third = (width - 22) / 3;
		addRenderableWidget(FlatButton.builder(text("cancel"), b -> onClose()).bounds(x + 7, y + 184, third, 18).build());
		addRenderableWidget(FlatButton.builder(text("spar"), b -> save(true)).bounds(x + 11 + third, y + 184, third, 18).build());
		addRenderableWidget(FlatButton.builder(text("save"), b -> save(false)).bounds(x + 15 + 2 * third, y + 184, third, 18).build());
	}

	private void preview(GuiGraphicsExtractor graphics, int x, int y, int width) {
		UiStyle.recess(graphics, x, y, width, 105);
		var player = this.minecraft.player;
		if (player == null) {
			return;
		}
		int pick = this.picks.get(this.slot);
		Move move = pick < 0 ? this.style.moves[this.page.defaults().get(this.slot)]
			: this.style == Style.FIST ? Fists.selected(pick, this.slot == Strings.FINISH ? Strings.FINISH : 1) : this.style.moves[pick];
		long now = Util.getMillis();
		if (move != this.showing) {
			this.showing = move;
			this.began = now;
		}
		int stretch = this.style == Style.FIST ? Fists.RETURN_STRETCH : 1;
		float tick = (now - this.began) / 50.0F % (move.duration() + move.recovery() * stretch + 8);
		boolean returning = tick >= move.duration();
		var clip = this.style.clips.get(returning ? move.recoveryClip() : move.clip());
		var renderer = this.minecraft.getEntityRenderDispatcher().getRenderer(player);
		if (clip != null && renderer.createRenderState(player, 1.0F) instanceof AvatarRenderState state) {
			float[] pose = new float[BodyClips.CHANNELS];
			clip.sample(Math.min(clip.duration(), returning ? (tick - move.duration()) / stretch : tick), pose);
			SwingPose.preview(state, pose, this.style, this.page.weapon(), player);
			ExecutionsScreen.drawFigure(graphics, player, state, this.page.weapon(), x, y, width, 105);
		}
	}

	private Component grip() {
		return Component.translatable("screen.jaymospowers.within.grip." + (this.otherGrip ? "other" : "own"));
	}

	private void send(boolean spar) {
		ClientPlayNetworking.send(new WithinEditor(this.style.ordinal(), List.copyOf(this.picks), spar, List.of()));
	}

	private void save(boolean spar) {
		send(spar);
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
		int figure = figureWidth(), left = x + width - figure - 7;
		if (mouseX >= x + 7 && mouseX < left && mouseY >= y + 38 && mouseY < y + 38 + Strings.PLACES * 21) {
			this.slot = (mouseY - y - 38) / 21;
		}
		preview(graphics, left, y + 37, figure);
		UiStyle.line(graphics, this.font, text("keys"), x + 9, y + 146, width - 18, UiStyle.ACCENT);
		super.extractRenderState(graphics, mouseX, mouseY, partial);
	}
}
