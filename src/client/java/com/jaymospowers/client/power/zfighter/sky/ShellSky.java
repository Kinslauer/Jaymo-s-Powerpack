package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.web.BlackShell;
import com.jaymospowers.power.web.ShellHoles;
import com.jaymospowers.power.web.ReefHeart;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The black shell closing over the Overworld ({@link BlackShell}), as it's seen from the ground: plates of it, each shutting in its own
 * time, the top of the sky first and the horizon last, with strands strung across the gaps between them; and once it's shut, the Reef's
 * own heart now and then showing red in its seams. All of it drawn here, a few hundred flat pieces; it costs the server nothing.
 */
@Environment(EnvType.CLIENT)
final class ShellSky {
	// ---- tuning ----
	/** Laid in this many rings from just over the horizon to straight up, of this many plates, this far out (blocks, before it's spread out past the land). */
	private static final int RINGS = 13, PIECES = 40;
	private static final double LOWEST = Math.toRadians(3.0);
	private static final float AT = 60.0F;
	/** The horizon shuts this much later than the top of the sky (share of the whole), and how patchy it is. */
	private static final float LATER = 0.45F, PATCHY = 0.42F;
	/** Strands are strung over a gap this long before it shuts (share of the whole), this wide (blocks). */
	private static final float STRUNG = 0.22F, STRAND = 0.32F;
	/** Its plates' darkest and lightest, and the red in the seams with a beat. */
	private static final int DARKEST = 0xFF040206, LIGHTEST = 0xFF120C17, SEAM = 0xFF6E0F14;

	private static final Vec3[][] CORNERS = new Vec3[RINGS + 1][PIECES];
	/** When each plate shuts (0 to 1), and how light it is. */
	private static final float[][] SHUTS = new float[RINGS][PIECES], TONE = new float[RINGS][PIECES];

	static {
		for (int r = 0; r <= RINGS; r++) {
			for (int p = 0; p < PIECES; p++) {
				// (each corner a little out of true, so no two plates are alike; the lowest and the very top stay put)
				boolean loose = r > 0 && r < RINGS;
				double up = Mth.lerp((r + (loose ? (roll(r, p, 1) - 0.5) * 0.7 : 0.0)) / RINGS, LOWEST, Math.PI / 2.0);
				double round = Math.PI * 2.0 * (p + (loose ? (roll(r, p, 2) - 0.5) * 0.7 : 0.0)) / PIECES;
				CORNERS[r][p] = new Vec3(Math.cos(round) * Math.cos(up), Math.sin(up), Math.sin(round) * Math.cos(up)).scale(AT);
			}
		}
		for (int r = 0; r < RINGS; r++) {
			for (int p = 0; p < PIECES; p++) {
				float low = 1.0F - (r + 0.5F) / RINGS, round = (float) (Math.PI * 2.0 * p / PIECES);
				// (broad patches, and each plate its own bit)
				float patch = 0.5F + 0.22F * Mth.sin(round * 3.0F + r * 0.9F) + 0.16F * Mth.sin(round * 7.0F - r * 1.7F) + 0.24F * (roll(r, p, 3) - 0.5F);
				SHUTS[r][p] = Mth.clamp(0.05F + LATER * low + PATCHY * patch, 0.03F, 0.97F);
				TONE[r][p] = roll(r, p, 4);
			}
		}
	}

	private ShellSky() {
	}

