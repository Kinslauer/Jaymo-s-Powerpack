package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Vector3f;

/**
 * One of the nanites' six legs (Andy's round 2 picks): no rods, no joints, a shapeless swirling stream of the swarm's loose
 * cubes along the leg's line, from where it roots at the waist, through the knee, to where it stands, thick at the waist
 * and thinning to the tip, in your legs' own colours (see LegPalette) with the amethyst glinting between.
 */
public final class NanoLegs {
	private NanoLegs() {
	}

	/** Cubes per leg. */
	private static final int CUBES = 150;

	/**
	 * Draws leg {@code index} through {@code hip}, {@code knee} and {@code tip} (camera-relative), {@code px} blocks to a
	 * model pixel, for player {@code who} ({@code fallback} the colour if their legs can't be read).
	 */
	public static void submit(final SubmitNodeCollector collector, final Vector3f hip, final Vector3f knee, final Vector3f tip, final float px,
		final int light, final int fallback, final int who, final float energy, final float seconds, final int index) {
		// a smooth line through the knee (no joint): halfway along it passes the knee
		final double cx = 2.0 * knee.x - 0.5 * (hip.x + tip.x), cy = 2.0 * knee.y - 0.5 * (hip.y + tip.y), cz = 2.0 * knee.z - 0.5 * (hip.z + tip.z);
		final CubeStream.Curve curve = (u, at, way) -> {
			final double a = (1 - u) * (1 - u), b = 2 * u * (1 - u), c = u * u;
			at[0] = a * hip.x + b * cx + c * tip.x;
			at[1] = a * hip.y + b * cy + c * tip.y;
			at[2] = a * hip.z + b * cz + c * tip.z;
			way[0] = 2 * (1 - u) * (cx - hip.x) + 2 * u * (tip.x - cx);
			way[1] = 2 * (1 - u) * (cy - hip.y) + 2 * u * (tip.y - cy);
			way[2] = 2 * (1 - u) * (cz - hip.z) + 2 * u * (tip.z - cz);
			final double len = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
			if (len > 1.0E-6) {
				way[0] /= len;
				way[1] /= len;
				way[2] /= len;
			} else {
				way[1] = -1.0;
			}
		};
		final List<float[]> solids = new ArrayList<>(), glows = new ArrayList<>();
		final CubeStream.Sink sink = new CubeStream.Sink() {
			@Override
			public void cube(final double x, final double y, final double z, final float[] a, final int color) {
				// (a colour kept as two halves: a float holds 16 bits exactly)
				solids.add(new float[] {(float) x, (float) y, (float) z, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], color & 0xFFFF, color >>> 16});
			}

			@Override
			public void glow(final double x, final double y, final double z, final float[] a, final int color) {
				glows.add(new float[] {(float) x, (float) y, (float) z, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], color & 0xFFFF, color >>> 16});
			}
		};
		final int fill = fallback < 0 ? com.jaymospowers.power.nanite.form.SuitColors.OWN_PLATES : fallback;
		final net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		final CubeStream.Paint paint = LegPalette.paint(level != null && level.getEntity(who) instanceof net.minecraft.world.entity.player.Player player ? player : null,
			who, fill);
		CubeStream.draw(curve, new CubeStream.Look(CUBES, 2.6F * px, 1.0F * px, px, 0.18F, 1.0F), seconds, 4099 + index * 613 + who * 31,
			(s, hash) -> paint.color(0.35F + 0.65F * s, hash), energy, 1.0F, 1.0F, null,
			(s, cos, sin, hash, pos) -> {
			}, sink);
		final PoseStack camera = new PoseStack();
		collector.submitCustomGeometry(camera, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final float[] a = new float[9];
			for (float[] c : solids) {
				System.arraycopy(c, 3, a, 0, 9);
				NanoCubes.box(buffer, pose, c[0], c[1], c[2], a, (int) c[13] << 16 | (int) c[12], light);
			}
		});
		if (!glows.isEmpty() && NanoSettings.glow) {
			collector.submitCustomGeometry(camera, RenderTypes.lightning(), (pose, buffer) -> {
				final float[] a = new float[9];
				for (float[] g : glows) {
					System.arraycopy(g, 3, a, 0, 9);
					Glow.box(buffer, g[0], g[1], g[2], a, (int) g[13] << 16 | (int) g[12]);
				}
			});
		}
	}
}
