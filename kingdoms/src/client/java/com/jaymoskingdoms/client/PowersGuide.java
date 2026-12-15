package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * The journal's Powers page (Andy's power guide picks, 2026-12-12: "part of the traveler journal"): Jaymo's Powers draws
 * its power guide there, your own power's abilities with a picture and a paragraph each. Kingdoms never needs Powers, so
 * its {@code com.jaymospowers.client.guide.GuideBridge} is looked up by name once; without Powers there's no page.
 */
final class PowersGuide {
	/** Powers is loaded and its guide was found: the journal has the page. */
	static final boolean PRESENT;
	private static final @Nullable MethodHandle DRAW, CLICK, SCROLL;

	static {
		MethodHandle draw = null, click = null, scroll = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> bridge = Class.forName("com.jaymospowers.client.guide.GuideBridge");
				MethodHandles.Lookup lookup = MethodHandles.publicLookup();
				draw = lookup.findStatic(bridge, "draw", MethodType.methodType(void.class, GuiGraphicsExtractor.class, int.class, int.class, int.class,
					int.class, int.class, int.class));
				click = lookup.findStatic(bridge, "click", MethodType.methodType(boolean.class, int.class, int.class));
				scroll = lookup.findStatic(bridge, "scroll", MethodType.methodType(boolean.class, int.class, int.class, double.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				draw = null;
			}
		}
		DRAW = draw;
		CLICK = draw == null ? null : click;
		SCROLL = draw == null ? null : scroll;
		PRESENT = DRAW != null;
	}

	private PowersGuide() {
	}

	static void draw(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int mouseX, int mouseY) {
		if (DRAW == null) {
			return;
		}
		try {
			DRAW.invokeExact(graphics, x, y, w, h, mouseX, mouseY);
		} catch (Throwable ignored) {
			// (the page stays blank)
		}
	}

	static boolean click(int mouseX, int mouseY) {
		try {
			return CLICK != null && (boolean)CLICK.invokeExact(mouseX, mouseY);
		} catch (Throwable ignored) {
			return false;
		}
	}

	static boolean scroll(int mouseX, int mouseY, double amount) {
		try {
			return SCROLL != null && (boolean)SCROLL.invokeExact(mouseX, mouseY, amount);
		} catch (Throwable ignored) {
			return false;
		}
	}
}
