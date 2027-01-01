package com.jaymospowers.client.power.web;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.web.AllBlack;
import com.jaymospowers.power.web.WebSymbioteSettings.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The symbiote's Settings, opened from its Status page ({@link WebSymbioteStatusScreen}): one row per thing that can be
 * switched off (fidgets, jealousy, requests, hints, the edge membrane), each with what it does under its name, and a
 * click anywhere on the row flips it. Kept by {@link WebSymbioteSettingsClient}. Escape goes back to the Status page.
 */
public final class WebSymbioteSettingsScreen extends Screen {
	private static final int W = 250, ROW_H = 24, ACCENT = 0xFF8A5AB0, SWITCH_W = 30, MODEL_W = 86;
	private static final int VISUAL_ROWS = 3;

	private final Screen parent;

	/** Opens these settings over {@code parent}, which Esc goes back to (the Settings page's link). */
	public static void open(Screen parent) {
		net.minecraft.client.Minecraft.getInstance().gui.setScreen(new WebSymbioteSettingsScreen(parent));
	}

	WebSymbioteSettingsScreen(Screen parent) {
		super(Component.translatable("screen.jaymospowers.web_symbiote_settings"));
		this.parent = parent;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// no blur: the world stays in view
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	/** The settings with a row here: the All-Black's only once it's been won. */
	private List<Setting> rows() {
		List<Setting> rows = new ArrayList<>(List.of(Setting.values()));
		if (minecraft.player == null || !AllBlack.won(minecraft.player)) {
			rows.remove(Setting.ALL_BLACK);
		}
		return rows;
	}

	private int left() {
		return (width - W) / 2;
	}

	private int height() {
		return UiStyle.HEADER + (rows().size() + VISUAL_ROWS) * ROW_H + 22;
	}

	private int top() {
		return Math.max(6, (height - height()) / 2);
	}

	private int rowY(int i) {
		return top() + UiStyle.HEADER + i * ROW_H;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		int n = rows().size();
		for (int i = 0; i < n; i++) {
			if (UiStyle.over((int)event.x(), (int)event.y(), left() + 4, rowY(i), W - 8, ROW_H - 2)) {
				WebSymbioteSettingsClient.toggle(rows().get(i));
				return true;
			}
		}
		if (UiStyle.over((int)event.x(), (int)event.y(), left() + 4, rowY(n), W - 8, ROW_H - 2)) {
			WebSymbioteSettingsClient.cycleModel(event.button() == 1 ? -1 : 1);
			return true;
		}
		if (UiStyle.over((int)event.x(), (int)event.y(), left() + 4, rowY(n + 1), W - 8, ROW_H - 2)) {
			WebSymbioteSettingsClient.toggleExtraVisuals();
			return true;
		}
		if (UiStyle.over((int)event.x(), (int)event.y(), left() + 4, rowY(n + 2), W - 8, ROW_H - 2)) {
			WebSymbioteSettingsClient.toggleBlockyTendrils();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		int x = left();
		int y = top();
		UiStyle.panel(graphics, x, y, W, height(), ACCENT);
		UiStyle.header(graphics, font, x, y, W, null, title, Component.translatable("gui.jaymospowers.web_symbiote.settings.subtitle"), ACCENT, 0);
		// (Andy's menu picks, 2026-12-03) each setting's name and switch; what it does is the row's hover box
		List<Setting> all = rows();
		String hovered = null;
		for (int i = 0; i < all.size(); i++) {
			String id = all.get(i).name().toLowerCase(Locale.ROOT);
			int ry = rowY(i);
			boolean over = UiStyle.over(mouseX, mouseY, x + 4, ry, W - 8, ROW_H - 2);
			boolean off = WebSymbioteSettingsClient.isOff(all.get(i));
			UiStyle.row(graphics, x + 4, ry, x + W - 4, ry + ROW_H - 2, i, over);
			int textW = W - 20 - SWITCH_W - 8;
			UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.web_symbiote.settings." + id), x + 10, ry + 7, textW, UiStyle.TEXT);
			if (over) {
				hovered = id;
			}
			drawSwitch(graphics, x + W - 10 - SWITCH_W, ry, SWITCH_W, !off,
				Component.translatable("gui.jaymospowers.web_symbiote.settings." + (off ? "off" : "on")));
		}
		int n = all.size();
		// Suit model selector row
		int mry = rowY(n);
		boolean overModel = UiStyle.over(mouseX, mouseY, x + 4, mry, W - 8, ROW_H - 2);
		UiStyle.row(graphics, x + 4, mry, x + W - 4, mry + ROW_H - 2, n, overModel);
		UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.web_symbiote.settings.suit_model"), x + 10, mry + 7, W - 20 - MODEL_W - 8, UiStyle.TEXT);
		if (overModel) {
			hovered = "suit_model";
		}
		String modelId = WebSymbioteSettingsClient.selectedModel();
		drawSwitch(graphics, x + W - 10 - MODEL_W, mry, MODEL_W, true,
			Component.translatable("gui.jaymospowers.web_symbiote.model." + modelId));

		// Extra visuals toggle row
		int ery = rowY(n + 1);
		boolean overExtra = UiStyle.over(mouseX, mouseY, x + 4, ery, W - 8, ROW_H - 2);
		boolean extraOn = WebSymbioteSettingsClient.extraVisuals();
		UiStyle.row(graphics, x + 4, ery, x + W - 4, ery + ROW_H - 2, n + 1, overExtra);
		UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.web_symbiote.settings.extra_visuals"), x + 10, ery + 7, W - 20 - SWITCH_W - 8, UiStyle.TEXT);
		if (overExtra) {
			hovered = "extra_visuals";
		}
		drawSwitch(graphics, x + W - 10 - SWITCH_W, ery, SWITCH_W, extraOn,
			Component.translatable("gui.jaymospowers.web_symbiote.settings." + (extraOn ? "on" : "off")));

		// Blocky tendrils toggle row
		int bry = rowY(n + 2);
		boolean overBlocky = UiStyle.over(mouseX, mouseY, x + 4, bry, W - 8, ROW_H - 2);
		boolean blockyOn = WebSymbioteSettingsClient.blockyTendrils();
		UiStyle.row(graphics, x + 4, bry, x + W - 4, bry + ROW_H - 2, n + 2, overBlocky);
		UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.web_symbiote.settings.blocky_tendrils"), x + 10, bry + 7, W - 20 - SWITCH_W - 8, UiStyle.TEXT);
		if (overBlocky) {
			hovered = "blocky_tendrils";
		}
		drawSwitch(graphics, x + W - 10 - SWITCH_W, bry, SWITCH_W, blockyOn,
			Component.translatable("gui.jaymospowers.web_symbiote.settings." + (blockyOn ? "on" : "off")));

		UiStyle.lineRight(graphics, font, Component.translatable("gui.jaymospowers.web_symbiote.settings.back"), x + W - 8, y + height() - 12, 80, UiStyle.HINT);
		if (hovered != null) {
			UiStyle.hover(graphics, font, Component.translatable("gui.jaymospowers.web_symbiote.settings." + hovered),
				Component.translatable("gui.jaymospowers.web_symbiote.settings." + hovered + ".tip"), mouseX, mouseY);
		}
	}

	private void drawSwitch(GuiGraphicsExtractor graphics, int sx, int ry, int width, boolean active, Component label) {
		graphics.fill(sx, ry + 5, sx + width, ry + 17, active ? UiStyle.ROW_PICKED : UiStyle.ROW_ALT);
		graphics.outline(sx, ry + 5, width, 12, active ? ACCENT : 0x40FFFFFF);
		UiStyle.lineCentred(graphics, font, label, sx + width / 2, ry + 7, width - 2, active ? UiStyle.TEXT : UiStyle.HINT);
	}
}