	private static float roll(int r, int p, int which) {
		int h = r * 73856093 ^ p * 19349663 ^ which * 83492791;
		h = (h ^ h >>> 13) * 1274126177;
		return ((h ^ h >>> 16) & 0xFFFF) / 65535.0F;
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(BlackShell.Sync.TYPE, (payload, context) -> BlackShell.hear(payload.over()));
		ClientPlayNetworking.registerGlobalReceiver(ShellHoles.Sync.TYPE, (payload, context) -> ShellHoles.hear(payload.holes()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			BlackShell.forget();
			ShellHoles.hear(java.util.List.of());
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null) {
				boolean above = minecraft.level.dimension() != Level.OVERWORLD
					|| Stacked.realm(minecraft.level, minecraft.gameRenderer.mainCamera().position().y) == ZFighterHighSky.HIGH_SKY;
				Vec3 eye = minecraft.gameRenderer.mainCamera().position();
				// (a hole rung in it lets the day in where it's rung)
				BlackShell.ease(above ? 0.0F : 1.0F - ShellHoles.open(eye.x, eye.z, minecraft.level.getGameTime()));
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(ShellSky::draw);
	}

	private static void draw(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		float over = BlackShell.dark();
		if (minecraft.level == null || over <= 0.0F || minecraft.level.dimension() != Level.OVERWORLD) {
			return;
		}
		// (laid out past the land, so the hills stand in front of it)
		float spread = Math.max(1.0F, HighSkyClient.DEEP_SKY_SHARE * minecraft.options.getEffectiveRenderDistance() * 16.0F / HighSkyClient.DOME);
		float beat = over < 0.9F ? 0.0F : ReefHeart.glow(minecraft.level.getGameTime(), 0.5);
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.scale(spread, spread, spread);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(HighSkyClient.ATLAS), (pose, buffer) -> plates(buffer, pose, over, beat));
		poseStack.popPose();
	}

	private static void plates(VertexConsumer buffer, PoseStack.Pose pose, float over, float beat) {
		// (half the pieces on a weak machine: every other plate drawn twice as wide)
		int step = LowEndMode.on() ? 2 : 1;
		for (int r = 0; r < RINGS; r++) {
			for (int p = 0; p < PIECES; p += step) {
				Vec3 a = CORNERS[r][p], b = CORNERS[r][(p + step) % PIECES], c = CORNERS[r + 1][(p + step) % PIECES], d = CORNERS[r + 1][p];
				float left = SHUTS[r][p] - over;
				if (left <= 0.0F) {
					int colour = ARGB.srgbLerp(TONE[r][p], DARKEST, LIGHTEST);
					if (beat > 0.0F) {
						// (one side of each is lit by it: that's the seam)
						int lit = ARGB.srgbLerp(beat * (0.35F + 0.65F * TONE[r][p]), colour, SEAM);
						quad(buffer, pose, a, lit, b, colour, c, colour, d, colour);
					} else {
						quad(buffer, pose, a, colour, b, colour, c, colour, d, colour);
					}
				} else if (left < STRUNG) {
					// strands across it, and it draws in from its corners as they thicken
					float thick = STRAND * (1.4F - left / STRUNG);
					strand(buffer, pose, a, c, thick);
					strand(buffer, pose, b, d, thick * 0.7F);
					if (left < STRUNG * 0.5F) {
						strand(buffer, pose, a.add(b).scale(0.5), c.add(d).scale(0.5), thick * 0.6F);
						strand(buffer, pose, a, b, thick * 1.6F);
						strand(buffer, pose, d, a, thick * 1.6F);
					}
				}
			}
		}
	}

	private static void strand(VertexConsumer buffer, PoseStack.Pose pose, Vec3 from, Vec3 to, float wide) {
		Vec3 along = to.subtract(from);
		if (along.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 side = along.cross(from).normalize().scale(wide * 0.5);
		quad(buffer, pose, from.add(side), DARKEST, to.add(side), DARKEST, to.subtract(side), DARKEST, from.subtract(side), DARKEST);
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, int ka, Vec3 b, int kb, Vec3 c, int kc, Vec3 d, int kd) {
		HighSkyClient.quad(buffer, pose, at(a), ka, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, at(b), kb, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, at(c), kc, HighSkyClient.WHITE_U,
			HighSkyClient.WHITE_V, at(d), kd, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
	}

	private static float[] at(Vec3 p) {
		return new float[] {(float) p.x, (float) p.y, (float) p.z};
	}
}
