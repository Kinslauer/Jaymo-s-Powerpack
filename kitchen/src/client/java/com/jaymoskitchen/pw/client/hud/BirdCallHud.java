package com.jaymoskitchen.pw.client.hud;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Emotes;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * An ally's bird call ({@link Emotes#BIRD_CALL}): a small marker where they called from, with their name and how far,
 * for {@link #SHOW_TICKS}. Off the screen it sits at the edge, pointing the way.
 */
public final class BirdCallHud {
	static final int SHOW_TICKS = 120, FADE_TICKS = 30, EDGE = 12;
	static final int COLOR = 0x9FE8B0;

	private record Mark(Vec3 at, String name, long until) {
	}

	private static final List<Mark> MARKS = new ArrayList<>();

	private BirdCallHud() {
	}

	/** From {@code JaymosPowersClient}. */
	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Emotes.BirdCalled.TYPE, (payload, ctx) -> {
			long now = ctx.client().level == null ? 0L : ctx.client().level.getGameTime();
			MARKS.removeIf(m -> m.name.equals(payload.name()));
			MARKS.add(new Mark(new Vec3(payload.x(), payload.y(), payload.z()), payload.name(), now + SHOW_TICKS));
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MARKS.clear());
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("bird_call"), BirdCallHud::draw);
	}

	private static void draw(GuiGraphicsExtractor graphics) {
		DeltaTracker delta = net.minecraft.client.Minecraft.getInstance().getDeltaTracker();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || MARKS.isEmpty()) {
			return;
		}
		long now = minecraft.level.getGameTime();
		MARKS.removeIf(m -> now >= m.until || m.until - now > SHOW_TICKS + 20);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		Camera camera = minecraft.gameRenderer.mainCamera();
		for (Mark m : MARKS) {
			long left = m.until - now;
			int alpha = KMth.clamp((int)(255 * Math.min(1.0F, left / (float)FADE_TICKS)), 16, 255);
			Vec3 d = m.at.subtract(camera.position());
			Vector3fc forward = camera.forwardVector(), side = camera.leftVector(), up = camera.upVector();
			double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
			double x = d.x * side.x() + d.y * side.y() + d.z * side.z();
			double y = d.x * up.x() + d.y * up.y() + d.z * up.z();
			float fov = camera.getFov() > 1.0F ? camera.getFov() : minecraft.options.fov().get();
			double scale = h * 0.5 / Math.tan(Math.toRadians(fov) * 0.5);
			double sx, sy;
			if (z > 0.2) {
				sx = w * 0.5 - x / z * scale;
				sy = h * 0.5 - y / z * scale;
			} else {
				// behind: push it out to the edge on the side it lies
				double len = Math.max(1.0E-3, Math.sqrt(x * x + y * y));
				sx = w * 0.5 - x / len * w;
				sy = h * 0.5 - y / len * h;
			}
			boolean edge = sx < EDGE || sy < EDGE || sx > w - EDGE || sy > h - EDGE;
			sx = KMth.clamp(sx, EDGE, w - EDGE);
			sy = KMth.clamp(sy, EDGE + 10, h - EDGE);
			int cx = (int)sx, cy = (int)sy;
			int c = alpha << 24 | COLOR;
			// a small diamond
			for (int i = 0; i < 4; i++) {
				graphics.fill(cx - i, cy - 3 + i, cx + i + 1, cy - 2 + i, c);
				graphics.fill(cx - i, cy + 3 - i, cx + i + 1, cy + 4 - i, c);
			}
			int metres = (int)Math.round(Math.sqrt(d.lengthSqr()));
			Component label = edge ? Component.literal(m.name + " " + metres + "m")
				: Component.translatable("screen.jaymoskitchen.bird_call.marker", m.name).append(" " + metres + "m");
			graphics.centeredText(minecraft.font, label, cx, cy - 13, c);
		}
	}
}
