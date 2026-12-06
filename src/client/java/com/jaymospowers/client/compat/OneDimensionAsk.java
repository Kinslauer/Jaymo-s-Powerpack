package com.jaymospowers.client.compat;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Andy (2026-12-06): "Make it ask if you want to experience the pack as intended yes/no, if no they get the one dimension
 * config, if yes you dont, and world loads". One Dimension (CodxIO, shipped unchanged) opens its settings screen
 * ({@code codx.client.StackScreen}) when Create New World is pressed. Through {@code GuiSetScreenMixin} that screen is
 * swapped for this question: yes makes the world at once with the screen's own choice, which is the pack's stack from
 * {@link com.jaymospowers.compat.OneDimensionDefaults}; no opens One Dimension's screen as before.
 * <p>
 * One Dimension's classes are reached by name (it's kept out of the dev game). If any of them has changed, its screen
 * just opens as before.
 */
public final class OneDimensionAsk {
	private static final String STACK_SCREEN = "codx.client.StackScreen";
	/** The settings screens the player chose to see: passed through untouched. */
	private static final Set<Screen> CHOSEN = Collections.newSetFromMap(new WeakHashMap<>());

	private OneDimensionAsk() {
	}

	/** From {@code GuiSetScreenMixin}: the screen to open in place of {@code screen}. */
	public static Screen instead(Screen screen) {
		if (screen == null || !STACK_SCREEN.equals(screen.getClass().getName()) || CHOSEN.contains(screen)) {
			return screen;
		}
		Minecraft minecraft = Minecraft.getInstance();
		return new ConfirmScreen(yes -> {
			if (!yes || !createNow(screen)) {
				CHOSEN.add(screen);
				minecraft.gui.setScreen(screen);
			}
		}, Component.translatable("screen.jaymospowers.one_dimension_ask.title"),
			Component.translatable("screen.jaymospowers.one_dimension_ask.message"),
			Component.translatable("screen.jaymospowers.one_dimension_ask.yes"),
			Component.translatable("screen.jaymospowers.one_dimension_ask.no"));
	}

	/**
	 * Does what the settings screen's Create New World button does, without showing it: {@code create.accept(choice())}.
	 * False (nothing done) if the screen would go on to Planeshift's screen first, or if One Dimension has changed.
	 */
	@SuppressWarnings("unchecked")
	private static boolean createNow(Screen screen) {
		try {
			Class<?> type = screen.getClass();
			Method planeshiftNext = type.getDeclaredMethod("planeshiftNext");
			planeshiftNext.setAccessible(true);
			if ((boolean) planeshiftNext.invoke(screen)) {
				return false;
			}
			Method choice = type.getDeclaredMethod("choice");
			choice.setAccessible(true);
			Field create = type.getDeclaredField("create");
			create.setAccessible(true);
			((Consumer<Object>) create.get(screen)).accept(choice.invoke(screen));
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't make the world straight from One Dimension's settings; showing them instead", e);
			return false;
		}
	}
}
