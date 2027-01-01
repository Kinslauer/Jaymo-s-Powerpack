package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The K screen's class tab ({@link ClassTrees}): your class's level, its experience and its points on the left, its tree
 * as rows of tiles on the right (a perk's ties run up to what it needs; a crossroads' perks are joined by a dashed line).
 * Click a tile to see it, click it again to learn a rank. With a second class, the foot's button shows its tree instead.
 * (Andy's menu picks, 2026-12-03) A tile's whole text is its hover box; the left panel keeps only the picked one's name
 * and whether it can be learnt.
 *
 * <p>With Jaymo's Powers in the pack the tree is drawn in its leveling window instead ({@link ClassLevelPage}: Andy's leveling
 * picks, "the same window with today's class tree inside"), and the K screen's class tab opens that.
 */
final class ClassTreeTab {
	static final int TILE = 24, GAP_X = 68, GAP_Y = 14, SIDE = 150;
	/** Columns closer than this leave no room for names under the tiles (the Mage's sixteen): the pictures and hover boxes say. */
	private static final int NAMED_STEP = 40;
	/** Ties to a needed node more rows away than this aren't drawn (the panel names it). */
	static final int FAR_TIE = 3;
	/** Which of the player's classes the tab shows: 0 the first, 1 the second. */
	static int which;
	private static @Nullable String selected;
	private static int scroll;
	private ClassTreeTab() {
	}

	/** The class shown, or null with none (no class yet). */
	static @Nullable PlayerClass shown(@Nullable Player player) {
		if (player == null) {
			return null;
		}
		List<PlayerClass> both = Classes.both(player);
		if (both.isEmpty()) {
			return null;
		}
		return both.get(Math.min(which, both.size() - 1));
	}

	private static int colour(PlayerClass cls) {
		return 0xFF000000 | ClassTrees.colour(cls);
	}

	/** Where a node's tile sits, in the tree's area that starts at {@code left},{@code top}. */
	private static int tileX(ClassTrees.Node n, int left, int width, int wide) {
		return colX(n.col(), left, width, wide);
	}

	private static int colX(int col, int left, int width, int wide) {
		int step = step(width, wide);
		int span = wide * step;
		int x0 = left + Math.max(8, (width - span - TILE) / 2);
		return x0 + col * step;
	}

	/** The last column a tree uses, never less than the usual tab's ({@link ClassTrees#COLUMNS}). */
	private static int widest(List<ClassTrees.Node> tree) {
		int wide = ClassTrees.COLUMNS - 1;
		for (ClassTrees.Node n : tree) {
			wide = Math.max(wide, n.col());
		}
		return wide;
	}

	/** The step from one column to the next: room for most names whole, narrowed for a small window or a wide tree (the Mage's). */
	private static int step(int width, int wide) {
		int usual = TILE + GAP_X;
		return wide <= 0 ? usual : Math.max(TILE + 4, Math.min(usual, (width - 16 - TILE) / wide));
	}

	private static int tileY(ClassTrees.Node n, int top) {
		return top + 12 + n.row() * (TILE + GAP_Y) - scroll;
	}

