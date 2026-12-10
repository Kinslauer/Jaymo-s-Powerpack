package com.jaymospowers.client.power.nanite.voxel;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.power.nanite.form.SlipRules;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Streaming through bars, a fence or the holes in a door, as it looks: the cubes in and right next to the bars shrink
 * down small, so the body pinches through the gaps and fills out again on the other side. (Leaves hide you as you go
 * through them, so there's nothing to show there.)
 */
public final class SlipView {
	/** The body being drawn right now, if it's streaming through something (set around a draw), or null. */
	static @Nullable SlipView active;

	/** How small a cube gets right inside the bars, and how far from them it starts to shrink (blocks). */
	private static final float SMALLEST = 0.3F;
	private static final float REACH = 0.2F;

	/** The bars' boxes, relative to the camera: min x, y, z, max x, y, z, one after another. */
	private final float[] boxes;

	private SlipView(final float[] boxes) {
		this.boxes = boxes;
	}

	/**
	 * The parts of the bars, fences and doors right around this player, in the world (min x, y, z, max x, y, z, one after
	 * another), or null if there are none (or this player can't stream through them).
	 */
	public static double @Nullable [] around(final Player player) {
		if (!SlipRules.canSlip(player)) {
			return null;
		}
		final AABB area = player.getBoundingBox().inflate(REACH + 0.05);
		DoubleArrayList found = null;
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = Mth.floor(area.minX); x <= Mth.floor(area.maxX); x++) {
			for (int y = Mth.floor(area.minY); y <= Mth.floor(area.maxY); y++) {
				for (int z = Mth.floor(area.minZ); z <= Mth.floor(area.maxZ); z++) {
					pos.set(x, y, z);
					final BlockState state = player.level().getBlockState(pos);
					if (!state.is(SlipRules.THROUGH) || state.is(SlipRules.SOFT)) {
						continue;
					}
					final VoxelShape shape = state.getCollisionShape(player.level(), pos);
					for (AABB part : shape.toAabbs()) {
						final AABB box = part.move(pos);
						if (box.intersects(area)) {
							if (found == null) {
								found = new DoubleArrayList();
							}
							found.add(box.minX);
							found.add(box.minY);
							found.add(box.minZ);
							found.add(box.maxX);
							found.add(box.maxY);
							found.add(box.maxZ);
						}
					}
				}
			}
		}
		return found != null ? found.toDoubleArray() : null;
	}

	/** For one drawing of a body: the bars it's going through, if any (none in a menu's picture of you). */
	static @Nullable SlipView of(final Object state, final PoseStack.Pose pose) {
		if (!(state instanceof FabricRenderState data)) {
			return null;
		}
		final double[] world = data.getData(CloudRegistry.SLIP);
		if (world == null || world.length == 0 || pose.pose().getScale(new org.joml.Vector3f()).y > 2.0F) {
			return null;
		}
		final Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		final float[] boxes = new float[world.length];
		for (int i = 0; i < world.length; i++) {
			boxes[i] = (float) (world[i] - (i % 3 == 0 ? eye.x : i % 3 == 1 ? eye.y : eye.z));
		}
		return new SlipView(boxes);
	}

	/** How big to draw a cube whose middle is here (relative to the camera): 1 away from the bars, small right in them. */
	float squeeze(final float x, final float y, final float z) {
		float size = 1.0F;
		for (int b = 0; b + 5 < this.boxes.length; b += 6) {
			final float dx = Math.max(Math.max(this.boxes[b] - x, x - this.boxes[b + 3]), 0.0F);
			final float dy = Math.max(Math.max(this.boxes[b + 1] - y, y - this.boxes[b + 4]), 0.0F);
			final float dz = Math.max(Math.max(this.boxes[b + 2] - z, z - this.boxes[b + 5]), 0.0F);
			final float distance = dx * dx + dy * dy + dz * dz;
			if (distance < REACH * REACH) {
				final float t = (float) Math.sqrt(distance) / REACH;
				size = Math.min(size, SMALLEST + (1.0F - SMALLEST) * t * t * (3.0F - 2.0F * t));
			}
		}
		return size;
	}
}
