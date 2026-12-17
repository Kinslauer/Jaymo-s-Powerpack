package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HeartPops;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@link HeartPops}: changes close together add up into one, and the talk wheels show the latest beside
 * their hearts ({@link #recent}). Andy (2026-12-15, his note on the branching-talk picks): "you should no longer see the
 * -heart in world": the "+1 ❤" / "-1 ❤" that rose from the person's head is no longer drawn ({@link #draw} is kept, unhooked).
 * Andy (2026-12-17): "thought bubble icons should also relate like a down arrow with a heart for negative interactions": each
 * change puts a heart bubble over them instead ({@link ThoughtBubblesClient#felt}), with no number in the world.
 */
public final class HeartPopsClient {
	/** How long a pop shows (ticks), how high it rises (blocks), and how soon a second change adds to it (ticks). */
	static final int LIFE = 50, JOIN_TICKS = 10;
	static final double RISE = 0.6;
	/** How long the wheels show the change beside the hearts (ticks). */
	static final int RECENT_TICKS = 80;
	static final int UP = 0x55FF77, DOWN = 0xFF5A46;

	private static final class Pop {
		final int id;
		int by;
		final long born;

		Pop(int id, int by, long born) {
			this.id = id;
			this.by = by;
			this.born = born;
		}
	}

	private static final List<Pop> POPS = new ArrayList<>();

	private HeartPopsClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(HeartPops.Shift.TYPE, (payload, context) -> shifted(payload.id(), payload.by()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> POPS.clear());
	}

	private static long now() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level == null ? 0L : minecraft.level.getGameTime();
	}

	private static void shifted(int id, int by) {
		// (Andy's picks a1, a2: a heart bubble, down or up, over them for a few seconds; MCA's own motes are gone, McaInteractionMotesMixin)
		ThoughtBubblesClient.felt(id, by < 0);
		long now = now();
		// (nothing draws them in the world now: only the wheels' latest is kept)
		POPS.removeIf(p -> now - p.born >= RECENT_TICKS || now < p.born);
		for (Pop p : POPS) {
			if (p.id == id && now - p.born < JOIN_TICKS && Integer.signum(p.by) == Integer.signum(by)) {
				// (held short of wrapping round: a huge shift once showed a loss as "+2147483640")
				p.by = (int)Math.max(Integer.MIN_VALUE + 1, Math.min(Integer.MAX_VALUE, (long)p.by + by));
				return;
			}
		}
		POPS.add(new Pop(id, by, now));
	}

	/** The latest change in {@code entityId}'s hearts for you, if it came within {@link #RECENT_TICKS}; else 0. */
	public static int recent(int entityId) {
		long now = now();
		for (int i = POPS.size() - 1; i >= 0; i--) {
			Pop p = POPS.get(i);
			if (p.id == entityId && now - p.born < RECENT_TICKS) {
				return p.by;
			}
		}
		return 0;
	}

	/** "+2 ❤" / "-1 ❤". */
	public static Component label(int by) {
		return Component.translatable("gui.jaymoskingdoms.hearts.pop", (by > 0 ? "+" : "") + by);
	}

	public static int colour(int by) {
		return by > 0 ? UP : DOWN;
	}

	@SuppressWarnings("unused")
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (POPS.isEmpty() || minecraft.level == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		long now = now();
		for (Iterator<Pop> it = POPS.iterator(); it.hasNext();) {
			Pop p = it.next();
			float age = now - p.born + partial;
			if (age >= RECENT_TICKS) {
				it.remove();
				continue;
			}
			if (age >= LIFE) {
				continue;
			}
			Entity e = minecraft.level.getEntity(p.id);
			if (e == null || DialogueCinematic.hidesPlayer(e)) {
				continue;
			}
			float t = age / LIFE;
			Vec3 at = e.getPosition(partial).add(0.0, e.getBbHeight() + 0.35 + RISE * t, 0.0);
			int[] xy = toScreen(minecraft, graphics, at);
			if (xy == null) {
				continue;
			}
			int alpha = Mth.clamp((int)(255 * (t < 0.6F ? 1.0F : (1.0F - t) / 0.4F)), 16, 255);
			graphics.centeredText(minecraft.font, label(p.by), xy[0], xy[1], alpha << 24 | colour(p.by));
		}
	}

	/** Where {@code at} falls on the screen (gui pixels), or null behind the camera. */
	static int @Nullable [] toScreen(Minecraft minecraft, GuiGraphicsExtractor graphics, Vec3 at) {
		Camera camera = minecraft.gameRenderer.mainCamera();
		Vec3 d = at.subtract(camera.position());
		Vector3fc forward = camera.forwardVector(), left = camera.leftVector(), up = camera.upVector();
		double z = d.x * forward.x() + d.y * forward.y() + d.z * forward.z();
		if (z < 0.1) {
			return null;
		}
		double x = d.x * left.x() + d.y * left.y() + d.z * left.z();
		double y = d.x * up.x() + d.y * up.y() + d.z * up.z();
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
		return new int[] { (int)(w / 2.0 * (1.0 - x / z / (tan * w / h))), (int)(h / 2.0 * (1.0 - y / z / tan)) };
	}
}