	static void render(GuiGraphicsExtractor g, Font font, Player player, int left, int top, int right, int bottom, int mouseX, int mouseY) {
		PlayerClass cls = shown(player);
		Skills.Progress p = Skills.of(player);
		int sideR = left + SIDE;
		Ui.panel(g, left + 4, top + 4, SIDE - 8, bottom - top - 8, cls == null ? Ui.GOLD : colour(cls));
		if (cls == null) {
			Ui.line(g, font, Component.translatable("gui.jaymoskingdoms.classtree.none"), left + 10, top + 10, SIDE - 20, Ui.GOLD);
			Ui.wrapped(g, font, Component.translatable("gui.jaymoskingdoms.classtree.none.help"), sideR + 12, top + 12, right - sideR - 24, 30, 10, Ui.TEXT, false);
			return;
		}
		int level = ClassTrees.level(p, cls), xp = ClassTrees.xp(p, cls), points = ClassTrees.points(p, cls);
		Component name = Component.translatable("class.jaymoskingdoms." + cls.key());
		Ui.line(g, font, Component.translatable("gui.jaymoskingdoms.classtree.level", name, level), left + 10, top + 10, SIDE - 20, colour(cls));
		if (level < ClassTrees.MAX_LEVEL) {
			int from = ClassTrees.total(level), to = ClassTrees.total(level + 1);
			Ui.bar(g, left + 10, top + 22, SIDE - 20, 4, (xp - from) / (float) Math.max(1, to - from), colour(cls));
			Ui.line(g, font, Component.translatable("gui.jaymoskingdoms.classtree.xp", xp - from, to - from), left + 10, top + 29, SIDE - 20, Ui.DIM);
		} else {
			Ui.line(g, font, Component.translatable("gui.jaymoskingdoms.classtree.top"), left + 10, top + 29, SIDE - 20, Ui.GOLD);
		}
		Ui.line(g, font, Component.translatable("gui.jaymoskingdoms.classtree.points", points), left + 10, top + 41, SIDE - 20, points > 0 ? Ui.GOOD : Ui.DIM);
		if (Classes.second(player) == cls) {
			Ui.wrapped(g, font, Component.translatable("gui.jaymoskingdoms.classtree.second"), left + 10, top + 54, SIDE - 20, 3, 10, Ui.DIM, false);
		}
		ClassTrees.Node picked = picked();
		if (picked != null) {
			// the picked perk on the left: its name, and whether it can be learnt (the rest is its hover box)
			List<Component> lines = lines(player, picked, cls);
			Component state = lines.getLast();
			Ui.rule(g, left + 10, left + SIDE - 10, top + 88);
			Ui.line(g, font, Component.translatable(picked.nameKey()), left + 10, top + 93, SIDE - 20, colour(cls));
			Ui.wrapped(g, font, state, left + 10, top + 105, SIDE - 20, 4, Ui.LINE, state.getStyle().getColor() == null ? Ui.DIM
				: 0xFF000000 | state.getStyle().getColor().getValue(), false);
		}
		tree(g, font, player, cls, sideR, top, right, bottom, mouseX, mouseY);
	}

	/** The picked perk, or null. */
	static ClassTrees.@Nullable Node picked() {
		return selected == null ? null : ClassTrees.node(selected);
	}

	/** How tall {@code tree} is, drawn in full. */
	private static int tall(List<ClassTrees.Node> tree) {
		int rows = 0;
		for (ClassTrees.Node n : tree) {
			rows = Math.max(rows, n.row() + 1);
		}
		return 24 + rows * (TILE + GAP_Y);
	}

	/** Whether a tie between two nodes' tiles would run behind another tile on its way, and so look tied to that one. */
	private static boolean behind(List<ClassTrees.Node> tree, ClassTrees.Node a, ClassTrees.Node b, int step) {
		double dx = (b.col() - a.col()) * step, dy = (b.row() - a.row()) * (TILE + GAP_Y), len = dx * dx + dy * dy;
		for (ClassTrees.Node n : tree) {
			if (n == a || n == b || n.row() < Math.min(a.row(), b.row()) || n.row() > Math.max(a.row(), b.row())) {
				continue;
			}
			double x = (n.col() - a.col()) * step, y = (n.row() - a.row()) * (TILE + GAP_Y);
			double t = len == 0.0 ? 0.0 : Math.clamp((x * dx + y * dy) / len, 0.0, 1.0);
			if (Math.abs(x - t * dx) < TILE / 2 && Math.abs(y - t * dy) < TILE / 2) {
				return true;
			}
		}
		return false;
	}

