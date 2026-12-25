package com.jaymospowers.client.power.nanite.look;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Places shown on your screen: an icon over each one with its name and how far, held at the nearest edge while it's out of view.
 * What shows them says for how long (home, with each scan: see ScanPulse). Only on your screen.
 */
public final class HorizonMarks {
	private HorizonMarks() {
	}

	/** A place to show: until when (System.currentTimeMillis), and how it fades out at the end. */
	public record Mark(ItemStack icon, @Nullable String name, Vec3 at, ResourceKey<Level> dimension, int color) {
	}

	private record Group(List<Mark> marks, long until) {
	}

	/** The last bit of a group's time, fading out (ms). */
	private static final long FADE = 1500L;
	/** How far in from the screen's edge a held mark sits (gui pixels). */
	private static final int INSET = 14;
	private static final Map<String, Group> GROUPS = new HashMap<>();

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "horizon_marks"),
			(graphics, delta) -> HorizonMarks.draw(graphics));
	}

	/** Shows these places (in place of whatever this group showed) for this many seconds. */
	public static void show(final String group, final List<Mark> marks, final float seconds) {
		synchronized (GROUPS) {
			GROUPS.put(group, new Group(List.copyOf(marks), System.currentTimeMillis() + (long) (seconds * 1000.0F)));
		}
	}

	public static void hide(final String group) {
		synchronized (GROUPS) {
			GROUPS.remove(group);
		}
	}

	public static void clear() {
		synchronized (GROUPS) {
			GROUPS.clear();
		}
	}

	/** The places a group shows right now (for tests). */
	public static List<Mark> showing(final String group) {
		synchronized (GROUPS) {
			final Group shown = GROUPS.get(group);
			return shown == null || shown.until() < System.currentTimeMillis() ? List.of() : shown.marks();
		}
	}

	/** "412 m" (or "1.3 km"). */
	public static String distance(final double blocks) {
		return blocks >= 1000.0 ? Txt.s("marks.km", "%s km", String.format(java.util.Locale.ROOT, "%.1f", blocks / 1000.0))
			: Txt.s("marks.m", "%s m", (int) Math.round(blocks));
	}

	private static void draw(final GuiGraphicsExtractor graphics) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		ScanPulse.drawLook(graphics, minecraft.player);
		final long now = System.currentTimeMillis();
		final List<Mark> marks = new ArrayList<>();
		final List<Float> fades = new ArrayList<>();
		synchronized (GROUPS) {
			GROUPS.values().removeIf(group -> group.until() < now);
			for (Group group : GROUPS.values()) {
				final float fade = Math.min(1.0F, (group.until() - now) / (float) FADE);
				for (Mark mark : group.marks()) {
					if (mark.dimension() == minecraft.level.dimension()) {
						marks.add(mark);
						fades.add(fade);
					}
				}
			}
		}
		if (marks.isEmpty()) {
			return;
		}
		final Camera camera = minecraft.gameRenderer.mainCamera();
		final int w = graphics.guiWidth();
		final int h = graphics.guiHeight();
		final Font font = minecraft.font;
		for (int i = 0; i < marks.size(); i++) {
			final Mark mark = marks.get(i);
			final float[] at = OnScreen.held(camera, mark.at(), w, h, INSET);
			final int x = Math.round(at[0]);
			final int y = Math.round(at[1]);
			final int alpha = Math.max(8, Math.round(255.0F * fades.get(i)));
			graphics.item(mark.icon(), x - 8, y - 8);
			final double blocks = Math.sqrt(mark.at().distanceToSqr(minecraft.player.position()));
			final String label = (mark.name() != null && !mark.name().isEmpty() ? mark.name() + "  " : "") + distance(blocks);
			final int width = font.width(label);
			final int left = Math.max(2, Math.min(w - width - 2, x - width / 2));
			final int top = y + 10 > h - 12 ? y - 20 : y + 10;
			graphics.fill(left - 2, top - 1, left + width + 2, top + 9, (alpha * 3 / 8) << 24);
			graphics.text(font, label, left, top, alpha << 24 | (mark.color() & 0xFFFFFF), true);
		}
	}
}
