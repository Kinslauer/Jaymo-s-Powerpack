package com.jaymospowers.client.power.nanite.cloud;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The shield wall: the body spread flat into a panel of cubes standing in the blocks in front of you,
 * like a picture of you pressed flat (head at the top, feet at the bottom). It breathes (slow waves cross it,
 * its edges flutter, every nanite shivers), and where an arrow hits, the nanites give way in a dent that springs
 * back as a ring runs out across it, the cubes there flashing with the nanite light.
 *
 * The wall goes where the world put its blocks (it looks for them around your feet), and only fills the
 * spaces that really got one.
 */
final class WallShape implements LiveShape {
	private static final float GOLDEN = 2.3999632F;
	/** How long a hit's ring takes to fade (seconds), and how fast it spreads (blocks a second). */
	private static final float RING_TIME = 0.7F;
	private static final float RING_SPEED = 3.2F;

	private final int n;
	private final boolean[] hidden;
	/** Each visible cube's place in the wall's grid: across (0 left .. 1 right) and up (0 bottom .. 1 top). */
	private final float[] across;
	private final float[] up;
	private final float[] phase;

	/** The wall, once found: which way it faces, its corner and size in blocks. */
	private Direction facing;
	private BlockPos corner;
	private int wide;
	private int tall;
	private boolean[] filled;
	private boolean found;
	private int lookTries;

	/** Arrow hits: where on the wall (across, up, in blocks from its corner) and when. */
	private final List<float[]> hits = new ArrayList<>();
	private final Set<Integer> arrowsSeen = new HashSet<>();

	private WallShape(final int n) {
		this.n = n;
		this.hidden = new boolean[n];
		this.across = new float[n];
		this.up = new float[n];
		this.phase = new float[n];
	}

	static WallShape of(final int n, final float[] pos, final float[] phase, final byte[] priority, final float bodyYaw) {
		final WallShape shape = new WallShape(n);
		final float yaw = bodyYaw * Mth.DEG_TO_RAD;
		final float rightX = -Mth.cos(yaw);
		final float rightZ = -Mth.sin(yaw);
		int m = 0;
		for (int i = 0; i < n; i++) {
			shape.phase[i] = phase[i];
			shape.hidden[i] = priority[i] <= 0;
			if (!shape.hidden[i]) {
				m++;
			}
		}
		if (m == 0) {
			return shape;
		}
		// the grid, in rows from the top; then match cubes to it: high on the body = high on the wall,
		// and within each row, the body's left to right
		final int[] cubes = new int[m];
		int k = 0;
		for (int i = 0; i < n; i++) {
			if (!shape.hidden[i]) {
				cubes[k++] = i;
			}
		}
		final Integer[] order = new Integer[m];
		for (int j = 0; j < m; j++) {
			order[j] = cubes[j];
		}
		Arrays.sort(order, (a, b) -> Float.compare(pos[b * 3 + 1], pos[a * 3 + 1]));
		// a 3:2 grid with about one spot per cube
		final int columns = Math.max(1, Math.round((float) Math.sqrt(m * 1.5)));
		final int rows = Math.max(1, (m + columns - 1) / columns);
		for (int row = 0; row < rows; row++) {
			final int from = row * columns;
			final int to = Math.min(m, from + columns);
			if (from >= to) {
				break;
			}
			Arrays.sort(order, from, to, (a, b) -> Float.compare(
				pos[a * 3] * rightX + pos[a * 3 + 2] * rightZ, pos[b * 3] * rightX + pos[b * 3 + 2] * rightZ));
			final int count = to - from;
			for (int c = 0; c < count; c++) {
				final int i = order[from + c];
				shape.across[i] = (c + 0.5F) / count;
				shape.up[i] = 1.0F - (row + 0.5F) / rows;
			}
		}
		return shape;
	}