	/** The tree alone, in the area given, with the hover box of the perk under the mouse. */
	static void tree(GuiGraphicsExtractor g, Font font, Player player, PlayerClass cls, int areaL, int top, int right, int bottom, int mouseX, int mouseY) {
		Skills.Progress p = Skills.of(player);
		List<ClassTrees.Node> tree = ClassTrees.tree(cls);
		int areaW = right - areaL, wide = widest(tree), step = step(areaW, wide);
		ClassTrees.Node hovered = null;
		if (tree.isEmpty()) {
			Ui.wrapped(g, font, Component.translatable("gui.jaymoskingdoms.classtree.empty"), areaL + 12, top + 12, areaW - 24, 4, 10, Ui.DIM, false);
		}
		g.enableScissor(areaL, top, right, bottom);
		// the ties: up to what each needs, and the crossroads, dashed across
		for (ClassTrees.Node n : tree) {
			int x = tileX(n, areaL, areaW, wide) + TILE / 2, y = tileY(n, top) + TILE / 2;
			for (String need : n.requires()) {
				ClassTrees.Node m = ClassTrees.node(need);
				// a tie further than a few rows (a spell upgrade below, back up to its spell) would cut across the tree, and one
				// behind another tile would look like that tile's: the panel names what it needs instead
				if (m != null && m.of(cls) && Math.abs(m.row() - n.row()) <= FAR_TIE && !behind(tree, n, m, step)) {
					tie(g, x, y, tileX(m, areaL, areaW, wide) + TILE / 2, tileY(m, top) + TILE / 2, ClassTrees.rank(p, m) > 0 ? Ui.GOLD : 0xFF505058, false);
				}
			}
			for (String f : n.forks()) {
				ClassTrees.Node m = ClassTrees.node(f);
				if (m != null && m.of(cls) && f.compareTo(n.key()) > 0) {
					tie(g, x, y, tileX(m, areaL, areaW, wide) + TILE / 2, tileY(m, top) + TILE / 2, 0xFFB0A070, true);
				}
			}
		}
		for (ClassTrees.Node n : tree) {
			int x = tileX(n, areaL, areaW, wide), y = tileY(n, top);
			if (y + TILE + GAP_Y < top || y > bottom) {
				continue;
			}
			int rank = ClassTrees.rank(p, n);
			String why = ClassTrees.blocked(player, n);
			boolean over = Ui.over(mouseX, mouseY, x, y, TILE, TILE) && mouseX >= areaL && mouseX < right && mouseY >= top && mouseY < bottom;
			if (over) {
				hovered = n;
			}
			int rim = n.key().equals(selected) ? Ui.GOLD : rank > 0 ? colour(cls) : why == null ? Ui.GOOD : 0xFF505058;
			g.fill(x - 1, y - 1, x + TILE + 1, y + TILE + 1, 0xFF000000);
			g.fill(x, y, x + TILE, y + TILE, rim);
			g.fill(x + 2, y + 2, x + TILE - 2, y + TILE - 2, rank > 0 ? darker(colour(cls)) : over ? 0xFF2A2A34 : 0xFF16161C);
			ClassTreeIcons.draw(g, n, x + 4, y + 4);
			if (rank == 0 && why != null) {
				// dimmed while it can't be learnt yet
				g.fill(x + 2, y + 2, x + TILE - 2, y + TILE - 2, over ? 0x60101014 : 0x90101014);
			}
			String label = n.maxRank() > 1 ? rank + "/" + n.maxRank() : rank > 0 ? "✓" : "";
			if (!label.isEmpty()) {
				g.text(font, label, x + TILE - 2 - font.width(label), y + TILE - 10, rank > 0 ? Ui.GOLD : Ui.TEXT, true);
			}
			if (step >= NAMED_STEP) {
				Component name = Component.translatable(n.nameKey());
				int nameW = Math.min(font.width(name), step - 4);
				// (on a dark strip: a tie runs down behind it)
				g.fill(x + TILE / 2 - nameW / 2 - 1, y + TILE + 2, x + TILE / 2 + nameW / 2 + 2, y + TILE + 11, 0xC0000000);
				Ui.lineCentred(g, font, name, x + TILE / 2, y + TILE + 3, step - 4, rank > 0 ? Ui.TEXT : Ui.DIM);
			}
		}
		if (cls == PlayerClass.MAGE) {
			schoolPoints(g, font, player, areaL, areaW, wide, top);
		}
		g.disableScissor();
		Ui.scrollbar(g, right - 4, top + 2, bottom - top - 4, bottom - top, tall(tree), scroll);
		if (hovered != null) {
			Ui.hover(g, font, Component.translatable(hovered.nameKey()), lines(player, hovered, cls), mouseX, mouseY);
		}
	}

