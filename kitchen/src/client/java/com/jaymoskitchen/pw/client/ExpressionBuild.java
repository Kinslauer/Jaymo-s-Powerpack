package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Expressions;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Building an expression (Andy's pick E1: "hold to build it; a small ring fills by the crosshair. Let go in the bright band
 * at the top for a strong one; too early is weak; too late backfires"). Picked on the Expressions wheel with the mouse held
 * down, it builds while the button stays down and goes when it's let up; picked by a tap of ] (the one picked last), it
 * builds until the next tap. The ring fills over {@link Expressions#FULL} ticks, its last stretch (from
 * {@link Expressions#BAND}) the bright band; past full it turns red, and at {@link Expressions#GIVE_UP} the server lets it
 * go wrong by itself. The server keeps its own time; this ring is only what you see.
 */
public final class ExpressionBuild {
	/** The left mouse button is held (26.4 has no poll for it: kept by {@code mixin.MouseLeftMixin}). */
	public static boolean leftDown;

	/** The ring's radius and how many segments make it (gui pixels). */
	private static final int RING = 11, SEGMENTS = 40;
	private static final int EMPTY = 0x50FFFFFF, FILLED = 0xD0F0E8D8, BAND = 0x60FFD860, BAND_FILLED = 0xFFFFD040, OVER = 0xFFE04030;

	private static int index = -1;
	private static long since;
	private static boolean mouse;

	private ExpressionBuild() {
	}

	/** From {@code JaymosPowersClient}. */
	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(ExpressionBuild::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> index = -1);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("expression_build"), ExpressionBuild::draw);
	}

	static boolean building() {
		return index >= 0;
	}

	/** Start building expression {@code i}; {@code byMouse}: it goes when the left button is let up, else at the next tap of ]. */
	static void start(Player player, int i, boolean byMouse) {
		if (i < 0 || i >= Expressions.NAMES.length || !Expressions.knows(player, i) || player.level() == null) {
			return;
		}
		index = i;
		since = player.level().getGameTime();
		mouse = byMouse;
		ClientPlayNetworking.send(new Expressions.Start(i));
	}

	static void letGo() {
		if (index >= 0) {
			index = -1;
			ClientPlayNetworking.send(new Expressions.LetGo());
		}
	}

	private static void tick(Minecraft minecraft) {
		if (index < 0) {
			return;
		}
		if (minecraft.player == null || minecraft.level == null || !minecraft.player.isAlive()) {
			index = -1;
			return;
		}
		if (minecraft.level.getGameTime() - since > Expressions.GIVE_UP + 2) {
			// (the server has let it go wrong by now)
			index = -1;
			return;
		}
		if (mouse && !leftDown) {
			letGo();
		}
	}

	private static void draw(GuiGraphicsExtractor graphics) {
		DeltaTracker delta = net.minecraft.client.Minecraft.getInstance().getDeltaTracker();
		Minecraft minecraft = Minecraft.getInstance();
		if (index < 0 || minecraft.level == null) {
			return;
		}
		float t = minecraft.level.getGameTime() - since + delta.getGameTimeDeltaPartialTick(false);
		float fill = t / Expressions.FULL;
		boolean over = fill > 1.0F;
		int cx = graphics.guiWidth() / 2, cy = graphics.guiHeight() / 2;
		float bandFrom = Expressions.BAND / (float)Expressions.FULL;
		for (int s = 0; s < SEGMENTS; s++) {
			float at = (s + 0.5F) / SEGMENTS;
			double angle = -Math.PI / 2.0 + at * Math.PI * 2.0;
			int x = cx + (int)Math.round(Math.cos(angle) * RING);
			int y = cy + (int)Math.round(Math.sin(angle) * RING);
			boolean band = at >= bandFrom;
			boolean filled = at <= fill;
			int colour = over ? (Mth.sin(t * 1.2F) > 0.0F ? OVER : 0xA0E04030) : filled ? band ? BAND_FILLED : FILLED : band ? BAND : EMPTY;
			graphics.fill(x - 1, y - 1, x + 1, y + 1, colour);
		}
	}
}
