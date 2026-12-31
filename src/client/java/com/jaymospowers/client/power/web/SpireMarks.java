package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.nanite.look.OnScreen;
import com.jaymospowers.power.web.ShellSpire;
import java.util.HashMap;
import java.util.Map;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What somebody with a hand on the Reef's spire hears ({@link ShellSpire}), on their own screen only: a small mark over every drake, everybody
 * taken and every hive, through walls and however far off, held at the screen's edge when it's out of view. They swell with a heartbeat, and
 * the one you look at says how far it is. The same way a wearer feels where the spire itself is.
 */
final class SpireMarks {
	// ---- tuning ----
	/** How long one takes to come up and to go (ticks), how near the edge of the screen it's held (gui pixels), and the beat (ticks). */
	private static final float COMES = 8.0F, GOES = 16.0F;
	private static final int INSET = 14, BEAT = 24;
	/** Within this many gui pixels of the middle of the screen its distance is shown. */
	private static final double LOOKED = 22.0;

	/** Each kind's picture and colour, by {@link ShellSpire#DRAKE} and the rest. */
	private static final String[][] PICTURES = {
		{"#.........#", "##...#...##", "###.###.###", ".#########.", "...#####...", ".....#....."},
		{".###.", ".###.", "..#..", "#####", ".###.", ".###.", ".#.#.", ".#.#."},
		{"...#...", "...#...", "..###..", "..###..", ".#####.", ".#####.", "#######"},
		{"....#..", "...##..", "..##...", "..##...", "..###..", ".####..", ".#####.", "#######"}
	};
	private static final int[] COLORS = {0xE8323C, 0xC9B4F0, 0xA04BC0, 0xFF6A4A};
	private static final int SHADE = 0x140A18;

	/** One of them: where it was, where it is, when that was told, when it was first heard and when it's gone (the world's time). */
	private record Shown(int kind, Vec3 from, Vec3 to, long told, long since, long until) {
		Vec3 at(double now) {
			return this.from.lerp(this.to, Mth.clamp((now - this.told) / 20.0, 0.0, 1.0));
		}
	}

	private static Map<Long, Shown> shown = new HashMap<>();

	private SpireMarks() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ShellSpire.Hear.TYPE, (payload, context) -> hear(context.client(), payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> shown = new HashMap<>());
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("shell_spire_marks"), SpireMarks::draw);
	}

	private static void hear(Minecraft minecraft, ShellSpire.Hear payload) {
		if (minecraft.level == null) {
			return;
		}
		long now = minecraft.level.getGameTime();
		Map<Long, Shown> next = new HashMap<>();
		for (ShellSpire.Mark mark : payload.marks()) {
			if (mark.kind() < 0 || mark.kind() >= PICTURES.length) {
				continue;
			}
			long key = (long) mark.kind() << 32 | mark.id() & 0xFFFFFFFFL;
			Shown was = shown.get(key);
			Vec3 at = new Vec3(mark.x(), mark.y(), mark.z());
			boolean same = was != null && now < was.until;
			next.put(key, new Shown(mark.kind(), same ? was.at(now) : at, at, now, same ? was.since : now, now + payload.ticks()));
		}
		shown = next;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (shown.isEmpty() || minecraft.player == null || minecraft.level == null) {
			return;
		}
		long time = minecraft.level.getGameTime();
		shown.values().removeIf(mark -> time >= mark.until || time < mark.since);
		if (minecraft.level.dimension() != Level.OVERWORLD) {
			return;
		}
		double now = time + delta.getGameTimeDeltaPartialTick(false);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		Camera camera = minecraft.gameRenderer.mainCamera();
		// (a thump and a softer one after it)
		double beat = now % BEAT;
		float swell = (float) Math.max(Math.max(0.0, 1.0 - beat / 5.0), 0.6 * (beat < 7.0 ? 0.0 : Math.max(0.0, 1.0 - (beat - 7.0) / 6.0)));
		Shown looked = null;
		float[] where = null;
		double nearest = LOOKED;
		for (Shown mark : shown.values()) {
			float[] at = OnScreen.held(camera, mark.at(now), w, h, INSET);
			float in = (float) Mth.clamp((now - mark.since) / COMES, 0.0, 1.0), out = (float) Mth.clamp((mark.until - now) / GOES, 0.0, 1.0);
			float strength = Math.min(in, out) * (0.55F + 0.45F * swell);
			picture(graphics, PICTURES[mark.kind], Math.round(at[0]), Math.round(at[1]), COLORS[mark.kind], strength);
			double off = Math.hypot(at[0] - w / 2.0, at[1] - h / 2.0);
			if (off < nearest && OnScreen.at(camera, mark.at(now), w, h) != null) {
				nearest = off;
				looked = mark;
				where = at;
			}
		}
		if (looked != null) {
			int far = (int) Math.round(looked.at(now).distanceTo(camera.position()));
			graphics.centeredText(minecraft.font, Component.literal(far + "m"), Math.round(where[0]), Math.round(where[1]) + 7, 0xFF000000 | COLORS[looked.kind]);
		}
	}

	/** A picture with its middle at {@code cx}, {@code cy}, a run of pixels at a time. */
	private static void picture(GuiGraphicsExtractor graphics, String[] rows, int cx, int cy, int color, float strength) {
		int alpha = Mth.clamp(Math.round(255.0F * strength), 0, 255);
		if (alpha < 8) {
			return;
		}
		int left = cx - rows[0].length() / 2, top = cy - rows.length / 2;
		if (!LowEndMode.on()) {
			runs(graphics, rows, left, top, 1, alpha * 5 / 8 << 24 | SHADE);
		}
		runs(graphics, rows, left, top, 0, alpha << 24 | color);
	}

	private static void runs(GuiGraphicsExtractor graphics, String[] rows, int left, int top, int grown, int color) {
		for (int y = 0; y < rows.length; y++) {
			String row = rows[y];
			int from = row.indexOf('#');
			while (from >= 0) {
				int to = from;
				while (to < row.length() && row.charAt(to) == '#') {
					to++;
				}
				graphics.fill(left + from - grown, top + y - grown, left + to + grown, top + y + 1 + grown, color);
				from = row.indexOf('#', to);
			}
		}
	}
}