	/** The Mage's schools' points, in the empty row above each school's column: the school's name, then the points left to spend. */
	private static void schoolPoints(GuiGraphicsExtractor g, Font font, Player player, int areaL, int areaW, int wide, int top) {
		int step = step(areaW, wide), y = top + 12 - scroll;
		for (int i = 0; i < com.jaymoskingdoms.MageSchools.SCHOOLS.size(); i++) {
			String school = com.jaymoskingdoms.MageSchools.SCHOOLS.get(i);
			int x = colX(com.jaymoskingdoms.MageSchools.FIRST_COLUMN + i, areaL, areaW, wide) + TILE / 2;
			int points = com.jaymoskingdoms.MageSchools.points(player, school);
			Ui.lineCentred(g, font, Component.translatable("school.jaymoskingdoms." + school), x, y + 4, step - 2, Ui.DIM);
			String num = Component.translatable("gui.jaymoskingdoms.classtree.school_points", points).getString();
			g.text(font, num, x - font.width(num) / 2, y + 15, points > 0 ? Ui.GOOD : Ui.DIM);
		}
	}

	/** A perk's hover text: what it does, its rank, cost and level, what it needs and joins, and why it can't be learned yet. */
	static List<Component> lines(Player player, ClassTrees.Node n, PlayerClass cls) {
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable(n.descKey()).withColor(Ui.TEXT));
		lines.add(Component.translatable("gui.jaymoskingdoms.classtree.rank", ClassTrees.rank(Skills.of(player), n), n.maxRank()).withColor(Ui.DIM));
		MutableComponent cost = Component.translatable("gui.jaymoskingdoms.skills.cost", n.cost());
		if (n.minLevel() > 0) {
			cost = Component.empty().append(cost).append("  ·  ").append(Component.translatable("gui.jaymoskingdoms.skills.needs_level", n.minLevel()));
		}
		lines.add(cost.withColor(Ui.DIM));
		if (!n.requires().isEmpty()) {
			lines.add(Component.translatable("gui.jaymoskingdoms.classtree.needs", names(n.requires())).withColor(Ui.DIM));
		}
		if (!n.forks().isEmpty()) {
			lines.add(Component.translatable("gui.jaymoskingdoms.classtree.fork", names(n.forks())).withColor(0xFFF0D28C));
		}
		if (n.classes().size() > 1) {
			MutableComponent others = Component.empty();
			boolean first = true;
			for (PlayerClass c : n.classes()) {
				if (c != cls) {
					others.append(first ? Component.empty() : Component.literal(", ")).append(Component.translatable("class.jaymoskingdoms." + c.key()));
					first = false;
				}
			}
			lines.add(Component.translatable("gui.jaymoskingdoms.classtree.shared", others).withColor(Ui.DIM));
		}
		String why = ClassTrees.blocked(player, n);
		lines.add(why == null ? Component.translatable("gui.jaymoskingdoms.skills.learn").withColor(Ui.GOOD)
			: Component.translatable(why).withColor(why.endsWith(".max") ? Ui.GOLD : Ui.BAD));
		return lines;
	}

	private static Component names(List<String> keys) {
		MutableComponent out = Component.empty();
		for (int i = 0; i < keys.size(); i++) {
			ClassTrees.Node n = ClassTrees.node(keys.get(i));
			if (i > 0) {
				out.append(", ");
			}
			out.append(n == null ? Component.literal(keys.get(i)) : Component.translatable(n.nameKey()));
		}
		return out;
	}

	/** A click on the tab: a tile is picked, a picked one learned. True if it was used. */
	static boolean click(Player player, double mouseX, double mouseY, int left, int top, int right, int bottom) {
		PlayerClass cls = shown(player);
		return cls != null && clickTree(player, cls, mouseX, mouseY, left + SIDE, top, right, bottom);
	}

	/** The same, on the tree alone. */
	static boolean clickTree(Player player, PlayerClass cls, double mouseX, double mouseY, int areaL, int top, int right, int bottom) {
		if (mouseX < areaL || mouseX >= right || mouseY < top || mouseY >= bottom) {
			return false;
		}
		int areaW = right - areaL;
		List<ClassTrees.Node> tree = ClassTrees.tree(cls);
		int wide = widest(tree);
		for (ClassTrees.Node n : tree) {
			if (Ui.over((int) mouseX, (int) mouseY, tileX(n, areaL, areaW, wide), tileY(n, top), TILE, TILE)) {
				if (n.key().equals(selected)) {
					learnSelected();
				} else {
					selected = n.key();
				}
				return true;
			}
		}
		selected = null;
		return false;
	}

	/** Learns the picked perk (Enter). */
	static void learnSelected() {
		Player player = Minecraft.getInstance().player;
		ClassTrees.Node n = selected == null ? null : ClassTrees.node(selected);
		if (player != null && n != null && ClassTrees.blocked(player, n) == null) {
			ClientPlayNetworking.send(new ClassTrees.Spend(n.key()));
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
	}

	/** Shows the first (0) or second (1) class's tree, from its top with nothing picked if it was the other's. */
	static void show(int one) {
		if (which != one) {
			flip();
		}
	}

	static void scroll(Player player, double by, int height) {
		PlayerClass cls = shown(player);
		int most = cls == null ? 0 : Math.max(0, tall(ClassTrees.tree(cls)) - height);
		scroll = Math.clamp(scroll - (int) Math.signum(by) * (TILE + GAP_Y), 0, most);
	}

	/** Shows the tree of {@code player}'s class that holds {@code node}, picked, its row near the top. False: neither class has it. */
	static boolean aim(Player player, ClassTrees.Node node) {
		List<PlayerClass> both = Classes.both(player);
		for (int i = 0; i < both.size(); i++) {
			if (node.of(both.get(i))) {
				which = i;
				selected = node.key();
				scroll = Math.max(0, (node.row() - 1) * (TILE + GAP_Y));
				return true;
			}
		}
		return false;
	}

	/** The tree back at its top (the skills screen opened anew). */
	static void toTop() {
		scroll = 0;
	}

	static void flip() {
		which = 1 - which;
		selected = null;
		scroll = 0;
	}

	private static int darker(int colour) {
		int r = (colour >> 16 & 0xFF) * 2 / 5, gr = (colour >> 8 & 0xFF) * 2 / 5, b = (colour & 0xFF) * 2 / 5;
		return 0xFF000000 | r << 16 | gr << 8 | b;
	}

	/**
	 * A tie between two tiles' middles: one straight line, as on the skill web (Andy's skill tree hub picks: the class tab
	 * takes the same straight lines); dashed for a crossroads.
	 */
	private static void tie(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int colour, boolean dashed) {
		double dx = x1 - x0, dy = y1 - y0, len = Math.sqrt(dx * dx + dy * dy);
		if (len < 1.0) {
			return;
		}
		g.pose().pushMatrix();
		g.pose().translate((float)x0, (float)y0);
		g.pose().rotate((float)Math.atan2(dy, dx));
		int length = (int)Math.round(len);
		for (int j = 0; j < length; j += dashed ? 6 : length) {
			g.fill(j, 0, dashed ? Math.min(length, j + 3) : length, 1, colour);
		}
		g.pose().popMatrix();
	}
}
