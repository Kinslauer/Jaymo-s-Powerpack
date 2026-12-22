package com.jaymospowers.client.power.nanite.cloud;

import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/**
 * The building platform: your legs and lower body spread out into a 3 by 3 pad of cubes under your feet, a
 * lattice of nanites that shimmers; a few of them run down from your hips into it, so you stand on yourself. From the
 * waist up you're still you (holding still, turning with you).
 *
 * Nothing is added. The pad goes where the world put its blocks (it looks for them under your feet).
 */
final class PlatformShape implements LiveShape {
	private static final float HIPS = 0.75F;
	/** Of the legs' cubes, the share that runs down from the hips into the pad (the rest make the pad). */
	private static final float STEM_SHARE = 0.22F;
	private static final byte HIDDEN = 0;
	private static final byte UPPER = 1;
	private static final byte STEM = 2;
	private static final byte PAD = 3;

	private final int n;
	private final byte[] role;
	/** Upper body: where each cube sits on you (left, up, forward); stem and pad: its place in its part (0 to 1). */
	private final float[] left;
	private final float[] up;
	private final float[] forward;
	private final float[] order;
	private int padCount;

	/** The pad, once found: its cells (block x, z) and their height. */
	private final List<int[]> cells = new ArrayList<>();
	private int padY;
	private boolean found;
	private int checks;

	private PlatformShape(final int n) {
		this.n = n;
		this.role = new byte[n];
		this.left = new float[n];
		this.up = new float[n];
		this.forward = new float[n];
		this.order = new float[n];
	}

