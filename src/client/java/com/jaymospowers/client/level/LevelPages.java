package com.jaymospowers.client.level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The tabs of the leveling window ({@link LevelScreen}): your power here, your classes from Jaymo's Kingdoms. Kingdoms adds
 * its own by reflection and never compiles against Powers, so every argument is a plain Java or Minecraft type.
 */
public final class LevelPages {
	/** Kinds of mouse event a page is told about ({@link Page#mouse}). */
	public static final int PRESS = 0, DRAG = 1, RELEASE = 2;
	/** The power's own tab. */
	public static final String POWER = "power";

	/**
	 * One tab. {@code colour} (0xRRGGBB) is its lines and edges; {@code shown} whether you have what it's about, and
	 * {@code why} what it says when you don't (null: the tab isn't there at all). The rest draw and work it:
	 * <ul>
	 * <li>{@code map}: the left side, in {left, top, right, bottom, mouse x, mouse y};</li>
	 * <li>{@code details}: under your character on the right, in the same six;</li>
	 * <li>{@code foot}: the strip under the map, in the same six;</li>
	 * <li>{@code mouse}: the mouse anywhere in the window, {map left, top, right, bottom, x, y, button, kind, dx, dy}
	 * ({@link #PRESS}, {@link #DRAG}, {@link #RELEASE}); true when it was used;</li>
	 * <li>{@code wheel}: the wheel over the map, in the first six, and how far;</li>
	 * <li>{@code enter}: the Enter key; {@code button} and {@code press}: the button at the foot of the right side.</li>
	 * </ul>
	 */
	public record Page(String id, int order, Supplier<ItemStack> icon, Supplier<Component> title, IntSupplier colour, BooleanSupplier shown,
		Supplier<@Nullable Component> why, BiConsumer<GuiGraphicsExtractor, int[]> map, BiConsumer<GuiGraphicsExtractor, int[]> details,
		BiConsumer<GuiGraphicsExtractor, int[]> foot, Predicate<int[]> mouse, BiPredicate<int[], Double> wheel, Runnable enter,
		Supplier<Component> button, Runnable press) {
	}

	private static final List<Page> PAGES = new ArrayList<>();

	private LevelPages() {
	}

	/** Adds a tab (see {@link Page}). Called by reflection from Kingdoms, so keep its parameter types. */
	public static void register(String id, int order, Supplier<ItemStack> icon, Supplier<Component> title, IntSupplier colour, BooleanSupplier shown,
		Supplier<@Nullable Component> why, BiConsumer<GuiGraphicsExtractor, int[]> map, BiConsumer<GuiGraphicsExtractor, int[]> details,
		BiConsumer<GuiGraphicsExtractor, int[]> foot, Predicate<int[]> mouse, BiPredicate<int[], Double> wheel, Runnable enter,
		Supplier<Component> button, Runnable press) {
		PAGES.removeIf(p -> p.id().equals(id));
		PAGES.add(new Page(id, order, icon, title, colour, shown, why, map, details, foot, mouse, wheel, enter, button, press));
		PAGES.sort(Comparator.comparingInt(Page::order));
	}

	/** Opens the window on the tab named {@code id}. Called by reflection from Kingdoms. */
	public static void open(String id) {
		Minecraft.getInstance().gui.setScreen(new LevelScreen(id));
	}

	/** Whether the window is up on the tab named {@code id}. */
	public static boolean showing(String id) {
		return Minecraft.getInstance().gui.screen() instanceof LevelScreen screen && screen.on(id);
	}

	/** Whether {@code page}'s subject is yours now. */
	static boolean has(Page page) {
		try {
			return page.shown().getAsBoolean();
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** Why {@code page} is locked (empty if it doesn't say), or null when it isn't there. */
	static @Nullable Component why(Page page) {
		try {
			return page.why().get();
		} catch (RuntimeException | LinkageError e) {
			return null;
		}
	}

	/** The tabs to show: yours, and the locked ones that say why. */
	static List<Page> listed() {
		List<Page> out = new ArrayList<>();
		for (Page page : PAGES) {
			if (has(page) || why(page) != null) {
				out.add(page);
			}
		}
		return out;
	}

	/** Whether there's anything of yours to level (the inventory's tab shows then). */
	public static boolean any() {
		for (Page page : PAGES) {
			if (has(page)) {
				return true;
			}
		}
		return false;
	}

	/** The first tab of yours (the first of all when none is), or null with no tabs. */
	static @Nullable Page first() {
		List<Page> listed = listed();
		for (Page page : listed) {
			if (has(page)) {
				return page;
			}
		}
		return listed.isEmpty() ? null : listed.getFirst();
	}
}