	/** Finds the wall's blocks around the player's feet (they may arrive a moment after the change itself). */
	private void find(final PlayerFrame frame) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || this.found || this.lookTries++ > 200) {
			return;
		}
		final BlockPos feet = BlockPos.containing(frame.worldX, frame.worldY + 0.01, frame.worldZ);
		// the way with the most wall blocks in front (a side can touch a corner of the wall, too)
		int best = 0;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			final BlockPos front = feet.relative(dir);
			final Direction side = dir.getClockWise();
			final boolean[] cells = new boolean[6];
			int any = 0;
			for (int y = 0; y < 2; y++) {
				for (int x = -1; x <= 1; x++) {
					if (level.getBlockState(front.relative(side, x).above(y)).is(NanoBlocks.NANITE)) {
						cells[y * 3 + x + 1] = true;
						any++;
					}
				}
			}
			if (any > best) {
				best = any;
				this.facing = dir;
				this.corner = front.relative(side, -1);
				this.wide = 3;
				this.tall = 2;
				this.filled = cells;
			}
		}
		this.found = best > 0;
	}

	@Override
	public void place(final PlayerFrame frame, final float time, final float half,
		final float[] targetPos, final float[] targetRot, final float[] targetSize) {
		this.find(frame);
		if (!this.found) {
			// not there yet: hold the cubes in a loose cloud where the wall will be
			for (int i = 0; i < this.n; i++) {
				final int p = i * 3;
				targetPos[p] = 0.0F;
				targetPos[p + 1] = 1.0F;
				targetPos[p + 2] = 0.0F;
				targetRot[i * 4 + 3] = 1.0F;
				targetSize[p] = this.hidden[i] ? 0.0F : half;
				targetSize[p + 1] = targetSize[p];
				targetSize[p + 2] = targetSize[p];
			}
			return;
		}
		final Direction side = this.facing.getClockWise();
		final Vector3f across = new Vector3f(side.getStepX(), 0.0F, side.getStepZ());
		final Vector3f normal = new Vector3f(this.facing.getStepX(), 0.0F, this.facing.getStepZ());
		final Vector3f upward = new Vector3f(0.0F, 1.0F, 0.0F);
		final Quaternionf turn = new Matrix3f(across, upward, normal).getNormalizedRotation(new Quaternionf());
		this.watchArrows(time, across, normal);
		this.hits.removeIf(hit -> time - hit[2] > RING_TIME);

		// the middle plane of the wall's blocks, relative to the feet
		final double baseX = this.corner.getX() + 0.5 - across.x * 0.5 - frame.worldX;
		final double baseY = this.corner.getY() - frame.worldY;
		final double baseZ = this.corner.getZ() + 0.5 - across.z * 0.5 - frame.worldZ;
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			targetRot[i * 4] = turn.x;
			targetRot[i * 4 + 1] = turn.y;
			targetRot[i * 4 + 2] = turn.z;
			targetRot[i * 4 + 3] = turn.w;
			float a = this.across[i] * this.wide;
			float u = this.up[i] * this.tall;
			// a space that didn't get a block: its cubes squeeze over into the nearest one that did
			final int cell = Math.min(this.tall - 1, (int) u) * 3 + Math.min(this.wide - 1, (int) a);
			if (!this.filled[cell]) {
				final int near = this.nearestFilled(cell);
				a = (near % 3) + (a - (int) a);
				u = (near / 3) + (u - (int) u);
			}
			// the panel breathes: two slow waves cross it, its edges flutter more than its middle, and every nanite
			// shivers on its own (a skin of nanites holding its shape, not a printed sheet)
			final float edge = 1.0F - Math.min(1.0F, Math.min(Math.min(a, this.wide - a), Math.min(u, this.tall - u)) / 0.6F);
			final float phase = ((i * 0x9E3779B1) >>> 8 & 0xFFFF) / 65536.0F * Mth.TWO_PI;
			float push = (0.018F * Mth.sin(time * 1.7F + a * 2.2F + u * 1.3F) + 0.012F * Mth.sin(time * 2.9F - a * 1.4F + u * 2.7F))
				* (1.0F + 1.5F * edge) + 0.006F * Mth.sin(time * 5.3F + phase);
			a += edge * 0.022F * Mth.sin(time * 3.7F + u * 4.0F + phase * 0.3F);
			u += edge * 0.022F * Mth.sin(time * 3.1F + a * 4.0F + phase * 0.3F);
			float flash = 0.0F;
			for (float[] hit : this.hits) {
				final float age = time - hit[2];
				final float dx = a - hit[0];
				final float dy = u - hit[1];
				final float from = (float) Math.sqrt(dx * dx + dy * dy);
				// where it struck, the nanites give way (a dent) and spring back
				if (from < 0.45F && age < 0.35F) {
					push -= 0.13F * (1.0F - from / 0.45F) * (1.0F - age / 0.35F);
				}
				final float wave = from - age * RING_SPEED;
				if (Math.abs(wave) < 0.35F) {
					final float strength = (1.0F - age / RING_TIME) * (1.0F - Math.abs(wave) / 0.35F);
					push += 0.06F * strength;
					flash = Math.max(flash, strength);
				}
			}
			targetPos[p] = (float) (baseX + across.x * a + normal.x * push);
			targetPos[p + 1] = (float) (baseY + u + frame.crouchDrop);
			targetPos[p + 2] = (float) (baseZ + across.z * a + normal.z * push);
			final float size = this.hidden[i] ? 0.0F : half * (1.0F + 0.25F * flash);
			targetSize[p] = size;
			targetSize[p + 1] = size;
			targetSize[p + 2] = size;
			if (this.hidden[i]) {
				targetPos[p + 1] = (float) (baseY + 1.0 + frame.crouchDrop);
			}
		}
	}

	private int nearestFilled(final int cell) {
		int best = cell;
		int bestDistance = Integer.MAX_VALUE;
		for (int c = 0; c < this.filled.length; c++) {
			if (this.filled[c]) {
				final int d = Math.abs(c % 3 - cell % 3) + Math.abs(c / 3 - cell / 3);
				if (d < bestDistance) {
					bestDistance = d;
					best = c;
				}
			}
		}
		return best;
	}

	/** Arrows that just stuck in the wall start a ring there (and a sound, for whoever's close). */
	private void watchArrows(final float time, final Vector3f across, final Vector3f normal) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		final AABB box = new AABB(this.corner).expandTowards(across.x * (this.wide - 1), this.tall - 1, across.z * (this.wide - 1)).inflate(0.6);
		for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, box)) {
			// stuck: it stopped moving (and it's one we haven't counted yet)
			final double moved = Math.abs(arrow.getX() - arrow.xo) + Math.abs(arrow.getY() - arrow.yo) + Math.abs(arrow.getZ() - arrow.zo);
			if (moved > 0.02 || arrow.tickCount < 2 || this.arrowsSeen.contains(arrow.getId())) {
				continue;
			}
			this.arrowsSeen.add(arrow.getId());
			final double a = (arrow.getX() - (this.corner.getX() + 0.5 - across.x * 0.5)) * across.x
				+ (arrow.getZ() - (this.corner.getZ() + 0.5 - across.z * 0.5)) * across.z;
			final double u = arrow.getY() - this.corner.getY();
			this.hits.add(new float[] {(float) a, (float) u, time});
			level.playLocalSound(arrow.getX(), arrow.getY(), arrow.getZ(), NanoSounds.WALL_HIT, SoundSource.PLAYERS, 0.7F,
				0.9F + (float) Math.random() * 0.2F, false);
		}
	}

	/** Cubes near a fresh hit glow with the nanite light; the rest shimmer now and then. */
	@Override
	public float glow(final int i, final float time) {
		if (this.hidden[i] || !this.found) {
			return 0.0F;
		}
		final float a = this.across[i] * this.wide;
		final float u = this.up[i] * this.tall;
		float glow = Math.max(0.0F, Mth.sin(time * 1.3F + a * 1.7F - u * 2.3F + this.phase[i] * 0.2F) - 0.9F) * 1.5F;
		for (float[] hit : this.hits) {
			final float age = time - hit[2];
			final float dx = a - hit[0];
			final float dy = u - hit[1];
			final float wave = (float) Math.sqrt(dx * dx + dy * dy) - age * RING_SPEED;
			if (Math.abs(wave) < 0.35F) {
				glow = Math.max(glow, 0.7F * (1.0F - age / RING_TIME) * (1.0F - Math.abs(wave) / 0.35F));
			}
		}
		return glow;
	}
}
