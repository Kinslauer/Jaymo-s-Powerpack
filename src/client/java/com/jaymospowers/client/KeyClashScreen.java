package com.jaymospowers.client;

import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.client.ui.ScreenMotion;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * {@link KeyClashes}' window: one key now does more than one thing for you. A row for each, with Rebind (the next key
 * or middle or side mouse button pressed becomes its key; a key something else already uses is named first, and pressing
 * it again takes it anyway) and Unbind, then Keep both (never asks about these again) and Later (Escape too).
 * <p>
 * The header counts this run's clashes ("Clash 2 of 4"). A window that takes over from the last one slides in and its
 * edge flashes gold (Andy, 2026-12-16: "any screen that progresses should animate"), so a click that moves on to the
 * next clash never looks like it did nothing ({@link ScreenMotion}).
 */
final class KeyClashScreen extends Screen {
	private static final int W = 280, PAD = 8, ROW = 22, BUTTON_W = 56;
	private static final int ACCENT = UiStyle.GOLD;

	private final String key;
	private List<KeyMapping> sharing;
	private List<FormattedCharSequence> lines = List.of();
	/** The row waiting for its new key, or -1. */
	private int capturing = -1;
	/** A key pressed for {@link #capturing} that something else uses, and what uses it. */
	private InputConstants.@Nullable Key taken;
	private List<KeyMapping> takenBy = List.of();
	/** Later was clicked: the bottom row asks next clash or skip all (Andy, 2026-12-16). */
	private boolean later;
	/** Which clash of this run this is, and how many there are (with the ones still waiting). */
	private final int number, total;
	private final ScreenMotion.Slide slide = new ScreenMotion.Slide();
	private final ScreenMotion.Flash flash = new ScreenMotion.Flash();

	KeyClashScreen(String key, List<KeyMapping> sharing, int number, int total, boolean handedOver) {
		super(Component.translatable("screen.jaymospowers.key_clash"));
		this.key = key;
		this.sharing = new ArrayList<>(sharing);
		this.number = number;
		this.total = total;
		if (handedOver) {
			// it takes over from the last window: it slides in and its edge flashes, so the change shows
			this.slide.go(1);
			this.flash.go();
		}
	}

	private Component keyName() {
		return keyName(InputConstants.getKey(this.key));
	}

	/**
	 * A key's name, readable: a key named by one mark (the full stop, a comma, a bracket) reads as that mark in quotes and
	 * "key" (a clip of 2026-12-16 showed ". now does more than one thing").
	 */
	static Component keyName(InputConstants.Key key) {
		Component name = key.getDisplayName();
		String s = name.getString();
		if (s.length() == 1 && !Character.isLetterOrDigit(s.charAt(0))) {
			return Component.translatable("screen.jaymospowers.key_clash.mark_key", s);
		}
		return name;
	}

	/**
	 * A key mapping's group, readable: a mod that never named its group shows its raw lang key
	 * ({@code key.category.vectorbots.key}); then the mod's own name stands in for it.
	 */
	static String category(KeyMapping mapping) {
		Component label = mapping.getCategory().label();
		String s = label.getString();
		if (label.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t && s.equals(t.getKey())) {
			String[] parts = s.split("\\.");
			String mod = parts.length > 2 ? parts[2] : s;
			return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(mod).map(c -> c.getMetadata().getName())
				.orElse(mod.isEmpty() ? s : Character.toUpperCase(mod.charAt(0)) + mod.substring(1));
		}
		return s;
	}

	/** The header's second line: the key, then "Clash 2 of 4" when this run has more than one. */
	private Component subtitle() {
		return this.total > 1 ? Component.translatable("screen.jaymospowers.key_clash.count", keyName(), this.number, this.total) : keyName();
	}

	@Override
	public void removed() {
		super.removed();
		KeyClashes.closed(this.minecraft);
	}

	/** "One key, two moves", or the count when more share it. */
	private Component heading() {
		return this.sharing.size() > 2 ? Component.translatable("screen.jaymospowers.key_clash.many", this.sharing.size()) : this.title;
	}

