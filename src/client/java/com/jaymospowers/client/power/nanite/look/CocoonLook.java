package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.SuitColors;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Your Nanite Cocoons, on your screen alone (see server.CocoonServer): a faint beam of nanite light (your suit's light colour)
 * up from each one near you; and with every scan, each one in this world shows through walls with how far off it is, a far
 * one as a mark out toward it.
 */
public final class CocoonLook {
	private CocoonLook() {
	}

	/** How near a cocoon has to be for its beam to show (blocks), and how high the beam goes. */
	private static final double BEAM_SEEN = 64.0;
	private static final double BEAM = 24.0;
	/** Farther than this (blocks), the scan's mark hangs this far out toward it, where it's still drawn and read. */
	private static final double MARK = 40.0;
	private static final int AMETHYST = 0xFFD38FFA;

	private static List<GlobalPos> mine(final LocalPlayer player) {
		return player.getAttachedOrElse(NanoAttachments.COCOONS, List.of());
	}

	/** Every tick: the beams, and the marks while the last scan holds. */
	public static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || mine(player).isEmpty()) {
			return;
		}
		final double pulse = 0.6 + 0.4 * Math.sin(System.currentTimeMillis() / 600.0);
		final int light = SuitColors.lightColor(SuitColors.lights(SuitColors.of(player)));
		final float shown = ScanPulse.showing();
		for (GlobalPos cocoon : mine(player)) {
			if (cocoon.dimension() != minecraft.level.dimension()) {
				continue;
			}
			final Vec3 at = Vec3.atCenterOf(cocoon.pos());
			if (at.distanceToSqr(player.position()) <= BEAM_SEEN * BEAM_SEEN) {
				Gizmos.line(at, at.add(0.0, BEAM, 0.0), (int) Math.round(110 * pulse) << 24 | light & 0xFFFFFF, 3.0F);
			}
			if (shown > 0.0F) {
				mark(player, at, shown);
			}
		}
	}

	private static void mark(final LocalPlayer player, final Vec3 at, final float shown) {
		final Vec3 eye = player.getEyePosition();
		final double far = at.distanceTo(eye);
		final Vec3 spot = far <= MARK ? at : eye.add(at.subtract(eye).scale(MARK / far));
		final double size = far <= MARK ? 0.45 : 0.6;
		Gizmos.cuboid(AABB.ofSize(spot, size * 2.0, size * 2.0, size * 2.0), GizmoStyle.strokeAndFill(ARGB.multiplyAlpha(AMETHYST, shown), 2.5F,
			ARGB.multiplyAlpha(AMETHYST, shown * 0.25F))).setAlwaysOnTop();
		// (as big on screen whether it's near or far)
		final float scale = (float) Math.clamp(spot.distanceTo(eye) * 0.045, 0.32, 1.8);
		final String text = Txt.s("cocoon.mark", "Your cocoon, %s blocks", (int) Math.round(at.distanceTo(player.position())));
		final Vec3 over = spot.add(0.0, size + scale * 0.8, 0.0);
		// (a dark edge round the letters, a letter's dot wide, so they read against the sky too)
		final Vec3 up = player.getUpVector(1.0F).scale(scale / 16.0);
		final Vec3 right = player.getViewVector(1.0F).cross(player.getUpVector(1.0F)).scale(scale / 16.0);
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				if (x != 0 || y != 0) {
					words(text, over.add(right.scale(x)).add(up.scale(y)), 0xFF2A1140, shown, scale);
				}
			}
		}
		words(text, over.add(eye.subtract(over).normalize().scale(0.02)), 0xFFF2E6FF, shown, scale);
	}

	private static void words(final String text, final Vec3 at, final int color, final float shown, final float scale) {
		Gizmos.billboardText(text, at, TextGizmo.Style.forColorAndCentered(ARGB.multiplyAlpha(color, shown)).withScale(scale)).setAlwaysOnTop();
	}
}