	static PlatformShape of(final int n, final float[] pos, final float[] phase, final byte[] priority, final PlayerFrame frame) {
		final PlatformShape shape = new PlatformShape(n);
		final float yaw = frame.bodyYaw * Mth.DEG_TO_RAD;
		final float leftX = Mth.cos(yaw);
		final float leftZ = Mth.sin(yaw);
		final float forwardX = -Mth.sin(yaw);
		final float forwardZ = Mth.cos(yaw);
		int legs = 0;
		for (int i = 0; i < n; i++) {
			if (priority[i] <= 0) {
				shape.role[i] = HIDDEN;
				continue;
			}
			final float x = pos[i * 3];
			final float y = pos[i * 3 + 1];
			final float z = pos[i * 3 + 2];
			shape.left[i] = x * leftX + z * leftZ;
			shape.forward[i] = x * forwardX + z * forwardZ;
			shape.up[i] = y;
			shape.role[i] = y >= HIPS ? UPPER : PAD;
			if (shape.role[i] == PAD) {
				legs++;
			}
		}
		// the legs' highest cubes run down as the stem (high on the leg, high on the stem); the rest spread out as the pad
		final int stem = (int) (legs * STEM_SHARE);
		final Integer[] legOrder = new Integer[legs];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (shape.role[i] == PAD) {
				legOrder[k++] = i;
			}
		}
		java.util.Arrays.sort(legOrder, (a, b) -> Float.compare(pos[b * 3 + 1], pos[a * 3 + 1]));
		for (int j = 0; j < legs; j++) {
			final int i = legOrder[j];
			if (j < stem) {
				shape.role[i] = STEM;
				shape.order[i] = stem <= 1 ? 0.0F : (float) j / (stem - 1);
			} else {
				shape.order[i] = (float) (j - stem);
			}
		}
		shape.padCount = Math.max(1, legs - stem);
		return shape;
	}

	private void find(final PlayerFrame frame) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		if (this.found && this.checks++ % 5 != 0) {
			return;
		}
		// the pad's top is at your feet: its blocks are the ones under them
		final BlockPos under = BlockPos.containing(frame.worldX, frame.worldY - 0.5, frame.worldZ);
		this.cells.clear();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				if (level.getBlockState(under.offset(dx, 0, dz)).is(NanoBlocks.NANITE)) {
					this.cells.add(new int[] {under.getX() + dx, under.getZ() + dz});
				}
			}
		}
		this.padY = under.getY();
		this.found = !this.cells.isEmpty();
	}

	@Override
	public void place(final PlayerFrame frame, final float time, final float half, final float[] targetPos, final float[] targetRot,
		final float[] targetSize) {
		this.find(frame);
		final float yaw = frame.bodyYaw * Mth.DEG_TO_RAD;
		final float leftX = Mth.cos(yaw);
		final float leftZ = Mth.sin(yaw);
		final float forwardX = -Mth.sin(yaw);
		final float forwardZ = Mth.cos(yaw);
		final int count = this.cells.size();
		// how many spots each way in a cell, so the pad's cubes cover it as a fine lattice
		final int perCell = Math.max(1, (int) Math.ceil((double) this.padCount / Math.max(1, count)));
		final int grid = Math.max(1, (int) Math.ceil(Math.sqrt(perCell)));
		final float padHalf = Math.max(half, 0.5F / grid * 0.82F);
		final float top = (float) (this.padY + 1.0 - frame.worldY);
		// through your own eyes only the pad and what holds you up on it: your chest would be in the way
		final Minecraft minecraft = Minecraft.getInstance();
		final boolean ownEyes = minecraft.player != null && frame.entityId == minecraft.player.getId() && minecraft.options.getCameraType().isFirstPerson();
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			targetRot[i * 4] = 0.0F;
			targetRot[i * 4 + 1] = 0.0F;
			targetRot[i * 4 + 2] = 0.0F;
			targetRot[i * 4 + 3] = 1.0F;
			float size = half;
			switch (this.role[i]) {
				case UPPER -> {
					targetPos[p] = this.left[i] * leftX + this.forward[i] * forwardX;
					targetPos[p + 1] = this.up[i];
					targetPos[p + 2] = this.left[i] * leftZ + this.forward[i] * forwardZ;
					size = ownEyes ? 0.0F : half;
				}
				case STEM -> {
					// from the hips down into the pad, spreading out as it goes
					final float t = this.order[i];
					final float angle = i * 2.3999632F;
					final float radius = 0.08F + 0.32F * t * t;
					targetPos[p] = Mth.cos(angle) * radius;
					targetPos[p + 1] = Mth.lerp(t, HIPS, top + 0.02F);
					targetPos[p + 2] = Mth.sin(angle) * radius;
				}
				case PAD -> {
					if (!this.found) {
						// not there yet: a loose ring at your feet
						final float angle = this.order[i] * 0.61803F * Mth.TWO_PI;
						targetPos[p] = Mth.cos(angle) * 0.4F;
						targetPos[p + 1] = 0.05F;
						targetPos[p + 2] = Mth.sin(angle) * 0.4F;
						break;
					}
					final int k = (int) this.order[i];
					final int[] cell = this.cells.get(k % count);
					final int spot = (k / count) % (grid * grid);
					final float u = ((spot % grid) + 0.5F) / grid;
					final float v = ((spot / grid) + 0.5F) / grid;
					final float shimmer = 0.012F * Mth.sin(time * 2.3F + cell[0] * 1.7F + cell[1] * 1.3F + u * 6.0F + v * 5.0F);
					targetPos[p] = (float) (cell[0] + u - frame.worldX);
					targetPos[p + 1] = top - padHalf + shimmer;
					targetPos[p + 2] = (float) (cell[1] + v - frame.worldZ);
					size = padHalf;
				}
				default -> size = 0.0F;
			}
			targetSize[p] = size;
			targetSize[p + 1] = this.role[i] == PAD && this.found ? padHalf * 0.55F : size;
			targetSize[p + 2] = size;
		}
	}

	@Override
	public float glow(final int i, final float time) {
		return this.role[i] == PAD && this.found ? 0.12F + 0.08F * Mth.sin(time * 3.0F + i * 0.7F) : 0.0F;
	}
}
