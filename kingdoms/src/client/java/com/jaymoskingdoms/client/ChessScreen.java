package com.jaymoskingdoms.client;

import com.jaymoskingdoms.TableGames;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The board only offers destinations supplied by the server. */
final class ChessScreen extends Screen {
	private static final String KEY = "gui.jaymoskingdoms.chess.";
	private static final int[][] PIECES = {
		{0, 8, 28, 28, 8, 28, 62, 0, 127},
		{85, 127, 62, 28, 28, 28, 62, 0, 127},
		{12, 30, 55, 127, 99, 14, 62, 0, 127},
		{8, 28, 54, 110, 62, 8, 62, 0, 127},
		{8, 73, 107, 127, 62, 28, 62, 0, 127},
		{8, 28, 8, 62, 127, 62, 62, 0, 127}
	};
	private TableGames.Board state;
	private int selected = -1;
	private boolean sent;

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TableGames.Board.TYPE, (board, context) -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.gui.screen() instanceof ChessScreen screen) {
				screen.state = board;
				screen.sent = false;
				screen.selected = -1;
			} else if (board.result().isEmpty()) {
				mc.gui.setScreen(new ChessScreen(board));
			}
		});
	}

	private ChessScreen(TableGames.Board state) {
		super(Component.translatable(KEY + "title"));
		this.state = state;
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		if (state.result().isEmpty()) ClientPlayNetworking.send(new TableGames.Move(state.turn(), -1));
		super.onClose();
	}

	private int size() {
		return Math.clamp((Math.min(width, height) - 54) / 8, 10, 36);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		if (sent || !state.result().isEmpty()) return true;
		int cell = size();
		int x = (int)event.x() - (width / 2 - 4 * cell);
		int y = (int)event.y() - (height / 2 - 4 * cell);
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || x < 0 || y < 0 || x >= 8 * cell || y >= 8 * cell) {
			selected = -1;
			return true;
		}
		int at = y / cell * 8 + x / cell;
		int move = selected * 64 + at;
		if (selected >= 0 && state.moves().contains(move)) {
			sent = true;
			ClientPlayNetworking.send(new TableGames.Move(state.turn(), move));
		} else {
			selected = at != selected && state.moves().stream().anyMatch(m -> m / 64 == at) ? at : -1;
		}
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial) {
		super.extractRenderState(g, mouseX, mouseY, partial);
		int cell = size(), left = width / 2 - cell * 4, top = height / 2 - cell * 4;
		g.fill(left - 5, top - 5, left + cell * 8 + 5, top + cell * 8 + 5, 0xff382719);
		g.fill(left - 2, top - 2, left + cell * 8 + 2, top + cell * 8 + 2, 0xffc59953);
		String status = !state.result().isEmpty() ? state.result() : state.check() ? "check" : "title";
		g.centeredText(font, Component.translatable(KEY + status).getString(), width / 2, top - 18, 0xffffe3a7);
		g.centeredText(font, Component.translatable(KEY + "exit").getString(), width / 2, top + 8 * cell + 10, 0xfff8e9c5);
		for (int i = 0; i < 64; i++) {
			int row = i / 8, col = i % 8, x = left + col * cell, y = top + row * cell;
			int colour = (row + col) % 2 == 0 ? 0xffd6b984 : 0xff886040;
			if (state.last() >= 0 && (i == state.last() / 64 || i == state.last() % 64)) colour = 0xffb68b39;
			if (i == selected) colour = 0xffe5a744;
			if (selected >= 0 && state.moves().contains(selected * 64 + i)) colour = 0xff589879;
			g.fill(x, y, x + cell, y + cell, colour);
			if (mouseX >= x && mouseX < x + cell && mouseY >= y && mouseY < y + cell) {
				g.fill(x, y, x + cell, y + cell, 0x44ffffff);
			}
			char piece = state.squares().charAt(i);
			int type = "prnbqk".indexOf(Character.toLowerCase(piece));
			if (type < 0) continue;
			int scale = Math.max(1, cell / 11);
			int ink = Character.isUpperCase(piece) ? 0xfffff5d6 : 0xff201829;
			for (int line = 0; line < 9; line++) {
				int bits = PIECES[type][line];
				for (int bit = 0; bit < 7; bit++) {
					if ((bits & (64 >> bit)) == 0) continue;
					int a = x + (cell - 7 * scale) / 2 + bit * scale;
					int b = y + (cell - 9 * scale) / 2 + line * scale;
					g.fill(a, b + 1, a + scale, b + scale + 1, 0x77000000);
					g.fill(a, b, a + scale, b + scale, ink);
				}
			}
		}
	}
}
