package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.astronomy.SunMoon;
import com.jaymoskingdoms.client.DarkNights;
import com.jaymoskingdoms.disasters.Storm;
import com.jaymoskingdoms.disasters.Storms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Rain seen falling under a far storm (Andy's pick from BetterWeather Renewed's distant rain, our own code). Now that rain
 * only falls under the storm cells ({@code Storms#frontsOnly}), a cell off on the horizon is a dark cloud with rain hanging
 * under it: grey veils of the game's own rain, falling from the cloud's base to the ground, thickest at its heart and thin at
 * its rim. They show from {@link #NEAR} blocks off (closer than that the real rain is round you) out to the clouds' view, and
 * fade with the cell's strength and with night. Not drawn in a shader pack's world (its own sky is in charge); Low-end mode
 * draws half as many.
 */
public final class RainVeils {
	/** Veils show for cells whose rim is this far off at least, fully from this far, and out to the clouds' view. */
	static final double NEAR = 40.0, FULL = 110.0;
	/** Veils a cell (more for bigger ones), their width against the cell's radius, and how far down they reach below sea level. */
	static final int VEILS = 7;
	static final float WIDTH = 0.55F, SINK = 4.0F;
	/** How opaque a veil is at most, its grey, and how fast the rain falls in it (texture lengths a tick). */
	static final float ALPHA = 0.42F, GREY = 0.62F, FALL = 0.035F;
	/** How many blocks one repeat of the rain texture spans across and down. */
	static final float TILE_ACROSS = 24.0F, TILE_DOWN = 64.0F;
	private static final Identifier RAIN = Identifier.withDefaultNamespace("textures/environment/rain.png");
	private static final int FULL_BRIGHT = 15728880;

	private static int clock;
	private static boolean shaders;

	private RainVeils() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (clock++ % CloudDecks.SHADER_CHECK == 0) {
				shaders = DarkNights.shaderPackOn();
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(RainVeils::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || shaders || level.dimension() != Level.OVERWORLD || Storms.CLIENT.isEmpty()) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float time = (level.getGameTime() + partial) * FALL;
		float day = Mth.clamp(((float)SunMoon.sun(level, camera).y + 0.12F) / 0.35F, 0.0F, 1.0F);
		float light = Mth.lerp(day, 0.18F, 1.0F);
		float bottom = level.getSeaLevel() - SINK;
		PoseStack poseStack = context.poseStack();
		boolean low = CloudDecks.lowEnd();
		for (Storm s : Storms.CLIENT) {
			double dx = s.x - camera.x, dz = s.z - camera.z;
			double dist = Math.sqrt(dx * dx + dz * dz), rim = dist - s.radius;
			if (rim < NEAR || rim > StormsClient.CLOUD_VIEW) {
				continue;
			}
			float strength = s.strength();
			if (strength <= 0.05F) {
				continue;
			}
			// in from NEAR to FULL, out toward the edge of the clouds' view
			float fade = (float)Mth.clamp((rim - NEAR) / (FULL - NEAR), 0.0, 1.0)
				* (float)Mth.clamp((StormsClient.CLOUD_VIEW - rim) / 120.0, 0.0, 1.0) * strength;
			float heavy = s.kind == Storm.RAIN ? 0.75F : 1.0F;
			float top = StormsClient.CLOUD_Y - (s.kind == Storm.SUPERCELL ? 12.0F : 0.0F);
			float grey = GREY * light * (s.kind == Storm.RAIN ? 1.0F : 0.82F);
			// the veils stand across the cell as seen from here, turned to face the camera
			float sideX = (float)(-dz / dist), sideZ = (float)(dx / dist);
			int veils = (VEILS + Math.round(s.radius / 60.0F)) / (low ? 2 : 1);
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RAIN), (pose, buffer) -> {
				for (int i = 0; i < veils; i++) {
					// spread across the cell's width (a steady scatter, so the veils don't jump), the heart thickest
					float across = (i + 0.5F) / veils * 2.0F - 1.0F;
					float jitter = hash(s.id, i) * 2.0F - 1.0F;
					float off = across * s.radius * 0.8F, depth = jitter * s.radius * 0.35F;
					float heart = 1.0F - Math.abs(across) * 0.7F;
					float half = s.radius * WIDTH * 0.5F * (0.8F + 0.4F * hash(s.id, i + 31));
					float cx = (float)(s.x - camera.x) + sideX * off + (float)(dx / dist) * depth;
					float cz = (float)(s.z - camera.z) + sideZ * off + (float)(dz / dist) * depth;
					float y0 = bottom - (float)camera.y, y1 = top - (float)camera.y;
					float alpha = ALPHA * fade * heavy * heart;
					if (alpha <= 0.01F) {
						continue;
					}
					int colour = ARGB.colorFromFloat(alpha, grey, grey, grey * 1.04F);
					int clear = ARGB.colorFromFloat(alpha * 0.55F, grey, grey, grey * 1.04F);
					float u = half * 2.0F / TILE_ACROSS, v = (y1 - y0) / TILE_DOWN, scroll = time + hash(s.id, i + 7);
					float ax = cx - sideX * half, az = cz - sideZ * half, bx = cx + sideX * half, bz = cz + sideZ * half;
					// thick under the cloud, thinning to the ground
					vertex(buffer, pose, ax, y1, az, 0.0F, -scroll, colour);
					vertex(buffer, pose, ax, y0, az, 0.0F, v - scroll, clear);
					vertex(buffer, pose, bx, y0, bz, u, v - scroll, clear);
					vertex(buffer, pose, bx, y1, bz, u, -scroll, colour);
				}
			});
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int colour) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** A steady number from 0 up to 1 for a cell and a veil. */
	private static float hash(int a, int b) {
		int h = a * 374761393 + b * 668265263;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / 16777216.0F;
	}
}
