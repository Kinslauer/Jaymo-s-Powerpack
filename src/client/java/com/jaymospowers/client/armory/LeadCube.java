package com.jaymospowers.client.armory;

import com.jaymospowers.armory.LeadShot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** An old gun's shot as it's drawn: a small block of dull lead, lit as the world is ({@link LeadShotRenderer}, {@link LeadLayer}). */
final class LeadCube {
	static final RenderType TYPE = RenderTypes.entityCutout(Identifier.fromNamespaceAndPath("jaymosnanites", "textures/misc/white.png"));
	/** Lead (ARGB). */
	static final int LEAD = 0xFF70747C;

	private LeadCube() {
	}

	/** Half how wide {@code kind} is (blocks). */
	static float half(LeadShot.Kind kind) {
		return switch (kind) {
			case PELLET -> 0.028F;
			case PISTOL -> 0.038F;
			case BALL -> 0.047F;
		};
	}

	/** A box about ({@code x}, {@code y}, {@code z}), {@code hx} by {@code hy} by {@code hz} each way from there. */
	static void box(VertexConsumer to, PoseStack.Pose pose, float x, float y, float z, float hx, float hy, float hz, int color, int light) {
		float x0 = x - hx, x1 = x + hx, y0 = y - hy, y1 = y + hy, z0 = z - hz, z1 = z + hz;
		quad(to, pose, color, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
		quad(to, pose, color, light, 0, 0, 1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1);
		quad(to, pose, color, light, -1, 0, 0, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0);
		quad(to, pose, color, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
		quad(to, pose, color, light, 0, -1, 0, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
		quad(to, pose, color, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
	}

	private static void quad(VertexConsumer to, PoseStack.Pose pose, int color, int light, float nx, float ny, float nz, float... at) {
		for (int i = 0; i < 4; i++) {
			to.addVertex(pose, at[i * 3], at[i * 3 + 1], at[i * 3 + 2]).setColor(color).setUv(i == 0 || i == 1 ? 0.0F : 1.0F, i == 0 || i == 3 ? 0.0F : 1.0F)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
		}
	}
}