	private int panelH() {
		return UiStyle.HEADER + this.lines.size() * (UiStyle.LINE + 2) + PAD + this.sharing.size() * ROW + PAD + UiStyle.BUTTON_H + PAD;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	private int rowsTop() {
		return top() + UiStyle.HEADER + this.lines.size() * (UiStyle.LINE + 2) + PAD;
	}

	@Override
	protected void init() {
		Component body = this.capturing < 0 ? Component.translatable(this.sharing.size() > 2 ? "screen.jaymospowers.key_clash.body_many" : "screen.jaymospowers.key_clash.body", keyName())
			: this.taken != null ? Component.translatable("screen.jaymospowers.key_clash.taken", keyName(this.taken), names(this.takenBy))
			: Component.translatable("screen.jaymospowers.key_clash.press", Component.translatable(this.sharing.get(this.capturing).getName()));
		this.lines = this.font.split(body, W - PAD * 2);
		int x = left();
		int y = rowsTop();
		for (int i = 0; i < this.sharing.size(); i++) {
			int row = i;
			int by = y + i * ROW + (ROW - UiStyle.BUTTON_H) / 2;
			FlatButton rebind = FlatButton.builder(Component.translatable(this.capturing == row ? "screen.jaymospowers.key_clash.waiting"
				: "screen.jaymospowers.key_clash.rebind"), b -> {
					this.capturing = this.capturing == row ? -1 : row;
					this.taken = null;
					rebuildWidgets();
				}).bounds(x + W - PAD - BUTTON_W * 2 - 4, by, BUTTON_W, UiStyle.BUTTON_H).build();
			addRenderableWidget(rebind);
			addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.key_clash.unbind"),
				b -> set(this.sharing.get(row), InputConstants.UNKNOWN)).bounds(x + W - PAD - BUTTON_W, by, BUTTON_W, UiStyle.BUTTON_H).build());
		}
		int bottom = top() + panelH() - PAD - UiStyle.BUTTON_H;
		int half = (W - PAD * 3) / 2;
		if (this.later) {
			// Later: open the next clash now, or skip every clash still waiting
			addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.key_clash.next"), b -> onClose())
				.bounds(x + PAD, bottom, half, UiStyle.BUTTON_H).build());
			addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.key_clash.skip_all"), b -> {
				KeyClashes.skipAll();
				onClose();
			}).bounds(x + PAD * 2 + half, bottom, half, UiStyle.BUTTON_H).build());
			return;
		}
		addRenderableWidget(FlatButton.builder(Component.translatable(this.sharing.size() > 2 ? "screen.jaymospowers.key_clash.keep_all"
			: "screen.jaymospowers.key_clash.keep"), b -> {
			KeyClashes.keepBoth(this.sharing);
			onClose();
		}).bounds(x + PAD, bottom, half, UiStyle.BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.key_clash.later"), b -> {
			// nothing else waiting: Later just closes
			if (this.minecraft.player == null || KeyClashes.waiting(this.minecraft, this.minecraft.player) == 0) {
				onClose();
				return;
			}
			this.later = true;
			rebuildWidgets();
		}).bounds(x + PAD * 2 + half, bottom, half, UiStyle.BUTTON_H).build());
	}

	private static Component names(List<KeyMapping> mappings) {
		var out = Component.empty();
		for (int i = 0; i < mappings.size(); i++) {
			if (i > 0) {
				out.append(", ");
			}
			out.append(Component.translatable(mappings.get(i).getName()));
		}
		return out;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE || this.capturing < 0) {
			if (event.key() == InputConstants.KEY_ESCAPE && this.capturing >= 0) {
				this.capturing = -1;
				this.taken = null;
				rebuildWidgets();
				return true;
			}
			return super.keyPressed(event);
		}
		pressed(InputConstants.getKey(event));
		return true;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// left and right click work the buttons; the middle and side buttons can be the key
		if (this.capturing >= 0 && event.button() > 1) {
			pressed(InputConstants.Type.MOUSE.getOrCreate(event.button()));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** A key pressed for the row waiting: taken, it's named first; pressed again (or free), it's set. */
	private void pressed(InputConstants.Key pressed) {
		KeyMapping mapping = this.sharing.get(this.capturing);
		if (this.minecraft.player != null && !pressed.equals(this.taken)) {
			List<KeyMapping> others = KeyClashes.alsoOn(this.minecraft, this.minecraft.player, pressed, mapping);
			if (!others.isEmpty()) {
				this.taken = pressed;
				this.takenBy = others;
				rebuildWidgets();
				return;
			}
		}
		set(mapping, pressed);
	}

	private void set(KeyMapping mapping, InputConstants.Key to) {
		mapping.setKey(to);
		KeyMapping.resetMapping();
		this.minecraft.options.save();
		if (to.equals(InputConstants.UNKNOWN)) {
			// (unbound here on purpose: the unbound-key question stays quiet about it this session)
			UnboundKeyAsk.asked(mapping);
		}
		this.capturing = -1;
		this.taken = null;
		this.sharing = this.minecraft.player == null ? List.of() : KeyClashes.clashing(this.minecraft, this.minecraft.player, this.key);
		if (this.sharing.size() < 2) {
			onClose();
			return;
		}
		// one of three or more left: the rest slide into place
		this.slide.go(1);
		rebuildWidgets();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left();
		int y = top();
		UiStyle.panel(graphics, x, y, W, panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, W, null, heading(), subtitle(), ACCENT, 0);
		// the frame and title stay; what's under them slides in
		this.slide.begin(graphics, x + 1, y + UiStyle.HEADER - 2, x + W - 1, y + panelH() - 1);
		int ty = y + UiStyle.HEADER;
		for (FormattedCharSequence line : this.lines) {
			graphics.text(this.font, line, x + PAD, ty, this.taken != null ? UiStyle.BAD : UiStyle.TEXT);
			ty += UiStyle.LINE + 2;
		}
		int ry = rowsTop();
		int room = W - PAD * 2 - BUTTON_W * 2 - 8;
		for (int i = 0; i < this.sharing.size(); i++) {
			KeyMapping mapping = this.sharing.get(i);
			int rowY = ry + i * ROW;
			graphics.fill(x + PAD - 2, rowY, x + W - PAD + 2, rowY + ROW - 2, i == this.capturing ? UiStyle.ROW_PICKED : i % 2 == 0 ? UiStyle.ROW : UiStyle.ROW_ALT);
			graphics.text(this.font, this.font.plainSubstrByWidth(Component.translatable(mapping.getName()).getString(), room), x + PAD, rowY + 2, UiStyle.TEXT);
			graphics.text(this.font, this.font.plainSubstrByWidth(category(mapping), room), x + PAD, rowY + 2 + UiStyle.LINE + 1, UiStyle.HINT);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		this.slide.end(graphics);
		this.flash.draw(graphics, x, y, W, panelH(), ACCENT);
	}
}
