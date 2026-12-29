package com.jaymoskingdoms;

/** Standalone rules checks, without a Minecraft server. Run with assertions enabled. */
public final class VillageChessCheck {
	private static int perft(VillageChess board, int depth) {
		if (depth == 0) return 1;
		int n = 0;
		for (int move : board.moves()) n += perft(board.play(move), depth - 1);
		return n;
	}

	private static int square(String name) {
		return ('8' - name.charAt(1)) * 8 + name.charAt(0) - 'a';
	}

	private static VillageChess line(String sequence) {
		var game = new VillageChess();
		for (String pair : sequence.split(" ")) {
			int move = 64 * square(pair) + square(pair.substring(2));
			assert game.moves().contains(move) : pair;
			game = game.play(move);
		}
		return game;
	}

	public static void main(String[] args) {
		var game = new VillageChess();
		assert perft(game, 1) == 20;
		assert perft(game, 2) == 400;
		assert perft(game, 3) == 8902;
		assert perft(game, 4) == 197281;
		var mate = line("f2f3 e7e5 g2g4 d8h4");
		assert mate.checked() && mate.moves().isEmpty();
		var castle = line("e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 e1g1");
		assert castle.board().endsWith("RK.");
		var pass = line("e2e4 a7a6 e4e5 d7d5 e5d6");
		assert pass.board().charAt(square("d5")) == '.';
		assert pass.board().charAt(square("d6")) == 'P';
		var queen = line("a2a4 h7h5 a4a5 h5h4 a5a6 h4h3 a6b7 h3g2 b7a8");
		assert queen.board().charAt(0) == 'Q';
		System.out.println("Chess positions through depth four, mate, castling, en passant and promotion passed.");
	}
}
