package com.jaymospowers.client.wreaths;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.wreaths.WreathEcho;
import com.jaymospowers.wreaths.WreathEchoes;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** What your echo is to do ({@link WreathEchoes}): a job to a row, what it means under it, and the one it's at marked; then your pack taken home, and the echo back in the wreath. */
public final class WreathEchoScreen extends Screen {
	private static final int MAX_W = 300, ROW = 27, BUTTON_W = 62;
	/** The rows, top to bottom. */
	private static final int[] ROWS = {0, 1, 2, 3, 4, WreathEchoes.CARRY, WreathEchoes.BACK};

	private final WreathEchoes.Window now;

	private WreathEchoScreen(WreathEchoes.Window now) {
		super(Component.translatable("screen.jaymospowers.wreath_echo.title"));
		this.now = now;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WreathEchoes.Window.TYPE, (window, context) -> context.client().gui.setScreen(new WreathEchoScreen(window)));
	}

	private static String key(int row) {
		return "screen.jaymospowers.wreath_echo." + (row == WreathEchoes.CARRY ? "carry" : row == WreathEchoes.BACK ? "back" : WreathEcho.Job.values()[row].name().toLowerCase(Locale.ROOT));
	}

	/** Whether {@code row} can be asked of it now. */
	private boolean can(int row) {
		return switch (row) {
			case WreathEchoes.CARRY -> this.now.bed();
			case WreathEchoes.BACK -> true;
			default -> row != WreathEcho.Job.LEAD.ordinal() || this.now.here() && this.now.off() >= 0;
		};
	}

	private int panelW() {
		return Math.min(MAX_W, this.width - 12);
	}

	private int rowH() {
		return Math.min(ROW, (this.height - UiStyle.HEADER - 12) / ROWS.length);
	}

	private int panelH() {
		return UiStyle.HEADER + ROWS.length * rowH() + 6;
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - panelH()) / 2);
	}

	private int rowY(int i) {
		return top() + UiStyle.HEADER + i * rowH();
	}

	@Override
	protected void init() {
		for (int i = 0; i < ROWS.length; i++) {
			int row = ROWS[i];
			if (row != this.now.job() && can(row)) {
				addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.wreath_echo." + (row == WreathEchoes.CARRY ? "send" : row == WreathEchoes.BACK ? "call" : "do")), b -> {
					ClientPlayNetworking.send(new WreathEchoes.Order(row));
					onClose();
				}).bounds(left() + panelW() - BUTTON_W - 10, rowY(i) + (rowH() - 2 - 14) / 2, BUTTON_W, 14).build());
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top(), w = panelW(), h = rowH(), accent = 0xFF000000 | this.now.color();
		UiStyle.panel(graphics, x, y, w, panelH(), accent);
		UiStyle.line(graphics, this.font, this.title, x + 12, y + 6, w - 24, UiStyle.TEXT);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.wreath_echo." + (this.now.off() < 0 ? "away" : "off"), this.now.off(), Math.round(this.now.charge() * 100.0F)),
			x + 12, y + 17, w - 24, UiStyle.DIM);
		for (int i = 0; i < ROWS.length; i++) {
			int row = ROWS[i], ry = rowY(i);
			boolean on = row == this.now.job();
			String key = key(row), why = can(row) ? ".about" : row == WreathEchoes.CARRY || !this.now.bed() ? ".no_bed" : ".far";
			UiStyle.row(graphics, x + 6, ry, x + w - 6, ry + h - 2, i, UiStyle.over(mouseX, mouseY, x + 6, ry, w - 12, h - 2));
			UiStyle.line(graphics, this.font, Component.translatable(key), x + 12, ry + 4, w - BUTTON_W - 34, on ? accent : can(row) ? UiStyle.TEXT : UiStyle.DIM);
			UiStyle.line(graphics, this.font, on ? Component.translatable("screen.jaymospowers.wreath_echo.on") : Component.translatable(why.equals(".about") ? key + why : "screen.jaymospowers.wreath_echo" + why),
				x + 12, ry + 14, w - BUTTON_W - 34, UiStyle.DIM);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}
}
