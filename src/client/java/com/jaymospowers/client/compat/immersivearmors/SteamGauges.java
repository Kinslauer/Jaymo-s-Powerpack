package com.jaymospowers.client.compat.immersivearmors;

import com.jaymospowers.JaymosPowers;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Armors' steampunk chestplate keeps a clock and a compass beside the hotbar (Conczin's, shipped unchanged).
 * Andy (Immersive Armors pick ar2): keep them, but they fade with the rest of the HUD. Auto HUD (LGPL-3.0, in the pack)
 * moves and fades the hotbar; the two gauges are now drawn inside the hotbar's own move and fade
 * ({@code AutoHudRenderer.wrap}), so they slide away and come back with it, and fade as far as its items do. Auto HUD
 * is looked up by name: without it (or if it renames these), the gauges are drawn as he made them.
 */
public final class SteamGauges {
	private static @Nullable MethodHandle hotbarRenderer, wrap, frameDelta;
	private static boolean looked;

	private SteamGauges() {
	}

	/** Draws the gauges ({@code draw}) inside Auto HUD's hotbar move and fade, or plainly without it. */
	public static void draw(GuiGraphicsExtractor context, Runnable draw) {
		look();
		if (wrap == null) {
			draw.run();
			return;
		}
		try {
			Object renderer = hotbarRenderer.invoke();
			DeltaTracker delta = (DeltaTracker) frameDelta.invoke();
			if (renderer == null) {
				draw.run();
				return;
			}
			wrap.invoke(renderer, context, delta != null ? delta : Minecraft.getInstance().getDeltaTracker(), draw);
		} catch (Throwable e) {
			// (its hotbar not set up yet: no world loaded)
			draw.run();
		}
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("autohud")) {
			return;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> elements = Class.forName("mod.crend.autohud.hud.element.HudElements");
			Class<?> element = Class.forName("mod.crend.autohud.hud.element.HudElement");
			Class<?> hotbar = Class.forName("mod.crend.autohud.hud.elements.HotbarElement");
			Class<?> renderer = Class.forName("mod.crend.autohud.render.AutoHudRenderer");
			MethodHandle hotbarElement = lookup.findStaticGetter(elements, "HOTBAR", hotbar);
			MethodHandle rendererOf = lookup.findGetter(element, "renderer", renderer);
			hotbarRenderer = MethodHandles.filterReturnValue(hotbarElement, rendererOf.asType(MethodType.methodType(renderer, hotbar)))
				.asType(MethodType.methodType(Object.class));
			frameDelta = lookup.findStaticGetter(renderer, "deltaTracker", DeltaTracker.class).asType(MethodType.methodType(Object.class));
			wrap = lookup.findVirtual(renderer, "wrap", MethodType.methodType(void.class, GuiGraphicsExtractor.class, DeltaTracker.class, Runnable.class))
				.asType(MethodType.methodType(void.class, Object.class, GuiGraphicsExtractor.class, DeltaTracker.class, Runnable.class));
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			wrap = null;
			JaymosPowers.LOGGER.warn("Auto HUD's hotbar wasn't found; the steampunk clock and compass won't fade with it", e);
		}
	}
}
