package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** Index zero is a8. Uppercase pieces are White. A village game promotes to a queen by default. */
final class VillageChess {
	private final char[] squares;
	private int castle = 15, pass = -1, quiet;
	private boolean white = true;

	VillageChess() {
		squares = ("rnbqkbnrpppppppp" + ".".repeat(32) + "PPPPPPPPRNBQKBNR").toCharArray();
	}

	private VillageChess(VillageChess board) {
		squares = board.squares.clone();
		castle = board.castle;
		pass = board.pass;
		quiet = board.quiet;
		white = board.white;
	}

	String board() {
		return new String(squares);
	}

	String position() {
		return board() + "/" + white + "/" + castle + "/" + pass;
	}

	boolean draw() {
		int minors = 0;
		for (char c : squares) {
			switch (Character.toLowerCase(c)) {
				case 'q', 'p', 'r' -> { return quiet >= 100; }
				case 'n', 'b' -> minors++;
			}
		}
		return quiet >= 100 || minors <= 1;
	}

	private static boolean owns(char c, boolean side) {
		return c != '.' && Character.isUpperCase(c) == side;
	}

	boolean checked() {
		return attacked(board().indexOf(white ? 'K' : 'k'), !white);
	}

	private boolean attacked(int to, boolean side) {
		for (int i = 0; i < 64; i++) {
			if (owns(squares[i], side) && reaches(i, to, true)) {
				return true;
			}
		}
		return false;
	}

	private boolean reaches(int from, int to, boolean attack) {
		if (from == to) {
			return false;
		}
		int dx = to % 8 - from % 8, dy = to / 8 - from / 8;
		int x = Math.abs(dx), y = Math.abs(dy);
		boolean diagonal = x == y;
		boolean straight = x == 0 || y == 0;
		switch (Character.toLowerCase(squares[from])) {
			case 'p' -> {
				int dir = squares[from] == 'P' ? -1 : 1;
				if (x == 1 && dy == dir) {
					return attack || to == pass || squares[to] != '.';
				}
				return !attack && x == 0 && squares[to] == '.' && (dy == dir
					|| dy == 2 * dir && from / 8 == (dir == -1 ? 6 : 1) && squares[from + 8 * dir] == '.');
			}
			case 'n' -> { return x * y == 2; }
			case 'k' -> {
				if (x <= 1 && y <= 1) {
					return true;
				}
				if (attack || y != 0 || x != 2 || from != (white ? 60 : 4)) {
					return false;
				}
				int d = Integer.signum(dx);
				int flag = (d > 0 ? 1 : 2) * (white ? 1 : 4);
				return (castle & flag) != 0 && squares[from + d] == '.' && squares[to] == '.'
					&& (d > 0 || squares[from - 3] == '.') && !checked() && !attacked(from + d, !white);
			}
			case 'r' -> { if (!straight) return false; }
			case 'b' -> { if (!diagonal) return false; }
			case 'q' -> { if (!straight && !diagonal) return false; }
			default -> { return false; }
		}
		int step = Integer.signum(dx) + Integer.signum(dy) * 8;
		for (int i = from + step; i != to; i += step) {
			if (squares[i] != '.') {
				return false;
			}
		}
		return true;
	}

	private void revoke(int square) {
		castle &= ~switch (square) {
			case 0 -> 8;
			case 7 -> 4;
			case 56 -> 2;
			case 63 -> 1;
			case 4 -> 12;
			case 60 -> 3;
			default -> 0;
		};
	}

	/** Only called for generated moves. */
	VillageChess play(int move) {
		VillageChess next = new VillageChess(this);
		int from = move / 64, to = move % 64;
		char c = squares[from];
		boolean pawn = Character.toLowerCase(c) == 'p';
		next.quiet = pawn || squares[to] != '.' ? 0 : quiet + 1;
		next.revoke(from);
		next.revoke(to);
		next.pass = pawn && Math.abs(to - from) == 16 ? (from + to) / 2 : -1;
		if (pawn && to == pass) {
			next.squares[to + (white ? 8 : -8)] = '.';
		}
		if (Character.toLowerCase(c) == 'k' && Math.abs(from - to) == 2) {
			int rook = to > from ? from + 3 : from - 4;
			next.squares[(from + to) / 2] = squares[rook];
			next.squares[rook] = '.';
		}
		next.squares[from] = '.';
		next.squares[to] = pawn && (to < 8 || to >= 56) ? (white ? 'Q' : 'q') : c;
		next.white = !white;
		return next;
	}

	List<Integer> moves() {
		List<Integer> legal = new ArrayList<>();
		for (int from = 0; from < 64; from++) {
			if (!owns(squares[from], white)) continue;
			for (int to = 0; to < 64; to++) {
				if (owns(squares[to], white) || !reaches(from, to, false)) continue;
				int move = from * 64 + to;
				VillageChess next = play(move);
				if (!next.attacked(next.board().indexOf(white ? 'K' : 'k'), !white)) {
					legal.add(move);
				}
			}
		}
		return legal;
	}

	/** One bounded pass over legal replies, favouring safe captures, checks and central squares. */
	int reply(List<Integer> legal, RandomGenerator random) {
		double best = -100;
		int choice = -1;
		for (int move : legal) {
			int to = move % 64;
			VillageChess next = play(move);
			double score = value(squares[to]) + random.nextDouble() + (next.checked() ? 1 : 0);
			if (next.attacked(to, !white)) score -= value(next.squares[to]);
			score -= (Math.abs(to / 8 - 3.5) + Math.abs(to % 8 - 3.5)) * 0.12;
			if (score > best) {
				best = score;
				choice = move;
			}
		}
		return choice;
	}

	private static int value(char c) {
		return switch (Character.toLowerCase(c)) {
			case 'q' -> 9;
			case 'r' -> 5;
			case 'n', 'b' -> 3;
			case 'p' -> 1;
			default -> 0;
		};
	}
}
