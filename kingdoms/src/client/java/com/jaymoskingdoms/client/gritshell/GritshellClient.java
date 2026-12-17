package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.gritshell.Gritshells;
import com.jaymoskingdoms.gritshell.Mudding;
import com.jaymoskingdoms.gritshell.ShellHiding;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * The gritshell's client side: its model and renderers, its particles, the mud it leaves on you (muddy hotbar slots,
 * the smear over your sight) and hiding in its Shell (double-tap sneak standing on the ground to go in or come out;
 * while in, the view is held first person and goes dark inside the shell).
 */
public final class GritshellClient {
	/** Two sneak presses closer than this (ms) are a double tap (the mod's). */
	static final long DOUBLE_TAP_MS = 300L;
	/** How long the smear over your sight lasts, and its fade in and out (ticks; the mod's). */
	static final int SMEAR_TICKS = 200, SMEAR_IN = 10, SMEAR_OUT = 20;
	/** Muddy slots fade over their last ticks (the mod's). */
	static final int SLOT_FADE = 20;
	/** Ticks the shell takes to close round you, and how dark it is once closed (0-255). */
	static final int CLOSE_TICKS = 20, SHELL_DARK = 150;

	static final Identifier HOTBAR_MUD = JaymosKingdoms.id("gritshell/muddy_slot_hud");
	static final Identifier SLOT_MUD = JaymosKingdoms.id("gritshell/muddy_slot");
	static final Identifier SMEAR = JaymosKingdoms.id("gritshell/mud_outline");

	private static long lastSneak;
	private static boolean sneakWasDown;
	private static @Nullable CameraType viewBefore;

	private GritshellClient() {
	}

	public static void register() {
		ModelLayerRegistry.registerModelLayer(GritshellRenderer.LAYER, GritshellGeometry::createBodyLayer);
		ModelLayerRegistry.registerModelLayer(OldTurtleRenderer.LAYER, OldTurtleGeometry::createBodyLayer);
		ModelLayerRegistry.registerModelLayer(MudBallRenderer.LAYER, MudBallGeometry::createBodyLayer);
		ModelLayerRegistry.registerModelLayer(ShellLook.LAYER, ShellItemGeometry::createBodyLayer);
		EntityRenderers.register(Gritshells.GRITSHELL, GritshellRenderer::new);
		EntityRenderers.register(Gritshells.OLD_TURTLE, OldTurtleRenderer::new);
		EntityRenderers.register(Gritshells.MUD_BALL, MudBallRenderer::new);
		GritshellParticles.register();
		ShellArmourLook.register();
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, JaymosKingdoms.id("gritshell_muddy_slots"), GritshellClient::drawHotbarMud);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("gritshell_smear"), GritshellClient::drawSmear);
		ClientTickEvents.END_CLIENT_TICK.register(GritshellClient::tick);
	}

	/** How strongly a muddy slot of {@code player}'s shows (0 clean), fading over its last ticks. */
	public static float slotMud(LocalPlayer player, int index, float partialTick) {
		Mudding.Muck muck = player.getAttached(Mudding.MUCK);
		if (muck == null || index < 0 || index >= muck.slots().length) {
			return 0.0F;
		}
		float left = muck.slots()[index] - player.level().getGameTime() - partialTick;
		return left <= 0.0F ? 0.0F : Math.min(1.0F, left / SLOT_FADE);
	}

	/** Mud over one of your own slots in a container screen (slot space). */
	public static void slotOverlay(GuiGraphicsExtractor graphics, LocalPlayer player, net.minecraft.world.inventory.Slot slot) {
		float alpha = slotMud(player, slot.getContainerSlot(), Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (alpha > 0.0F) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_MUD, slot.x, slot.y, 16, 16, ARGB.white(alpha));
		}
	}

	private static void drawHotbarMud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || player.isSpectator()) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int left = graphics.guiWidth() / 2 - 91, top = graphics.guiHeight() - 22;
		for (int i = 0; i < 9; i++) {
			float alpha = slotMud(player, i, partial);
			if (alpha > 0.0F) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR_MUD, left + i * 20, top, 22, 22, ARGB.white(alpha));
			}
		}
	}

	private static void drawSmear(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		long now = player.level().getGameTime();
		Long since = player.getAttached(ShellHiding.HIDING_SINCE);
		if (since != null && minecraft.options.getCameraType().isFirstPerson()) {
			float closed = Mth.clamp((now - since + partial) / CLOSE_TICKS, 0.0F, 1.0F);
			insideShell(graphics, closed);
		}
		Mudding.Muck muck = player.getAttached(Mudding.MUCK);
		if (muck == null || muck.smeared() <= 0L) {
			return;
		}
		float age = now - muck.smeared() + partial;
		if (age < 0.0F || age >= SMEAR_TICKS) {
			return;
		}
		float alpha = Math.min(Math.min(1.0F, age / SMEAR_IN), Math.min(1.0F, (SMEAR_TICKS - age) / SMEAR_OUT));
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SMEAR, 0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.white(alpha));
	}

	/** The dark of the shell round you: closing in from the edges, then all but a little light through the opening. */
	private static void insideShell(GuiGraphicsExtractor graphics, float closed) {
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		int dark = Math.round(SHELL_DARK * closed);
		graphics.fill(0, 0, w, h, ARGB.color(dark, 12, 9, 6));
		int rim = Math.round(Math.min(w, h) * 0.18F * closed);
		int rimColour = ARGB.color(Math.round(220 * closed), 8, 6, 4);
		graphics.fill(0, 0, w, rim, rimColour);
		graphics.fill(0, h - rim, w, h, rimColour);
		graphics.fill(0, rim, rim, h - rim, rimColour);
		graphics.fill(w - rim, rim, w, h - rim, rimColour);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			sneakWasDown = false;
			return;
		}
		boolean hiding = ShellHiding.hiding(player);
		// held first person while in the shell, given back after
		if (hiding) {
			if (viewBefore == null) {
				viewBefore = minecraft.options.getCameraType();
			}
			if (!minecraft.options.getCameraType().isFirstPerson()) {
				minecraft.options.setCameraType(CameraType.FIRST_PERSON);
			}
		} else if (viewBefore != null) {
			minecraft.options.setCameraType(viewBefore);
			viewBefore = null;
		}
		boolean down = minecraft.options.keyShift.isDown();
		boolean pressed = down && !sneakWasDown;
		sneakWasDown = down;
		if (!pressed || minecraft.gui.screen() != null || !ShellHiding.wearing(player) || !player.onGround()) {
			return;
		}
		if (hiding) {
			Long since = player.getAttached(ShellHiding.HIDING_SINCE);
			if (since != null && player.level().getGameTime() - since < CLOSE_TICKS) {
				return;
			}
		}
		long now = System.currentTimeMillis();
		if (now - lastSneak < DOUBLE_TAP_MS) {
			lastSneak = 0L;
			ClientPlayNetworking.send(new ShellHiding.Toggle(!hiding));
		} else {
			lastSneak = now;
		}
	}
}
