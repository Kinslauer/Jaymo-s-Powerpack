package com.jaymospowers.client.past;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.past.CaseRoom;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The board of the Farwatch and their Patrol: the case you're on first, then what else is pinned there, each with what's known of it and a button. */
public class CaseBoardScreen extends Screen {
	private static final int MAX_W = 320, ROW = 58, BUTTON_W = 64, ACCENT = 0xFFE0C8B0, LINES = 4, SERGEANT = 2;

	private final CaseRoom.Board board;
	/** The rows, top to bottom, and which is the one you're on (the first, if you're on one). */
	private final List<CaseRoom.Entry> rows = new ArrayList<>();

	public CaseBoardScreen(CaseRoom.Board board) {
		super(Component.translatable("screen.jaymospowers.case.title"));
		this.board = board;
		board.on().ifPresent(this.rows::add);
		this.rows.addAll(board.board());
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(CaseRoom.Board.TYPE, (payload, context) -> context.client().gui.setScreen(new CaseBoardScreen(payload)));
	}

	private int panelW() {
		return Math.min(MAX_W, this.width - 12);
	}

	private int rowH() {
		return Math.min(ROW, (this.height - UiStyle.HEADER - 16) / Math.max(1, this.rows.size()));
	}

	private int panelH() {
		return UiStyle.HEADER + Math.max(1, this.rows.size()) * rowH() + 6;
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
		int on = this.board.on().isPresent() ? 1 : 0;
		for (int i = 0; i < this.rows.size(); i++) {
			int index = i - on;
			addRenderableWidget(FlatButton.builder(Component.translatable(index < 0 ? "screen.jaymospowers.case.back" : "screen.jaymospowers.case.take"),
				b -> ClientPlayNetworking.send(new CaseRoom.Take(index))).bounds(left() + panelW() - BUTTON_W - 10, rowY(i) + 3, BUTTON_W, 12).build());
			if (index < 0 && this.board.way()) {
				addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.case.way"), b -> {
					ClientPlayNetworking.send(new CaseRoom.Take(CaseRoom.WAY));
					onClose();
				}).bounds(left() + panelW() - BUTTON_W * 2 - 14, rowY(i) + 3, BUTTON_W, 12).build());
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top(), w = panelW(), h = rowH();
		Component rank = Component.translatable("screen.jaymospowers.case.rank." + this.board.rank());
		UiStyle.panel(graphics, x, y, w, panelH(), ACCENT);
		UiStyle.header(graphics, this.font, x, y, w, new ItemStack(CaseRoom.BOARD), this.title, !this.board.joined() && this.board.patrol().isPresent() ? service(this.board.patrol().get())
			: this.board.next() > 0 ? Component.translatable("screen.jaymospowers.case.sub.next", rank, this.board.closed(), this.board.next())
			: Component.translatable("screen.jaymospowers.case.sub", rank, this.board.closed()), ACCENT, 0);
		if (this.rows.isEmpty()) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.case.none"), x + 12, rowY(0) + 6, w - 24, UiStyle.TEXT);
		}
		for (int i = 0; i < this.rows.size(); i++) {
			int ry = rowY(i);
			boolean on = i == 0 && this.board.on().isPresent();
			UiStyle.row(graphics, x + 6, ry, x + w - 6, ry + h - 2, i, UiStyle.over(mouseX, mouseY, x + 6, ry, w - 12, h - 2));
			UiStyle.line(graphics, this.font, this.rows.get(i).title(), x + 12, ry + 5, w - BUTTON_W * (on && this.board.way() ? 2 : 1) - 38, on ? UiStyle.GOLD : UiStyle.TEXT);
			UiStyle.wrapped(graphics, this.font, this.rows.get(i).text(), x + 12, ry + 18, w - 24, Math.min(LINES, (h - 20) / UiStyle.LINE), UiStyle.LINE, UiStyle.DIM, false);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (UiStyle.over(mouseX, mouseY, x, y, w, UiStyle.HEADER)) {
			CaseRoom.Service patrol = this.board.patrol().orElse(null);
			if (this.board.joined() || patrol == null) {
				Component reach = Component.translatable("screen.jaymospowers.case.reach." + this.board.rank());
				UiStyle.hover(graphics, this.font, rank, patrol == null ? reach : reach.copy().append(" ").append(service(patrol)), mouseX, mouseY);
			} else {
				UiStyle.hover(graphics, this.font, Component.translatable("screen.jaymospowers.case.patrol.closed", patrol.arrests(), this.board.closed()),
					Component.translatable("screen.jaymospowers.case.patrol.hint" + (patrol.next() > 0 && patrol.arrests() >= patrol.next() ? ".held" : patrol.rank() < SERGEANT ? ".low" : "")), mouseX, mouseY);
			}
		}
	}

	/** What somebody is in the Patrol, and how far they are from the rank after it. */
	private static Component service(CaseRoom.Service patrol) {
		Component rank = Component.translatable("patrol.jaymospowers.rank." + patrol.rank()), next = Component.translatable("patrol.jaymospowers.rank." + (patrol.rank() + 1));
		return patrol.next() == 0 ? Component.translatable("screen.jaymospowers.case.patrol.top", rank, patrol.arrests())
			: patrol.arrests() >= patrol.next() ? Component.translatable("screen.jaymospowers.case.patrol.enough", rank, patrol.arrests(), next)
			: Component.translatable("screen.jaymospowers.case.patrol", rank, patrol.arrests(), patrol.next(), next);
	}
}
