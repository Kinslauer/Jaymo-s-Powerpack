package com.jaymospowers.client.power.nanite.seed;

import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * A secret hatch (a den's, a keep's panic room's: Kingdoms says which, through {@code SeedServer.curtain}) opening the way
 * the nanite wall parts: the shut hatch's own grains split down the middle and slide apart to either side like a curtain,
 * tucking into the floor beside it; shutting, they flow back in from the sides and close over the hole. Only a look: the
 * hatch itself opens and shuts as any trapdoor does.
 */
final class HatchCurtain {
	private HatchCurtain() {
	}

	/** How long the parting takes (seconds), and how far each half slides past its own side (blocks). */
	private static final float TIME = 0.55F, SLIDE = 0.6F;

	private record Part(BlockPos pos, float[] spot, int[] color, boolean alongX, boolean opening, float start) {
	}

	private static final List<Part> PARTS = new ArrayList<>();

	private static float now(final ClientLevel level, final float partial) {
		return (float) ((level.getGameTime() % 1_000_000L) + partial) / 20.0F;
	}

	/** The hatch at {@code pos} (its shut look: {@code shut}) parting open, or flowing shut. */
	static void part(final BlockPos pos, final BlockState shut, final boolean opening) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || shut.isAir()) {
			return;
		}
		final Grains.Set grains = Grains.of(shut, pos);
		// (the halves slide along the hinge's line: sideways, as curtains do, not out over the swing)
		final Direction facing = shut.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? shut.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
		PARTS.removeIf(p -> p.pos.equals(pos));
		PARTS.add(new Part(pos.immutable(), grains.spots(), grains.colors(), facing.getAxis() == Direction.Axis.Z, opening,
			now(level, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false))));
	}

	static void clear() {
		PARTS.clear();
	}

	static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null || PARTS.isEmpty()) {
			return;
		}
		final float t = now(level, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		PARTS.removeIf(p -> t - p.start > TIME || t < p.start - 1.0F);
		if (PARTS.isEmpty()) {
			return;
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final PoseStack poseStack = context.poseStack();
		final List<Part> drawn = new ArrayList<>(PARTS);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = new CubeBatch(pose);
			for (Part part : drawn) {
				final float k = Mth.clamp((t - part.start) / TIME, 0.0F, 1.0F);
				// how far apart now: eased out when opening, eased in when shutting
				final float apart = part.opening ? 1.0F - (1.0F - k) * (1.0F - k) : 1.0F - k * k;
				final int light = MassSwarms.brightestAround(level, part.pos);
				final float bx = (float) (part.pos.getX() - eye.x);
				final float by = (float) (part.pos.getY() - eye.y);
				final float bz = (float) (part.pos.getZ() - eye.z);
				final float half = 0.5F / 16.0F;
				for (int g = 0; g < part.color.length; g++) {
					final int o = g * 3;
					final float across = part.alongX ? part.spot[o] : part.spot[o + 2];
					final float side = across < 0.5F ? -1.0F : 1.0F;
					// (the halves slide out past the frame and sink a little, shrinking as they tuck under the floor beside)
					final float out = side * apart * SLIDE;
					final float sink = apart * apart * 0.08F;
					final float size = half * (1.0F - 0.55F * apart);
					final float x = part.spot[o] + (part.alongX ? out : 0.0F);
					final float y = part.spot[o + 1] - sink;
					final float z = part.spot[o + 2] + (part.alongX ? 0.0F : out);
					batch.cubeToward(buffer, bx + x, by + y, bz + z, size, part.color[g], light, OverlayTexture.NO_OVERLAY, true);
				}
			}
		});
	}
}
