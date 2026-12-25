package com.jaymospowers.client.power.nanite.look;

import java.util.Locale;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.client.SneakZoom;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.nest.Lurker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The visor's zoom: in the suit, the pack's own zoom (Shift + Left Alt, see {@code SneakZoom}) goes 2, 4 or 8 times in, picked with
 * the mouse wheel while you hold it. A reticle shows in the middle with a rangefinder beside it: the name of what's in the
 * middle, and how far away it is (up to {@link #RANGE} blocks). A spyglass worn as a bauble still gives the spyglass's own view.
 */
public final class VisorZoom {
	private VisorZoom() {
	}

	/** How far the rangefinder reaches (blocks). */
	public static final double RANGE = 512.0;
	/** The zooms the wheel picks between. */
	public static final int[] LEVELS = {2, 4, 8};
	/** The reticle's size (GUI pixels). */
	private static final int R = 26;

	/** What's in the middle (found each tick while zoomed): its name, how far, and whether it's a creature. */
	private static @Nullable String targetName;
	private static double targetDistance = -1.0;
	private static boolean targetCreature;

	/** The zoom is the visor's just now: suited up, the helmet's display on. */
	public static boolean ours() {
		return SuitHud.visor(Minecraft.getInstance().player);
	}

	/** The zoom picked (2, 4 or 8). */
	public static int level() {
		for (int one : LEVELS) {
			if (one == NanoSettings.zoom) {
				return one;
			}
		}
		return 4;
	}

	/** What's in the middle: a name, or null for nothing in range. */
	public static @Nullable String targetName() {
		return targetName;
	}

	/** How far away what's in the middle is (blocks), or -1. */
	public static double targetDistance() {
		return targetDistance;
	}

	/** Each client tick: what's in the middle, while zoomed. */
	public static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || !SneakZoom.plainZoom() || !ours()) {
			targetName = null;
			targetDistance = -1.0;
			return;
		}
		find(minecraft, player);
	}

	/** The mouse wheel while the zoom is held: the next zoom in (up) or out (down). True if it was ours. */
	public static boolean scroll(final double wheel) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (wheel == 0.0 || minecraft.player == null || minecraft.gui.screen() != null || !SneakZoom.plainZoom() || !ours()) {
			return false;
		}
		int at = 1;
		for (int i = 0; i < LEVELS.length; i++) {
			if (LEVELS[i] == level()) {
				at = i;
			}
		}
		final int next = Math.clamp(at + (wheel > 0.0 ? 1 : -1), 0, LEVELS.length - 1);
		if (next != at) {
			NanoSettings.zoom = LEVELS[next];
			NanoSettings.save();
			minecraft.player.playSound(SoundEvents.SPYGLASS_USE, 0.35F, 1.2F + 0.15F * next);
		}
		return true;
	}

	/** The block or creature in the middle of the view, out to RANGE blocks. */
	private static void find(final Minecraft minecraft, final LocalPlayer player) {
		final Entity camera = minecraft.getCameraEntity() != null ? minecraft.getCameraEntity() : player;
		final HitResult block = camera.pick(RANGE, 1.0F, false);
		final Vec3 eye = camera.getEyePosition(1.0F);
		final Vec3 look = camera.getViewVector(1.0F);
		double reach = block.getType() == HitResult.Type.MISS ? RANGE : block.getLocation().distanceTo(eye);
		final Vec3 end = eye.add(look.scale(reach));
		Entity nearest = null;
		double nearestSq = reach * reach;
		// (every creature this game knows about is close enough to check one by one; the whole box along a long look isn't)
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity == camera || entity == player || entity.isSpectator() || !entity.isPickable()
				|| entity instanceof LivingEntity living && living.isDeadOrDying()
				|| entity.getRootVehicle() == player.getRootVehicle() || entity.isInvisibleTo(player)) {
				continue;
			}
			final AABB box = entity.getBoundingBox().inflate(Math.max(0.1, entity.getPickRadius()));
			final java.util.Optional<Vec3> at = box.clip(eye, end);
			if (at.isPresent()) {
				final double sq = eye.distanceToSqr(at.get());
				if (sq < nearestSq) {
					nearestSq = sq;
					nearest = entity;
				}
			}
		}
		if (nearest != null) {
			targetName = SuitHud.name(nearest);
			targetDistance = Math.sqrt(nearestSq);
			targetCreature = nearest instanceof LivingEntity && !Lurker.disguised(nearest);
		} else if (block instanceof BlockHitResult hit && block.getType() == HitResult.Type.BLOCK) {
			targetName = minecraft.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString();
			targetDistance = reach;
			targetCreature = false;
		} else {
			targetName = null;
			targetDistance = -1.0;
			targetCreature = false;
		}
	}

	/** The reticle and the rangefinder (from the visor's drawing, in its color and fade). */
	public static void draw(final GuiGraphicsExtractor graphics, final int rgb, final float shown) {
		final float a = shown * SneakZoom.plainAmount();
		if (a <= 0.02F) {
			return;
		}
		final Minecraft minecraft = Minecraft.getInstance();
		final Font font = minecraft.font;
		final int cx = graphics.guiWidth() / 2;
		final int cy = graphics.guiHeight() / 2;
		final int line = alpha(rgb, 0.7F * a);
		final int dim = alpha(rgb, 0.35F * a);
		// the reticle: a ring broken at the four quarters, short ticks inside it, a dot in the middle
		for (int k = 0; k < 120; k++) {
			final double t = Math.PI * 2.0 * k / 120.0;
			final double off = Math.abs(Math.IEEEremainder(t, Math.PI / 2.0));
			if (off < 0.16) {
				continue;
			}
			final int x = cx + (int) Math.round(Math.cos(t) * R);
			final int y = cy + (int) Math.round(Math.sin(t) * R);
			graphics.fill(x, y, x + 1, y + 1, line);
		}
		graphics.fill(cx - R - 6, cy, cx - R + 4, cy + 1, line);
		graphics.fill(cx + R - 3, cy, cx + R + 7, cy + 1, line);
		graphics.fill(cx, cy - R - 6, cx + 1, cy - R + 4, line);
		graphics.fill(cx, cy + R - 3, cx + 1, cy + R + 7, line);
		graphics.fill(cx - 8, cy, cx - 4, cy + 1, dim);
		graphics.fill(cx + 5, cy, cx + 9, cy + 1, dim);
		graphics.fill(cx, cy - 8, cx + 1, cy - 4, dim);
		graphics.fill(cx, cy + 5, cx + 1, cy + 9, dim);
		graphics.fill(cx, cy, cx + 1, cy + 1, alpha(rgb, 0.9F * a));
		// the zoom, over the reticle
		final String zoom = "x" + level();
		graphics.text(font, zoom, cx - font.width(zoom) / 2, cy - R - 17, alpha(rgb, 0.9F * a), true);
		// the rangefinder, to its right
		final int x = cx + R + 11;
		if (targetName != null && targetDistance >= 0.0) {
			final String name = font.plainSubstrByWidth(targetName, 140);
			graphics.text(font, name, x, cy - 10, alpha(targetCreature ? 0xF0F0F0 : rgb, 0.95F * a), true);
			final String far = targetDistance >= 100.0 ? String.format(Locale.ROOT, "%d m", Math.round(targetDistance))
				: String.format(Locale.ROOT, "%.1f m", targetDistance);
			graphics.text(font, far, x, cy + 2, alpha(rgb, 0.85F * a), true);
		} else {
			graphics.text(font, Txt.s("zoom.out_of_range", "out of range"), x, cy - 4, alpha(rgb, 0.5F * a), true);
		}
	}

	private static int alpha(final int rgb, final float a) {
		return Math.clamp(Math.round(a * 255.0F), 0, 255) << 24 | rgb & 0xFFFFFF;
	}
}
