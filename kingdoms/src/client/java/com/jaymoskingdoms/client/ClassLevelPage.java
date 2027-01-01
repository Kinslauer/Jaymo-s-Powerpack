package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Your class and your second class as tabs of Jaymo's Powers' leveling window (Andy's picks, 2026-12-26: "the same window
 * with today's class tree inside"): the tree as {@link ClassTreeTab} draws it, the picked perk's words under your
 * character with a Learn button, the class's level and points along the foot, and a button to the class page. Added by reflection
 * (Kingdoms never compiles against Powers), so everything handed over is a plain Java or Minecraft type; without Powers, or with
 * one that hasn't the window, the K screen keeps its own class tab.
 */
final class ClassLevelPage {
	private static final String PAGES = "com.jaymospowers.client.level.LevelPages";
	private static final String[] IDS = {"class", "class_2"};
	/** The window's word for a mouse press, among the kinds of mouse event it tells a page about. */
	private static final int PRESS = 0;
	private static boolean there;
	/** Where the Learn button was last drawn ({x, y, w, h}), or null. */
	private static int @Nullable [] learnAt;

	private ClassLevelPage() {
	}

	/** Adds both tabs to the window, if this Powers has it. */
	static void register() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			var register = Class.forName(PAGES).getMethod("register", String.class, int.class, Supplier.class, Supplier.class, IntSupplier.class,
				BooleanSupplier.class, Supplier.class, BiConsumer.class, BiConsumer.class, BiConsumer.class, Predicate.class, BiPredicate.class,
				Runnable.class, Supplier.class, Runnable.class);
			for (int i = 0; i < IDS.length; i++) {
				int one = i;
				register.invoke(null, IDS[i], 10 + i, (Supplier<ItemStack>)() -> icon(one), (Supplier<Component>)() -> title(one),
					(IntSupplier)() -> cls(one) == null ? 0x8A8A98 : ClassTrees.colour(cls(one)), (BooleanSupplier)() -> cls(one) != null,
					(Supplier<Component>)() -> why(one), (BiConsumer<GuiGraphicsExtractor, int[]>)(g, at) -> map(g, one, at),
					(BiConsumer<GuiGraphicsExtractor, int[]>)(g, at) -> details(g, one, at),
					(BiConsumer<GuiGraphicsExtractor, int[]>)(g, at) -> foot(g, one, at), (Predicate<int[]>)e -> mouse(one, e),
					(BiPredicate<int[], Double>)(at, by) -> wheel(one, at, by), (Runnable)ClassTreeTab::learnSelected,
					(Supplier<Component>)() -> Component.translatable(one == 0 ? "gui.jaymoskingdoms.level.change" : "gui.jaymoskingdoms.level.page"),
					(Runnable)() -> Minecraft.getInstance().gui.setScreen(new ClassScreen(false, true)));
			}
			there = true;
		} catch (ReflectiveOperationException | LinkageError e) {
			// an older Powers: the K screen's own class tab stays
		}
	}

	/** Opens the window on the first (0) or second (1) class; false when this pack hasn't the window. */
	static boolean open(int one) {
		if (!there) {
			return false;
		}
		try {
			Class.forName(PAGES).getMethod("open", String.class).invoke(null, IDS[one == 1 && cls(1) != null ? 1 : 0]);
			return true;
		} catch (ReflectiveOperationException | LinkageError e) {
			return false;
		}
	}

	private static @Nullable PlayerClass cls(int one) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return null;
		}
		List<PlayerClass> both = Classes.both(player);
		return one < both.size() ? both.get(one) : null;
	}

	private static ItemStack icon(int one) {
		PlayerClass cls = cls(one);
		ItemStack sign = cls == null ? ItemStack.EMPTY : SIGNS.computeIfAbsent(cls, ClassScreen::sign);
		return sign.isEmpty() ? new ItemStack(Items.IRON_SWORD) : sign;
	}

	private static final java.util.Map<PlayerClass, ItemStack> SIGNS = new java.util.EnumMap<>(PlayerClass.class);

	private static Component title(int one) {
		PlayerClass cls = cls(one);
		return cls == null ? Component.translatable(one == 0 ? "gui.jaymoskingdoms.level.class" : "gui.jaymoskingdoms.level.second")
			: Component.translatable("class.jaymoskingdoms." + cls.key());
	}

	private static @Nullable Component why(int one) {
		// (with no class at all, the first tab says how to come by one, and there's no second)
		return one == 0 ? Component.translatable("gui.jaymoskingdoms.classtree.none.help")
			: cls(0) == null ? null : Component.translatable("gui.jaymoskingdoms.level.second.why");
	}

	private static void map(GuiGraphicsExtractor g, int one, int[] at) {
		LocalPlayer player = Minecraft.getInstance().player;
		PlayerClass cls = cls(one);
		if (player != null && cls != null) {
			ClassTreeTab.show(one);
			ClassTreeTab.tree(g, Minecraft.getInstance().font, player, cls, at[0], at[1], at[2], at[3], at[4], at[5]);
		}
	}

	private static boolean mouse(int one, int[] e) {
		LocalPlayer player = Minecraft.getInstance().player;
		PlayerClass cls = cls(one);
		if (player == null || cls == null || e[7] != PRESS) {
			return false;
		}
		ClassTreeTab.show(one);
		if (learnAt != null && Ui.over(e[4], e[5], learnAt[0], learnAt[1], learnAt[2], learnAt[3])) {
			ClassTreeTab.learnSelected();
			return true;
		}
		return ClassTreeTab.clickTree(player, cls, e[4], e[5], e[0], e[1], e[2], e[3]);
	}

	private static boolean wheel(int one, int[] at, double by) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || by == 0.0) {
			return false;
		}
		ClassTreeTab.show(one);
		ClassTreeTab.scroll(player, by, at[3] - at[1]);
		return true;
	}

	/** The picked perk's words and a button to learn it; with none picked, a line on what to do. */
	private static void details(GuiGraphicsExtractor g, int one, int[] at) {
		learnAt = null;
		LocalPlayer player = Minecraft.getInstance().player;
		PlayerClass cls = cls(one);
		if (player == null || cls == null) {
			return;
		}
		ClassTreeTab.show(one);
		Font font = Minecraft.getInstance().font;
		int x = at[0] + 1, y = at[1], w = at[2] - at[0] - 6, bottom = at[3];
		ClassTrees.Node picked = ClassTreeTab.picked();
		if (picked == null || !picked.of(cls)) {
			Ui.line(g, font, title(one), x, y, w, 0xFF000000 | ClassTrees.colour(cls));
			MutableComponent text = Component.translatable("gui.jaymoskingdoms.level.pick");
			if (one == 1) {
				text.append("\n").append(Component.translatable("gui.jaymoskingdoms.classtree.second"));
			}
			words(g, font, text, x, y + 11, w, bottom);
			return;
		}
		Ui.line(g, font, Component.translatable(picked.nameKey()), x, y, w, 0xFF000000 | ClassTrees.colour(cls));
		List<Component> lines = ClassTreeTab.lines(player, picked, cls);
		if (ClassTrees.blocked(player, picked) == null) {
			// (its last line only says it can be learnt: the button does)
			lines.removeLast();
			int by = bottom - Ui.BUTTON_H;
			learnAt = new int[] {at[0], by, at[2] - at[0], Ui.BUTTON_H};
			Ui.button(g, font, learnAt[0], learnAt[1], learnAt[2], learnAt[3], Component.translatable("gui.jaymoskingdoms.level.learn"), Ui.GOOD,
				Ui.over(at[4], at[5], learnAt[0], learnAt[1], learnAt[2], learnAt[3]), true);
			bottom = by - 3;
		}
		MutableComponent text = Component.empty();
		for (int i = 0; i < lines.size(); i++) {
			text.append(i == 0 ? Component.empty() : Component.literal("\n")).append(lines.get(i));
		}
		words(g, font, text, x, y + 11, w, bottom);
	}

	private static void words(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int w, int bottom) {
		int lines = (bottom - y) / 10;
		if (lines > 0) {
			Ui.wrapped(g, font, text, x, y, w, lines, 10, Ui.DIM, true);
		}
	}

	/** The class's level, the way to the next, and its points. */
	private static void foot(GuiGraphicsExtractor g, int one, int[] at) {
		LocalPlayer player = Minecraft.getInstance().player;
		PlayerClass cls = cls(one);
		if (player == null || cls == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		Skills.Progress p = Skills.of(player);
		int level = ClassTrees.level(p, cls), xp = ClassTrees.xp(p, cls), points = ClassTrees.points(p, cls), x = at[0], y = at[1], w = at[2] - x;
		Component left = Component.translatable("gui.jaymoskingdoms.classtree.points", points);
		int side = Math.min(w / 2, font.width(left));
		Ui.line(g, font, Component.translatable("gui.jaymoskingdoms.classtree.level", title(one), level), x, y + 1, w - side - 8, 0xFF000000 | ClassTrees.colour(cls));
		Ui.line(g, font, left, at[2] - side, y + 1, side, points > 0 ? Ui.GOOD : Ui.DIM);
		boolean top = level >= ClassTrees.MAX_LEVEL;
		int from = ClassTrees.total(level), to = top ? from + 1 : ClassTrees.total(level + 1);
		Ui.bar(g, x, y + 13, w, 4, top ? 1.0F : (xp - from) / (float)Math.max(1, to - from), 0xFF000000 | ClassTrees.colour(cls));
		if (Ui.over(at[4], at[5], x, y, w, 18)) {
			Ui.tip(g, font, top ? Component.translatable("gui.jaymoskingdoms.classtree.top") : Component.translatable("gui.jaymoskingdoms.classtree.xp", xp - from, to - from),
				at[4], at[5]);
		}
	}
}
