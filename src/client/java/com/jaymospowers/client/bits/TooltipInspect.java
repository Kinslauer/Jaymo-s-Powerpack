package com.jaymospowers.client.bits;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.bits.mixin.TooltipTextAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** The screen keeps its container and keyboard focus while an inspected tooltip is pinned. */
public final class TooltipInspect {
	/** A hover box: its lines, and where it was asked for and how it places itself, so a pinned box opens where it was. */
	private record Entry(Font font, List<ClientTooltipComponent> lines, boolean titled, boolean item, int x, int y,
		ClientTooltipPositioner positioner) {}
	private static final Component HINT = Component.translatable("tooltip.jaymospowers.inspect").withStyle(ChatFormatting.GRAY);
	private static Screen owner;
	private static boolean frame, toggleDown;
	private static int itemDepth, scroll, maxScroll;
	private static Entry hovered, pinned;
	private static List<ClientTooltipComponent> page = List.of();
	private static int pageWidth;
	/** Where the mouse was when the box was pinned: the screen under it is drawn as if it never moved. */
	private static int frozenX, frozenY, lastX, lastY;
	/** The screen behind a pinned box goes this dark, so it reads as paused. */
	private static final int DIM = 0xA0000000;

	private TooltipInspect() {}

	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			ScreenEvents.remove(screen).register(s -> {
				if (owner == s) reset(null);
			});
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, key) -> {
				if (owner != s || pinned == null && typing(s)) return true;
				if (inspect(key) && !key.hasShiftDown() && !key.hasControlDown() && !key.hasAltDown()
						&& (pinned != null || hovered != null)) {
					if (!toggleDown) {
						pinned = pinned == null ? hovered : null;
						pageWidth = scroll = 0;
						frozenX = lastX;
						frozenY = lastY;
						toggleDown = true;
					}
					return false;
				}
				if (pinned == null) return true;
				if (key.isEscape()) pinned = null;
				if (key.isDown()) move(12);
				if (key.isUp()) move(-12);
				return false;
			});
			ScreenKeyboardEvents.allowKeyRelease(screen).register((s, key) -> {
				if (inspect(key)) toggleDown = false;
				return true;
			});
			ScreenMouseEvents.allowMouseScroll(screen).register((s, x, y, h, v) -> {
				if (pinned == null || owner != s) return true;
				move((int)Math.round(-v * 18));
				return false;
			});
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> owner != s || pinned == null);
		});
	}

	/**
	 * The Inspect key (T unless rebound; Andy, 2026-12-18: "T ... now inspects everywhere"), the same one that looks the
	 * held weapon over in the world ({@code GunKeys}). Shift + T still shares the item ({@code ItemShareClient}).
	 */
	private static boolean inspect(net.minecraft.client.input.KeyEvent key) {
		net.minecraft.client.KeyMapping mapping = com.jaymospowers.client.armory.GunKeys.inspectKey();
		return mapping == null ? key.key() == ItemShareClient.KEY_T : !mapping.isUnbound() && mapping.matches(key);
	}

	private static void reset(Screen screen) {
		owner = screen;
		pinned = hovered = null;
		page = List.of();
		toggleDown = false;
	}

	/** The mouse position the screen should draw with: where it was when the box was pinned, while one is. */
	public static int mouseX(Screen screen, int x) {
		if (owner == screen && pinned != null) return frozenX;
		lastX = x;
		return x;
	}

	public static int mouseY(Screen screen, int y) {
		if (owner == screen && pinned != null) return frozenY;
		lastY = y;
		return y;
	}

	public static void beginFrame(Screen screen) {
		if (owner != screen) reset(screen);
		hovered = null;
		frame = screen == Minecraft.getInstance().gui.screen() && screen.width >= 48 && screen.height >= 52 && !typing(screen);
	}

	private static boolean typing(Screen screen) {
		var focus = screen.getCurrentFocusPath();
		return focus != null && focus.leafComponent().capturesInput()
			|| screen.children().stream().anyMatch(GuiEventListener::capturesInput);
	}

	public static boolean collectingScreenTooltip() { return frame; }
	public static void beginItem() { itemDepth++; }
	public static void endItem() { itemDepth--; }
	public static boolean collectingItem() { return itemDepth > 0 && Minecraft.getInstance().isSameThread(); }

	public static List<ClientTooltipComponent> preview(Font font, List<ClientTooltipComponent> lines, Identifier style, boolean item,
			int x, int y, ClientTooltipPositioner positioner) {
		if (!frame || lines.isEmpty()) return lines;
		if (pinned != null) return List.of();
		boolean packHint = style != null && style.getPath().equals("hover") && style.getNamespace().startsWith("jaymos");
		if (lines.size() == 1 && (item || !(lines.getFirst() instanceof TooltipTextAccessor)
				|| !packHint && lines.getFirst().getWidth(font) <= 150)) return lines;
		boolean titled = item || packHint && boldStart(lines.getFirst());
		hovered = new Entry(font, lines, titled, item, x, y, positioner);
		var hint = ClientTooltipComponent.create(HINT.getVisualOrderText());
		return titled ? List.of(lines.getFirst(), hint) : List.of(hint);
	}

	private static boolean boldStart(ClientTooltipComponent line) {
		if (!(line instanceof TooltipTextAccessor text)) return false;
		boolean[] bold = {false};
		text.jaymospowers$text().accept((i, style, cp) -> {
			bold[0] = style.isBold();
			return false;
		});
		return bold[0];
	}

	public static void endFrame(GuiGraphicsExtractor graphics) {
		frame = false;
		if (pinned == null) return;
		Font font = pinned.font;
		int width = Math.min(340, owner.width - 24);
		if (width < 24 || owner.height < 52) return;
		if (pageWidth != width) {
			pageWidth = width;
			page = layout(pinned, width - 24);
		}
		int content = page.stream().mapToInt(row -> row.getHeight(font)).sum();
		int height = Math.min(content + 34, owner.height - 16);
		// Baldur's Gate 3's lock: the box opens on the spot the hover box stood, grown to fit, kept on screen
		var at = pinned.positioner.positionTooltip(owner.width, owner.height, pinned.x, pinned.y, width, height);
		int x = Math.clamp(at.x(), 4, Math.max(4, owner.width - width - 4));
		int y = Math.clamp(at.y(), 4, Math.max(4, owner.height - height - 4));
		int view = height - 34;
		maxScroll = Math.max(0, content - view);
		move(0);
		graphics.nextStratum();
		graphics.fill(0, 0, owner.width, owner.height, DIM);
		UiStyle.panel(graphics, x, y, width, height, UiStyle.FRAME, 0xFF201F23);
		int top = y + 9;
		graphics.enableScissor(x + 8, top, x + width - 7, top + view);
		int rowY = top - scroll;
		for (var row : page) {
			int h = row.getHeight(font);
			if (rowY + h > top && rowY < top + view) {
				row.extractText(graphics, font, x + 10, rowY);
				row.extractImage(font, x + 10, rowY, width - 24, h, graphics);
			}
			rowY += h;
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, x + width - 5, top, view, view, content, scroll);
		graphics.text(font, Component.translatable("tooltip.jaymospowers.inspect.close"), x + 10, y + height - 16, UiStyle.TIP_INK, false);
	}

	private static void move(int delta) {
		scroll = Math.clamp(scroll + delta, 0, maxScroll);
	}

	private static List<ClientTooltipComponent> layout(Entry entry, int width) {
		List<ClientTooltipComponent> rows = new ArrayList<>();
		MutableComponent paragraph = Component.empty();
		for (int i = 0; i < entry.lines.size(); i++) {
			var line = entry.lines.get(i);
			if (!(line instanceof TooltipTextAccessor text)) {
				wrap(rows, entry.font, paragraph, width);
				paragraph = Component.empty();
				rows.add(line);
				continue;
			}
			MutableComponent part = styledText(text.jaymospowers$text());
			String value = part.getString().strip();
			boolean title = i == 0 && entry.titled;
			// Menu descriptions arrive pre-wrapped. Items also have standalone stat and enchantment rows.
			boolean prose = !value.isEmpty() && !title && (!entry.item || ".!?。！？".indexOf(value.charAt(value.length() - 1)) >= 0);
			if (prose) {
				if (!paragraph.getSiblings().isEmpty()) paragraph.append(" ");
				paragraph.append(part);
				continue;
			}
			wrap(rows, entry.font, paragraph, width);
			paragraph = Component.empty();
			wrap(rows, entry.font, part, width);
			if (title || value.isEmpty()) rows.add(ClientTooltipComponent.create(FormattedCharSequence.EMPTY));
		}
		wrap(rows, entry.font, paragraph, width);
		return rows;
	}

	// The renderer has already applied language ordering. Wrap those glyphs without reordering them again.
	private static MutableComponent styledText(FormattedCharSequence sequence) {
		MutableComponent result = Component.empty();
		StringBuilder run = new StringBuilder();
		Style[] last = {Style.EMPTY};
		sequence.accept((i, style, cp) -> {
			if (!style.equals(last[0]) && !run.isEmpty()) {
				result.append(Component.literal(run.toString()).setStyle(last[0]));
				run.setLength(0);
			}
			last[0] = style;
			run.appendCodePoint(cp);
			return true;
		});
		if (!run.isEmpty()) result.append(Component.literal(run.toString()).setStyle(last[0]));
		return result;
	}

	private static void wrap(List<ClientTooltipComponent> rows, Font font, Component paragraph, int width) {
		if (paragraph.getSiblings().isEmpty()) return;
		for (var line : font.splitIgnoringLanguage(paragraph, width)) {
			List<FormattedCharSequence> runs = new ArrayList<>();
			line.visit((style, text) -> {
				runs.add(FormattedCharSequence.forward(text, style));
				return Optional.empty();
			}, Style.EMPTY);
			rows.add(ClientTooltipComponent.create(FormattedCharSequence.composite(runs)));
		}
	}
}
