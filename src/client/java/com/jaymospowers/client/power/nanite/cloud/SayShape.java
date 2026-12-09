package com.jaymospowers.client.power.nanite.cloud;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import com.jaymospowers.power.nanite.form.BodyText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Body text ({@code /nano say}, {@code /nano emote}): the whole body flows up into giant pixel letters (or a
 * picture) floating above you, turned to face whoever is looking. Each letter pixel is a little square of
 * cubes. The cubes keep their own colors, high on the body to high in the letters, so the letters come out
 * striped in your colors (hair along the top, shoes along the bottom); pictures take on their own colors
 * (the face takes yours, read off your skin). A shine runs across it now and then, and it sways a little.
 *
 * In your own first-person view it stands in front of you instead, where you were looking when you said it.
 */
final class SayShape implements LiveShape {
	private static final float PX = 1.0F / 16.0F;
	/** How high the bottom of the letters floats above your feet (your name tag sits just under them). */
	private static final float BOTTOM = 2.55F;
	/** Biggest letter pixel, in cubes across (short words get big letters, long ones smaller). */
	private static final int MOST_PER_PIXEL = 4;
	/** First person: how far in front of your eyes it stands (blocks), at the least. */
	private static final float AHEAD = 2.4F;

	private final int n;
	final String text;
	/** Each cube's place in the picture (blocks from its middle: across to the right, up, and back from the front). */
	private final float[] across;
	private final float[] up;
	private final float[] back;
	private final boolean[] shown;
	private final float[] phase;
	/** Colors for the cubes that take one (6 sides per cube; a picture, or a heart in text), or null if none do. */
	final int @Nullable [] colors;
	final boolean @Nullable [] colored;
	final float width;
	final float height;
	/** Which way you were looking when you said it (radians), for your own first-person view. */
	private final float yaw;

	private SayShape(final int n, final String text, final boolean pictureColors, final float width, final float height, final float yaw) {
		this.n = n;
		this.text = text;
		this.across = new float[n];
		this.up = new float[n];
		this.back = new float[n];
		this.shown = new boolean[n];
		this.phase = new float[n];
		this.colors = pictureColors ? new int[n * 6] : null;
		this.colored = pictureColors ? new boolean[n] : null;
		this.width = width;
		this.height = height;
		this.yaw = yaw;
	}

	static SayShape of(final int n, final float[] pos, final float[] phase, final byte[] priority, final PlayerFrame frame) {
		final String text = frame.nano.text();
		Identifier skin = null;
		for (Layer layer : frame.layers) {
			if (layer.model instanceof PlayerModel) {
				skin = layer.texture;
			}
		}
		BodyFont.Picture picture = BodyText.picture(text) ? BodyFont.picture(text.substring(1), skin) : null;
		if (picture == null) {
			picture = BodyFont.text(text.isEmpty() ? "?" : text);
		}
		boolean pictureColors = false;
		for (int color : picture.colors()) {
			pictureColors |= color != 0;
		}

		// the cubes that show, highest on the body first
		final List<Integer> cubes = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			if (priority[i] > 0) {
				cubes.add(i);
			}
		}
		cubes.sort(Comparator.<Integer>comparingDouble(i -> -pos[i * 3 + 1]).thenComparingDouble(i -> pos[i * 3]));
		final int count = picture.count();
		final int perPixel = Mth.clamp((int) Math.sqrt(cubes.size() / (double) Math.max(1, count)), 1, MOST_PER_PIXEL);
		// a second layer behind the first when there are enough cubes (the letters get some thickness)
		final int layers = cubes.size() >= count * perPixel * perPixel * 2 ? 2 : 1;
		final float width = picture.width() * perPixel * PX;
		final float height = picture.height() * perPixel * PX;

		final Minecraft minecraft = Minecraft.getInstance();
		final float yaw = (minecraft.player != null && frame.entityId == minecraft.player.getId() ? minecraft.player.getYRot() : frame.bodyYaw)
			* Mth.DEG_TO_RAD;
		final SayShape shape = new SayShape(n, text, pictureColors, width, height, yaw);
		System.arraycopy(phase, 0, shape.phase, 0, n);

		// every spot: each picture pixel is a little square of cubes; top rows first, so they get the cubes from high on the body
		final List<float[]> spots = new ArrayList<>();
		for (int p = 0; p < count; p++) {
			for (int a = 0; a < perPixel; a++) {
				for (int b = 0; b < perPixel; b++) {
					for (int layer = 0; layer < layers; layer++) {
						final float x = (picture.xs()[p] * perPixel + a + 0.5F) * PX - width * 0.5F;
						final float y = height * 0.5F - (picture.ys()[p] * perPixel + b + 0.5F) * PX;
						spots.add(new float[] {x, y, layer * PX, p});
					}
				}
			}
		}
		spots.sort(Comparator.<float[]>comparingDouble(s -> -s[1]).thenComparingDouble(s -> s[0]).thenComparingDouble(s -> s[2]));
		for (int k = 0; k < cubes.size(); k++) {
			final int i = cubes.get(k);
			if (k >= spots.size()) {
				break; // more cubes than the picture needs: they tuck away inside it
			}
			final float[] spot = spots.get(k);
			shape.across[i] = spot[0];
			shape.up[i] = spot[1];
			shape.back[i] = spot[2];
			shape.shown[i] = true;
			final int color = picture.colors()[(int) spot[3]];
			if (shape.colors != null && color != 0) {
				// this pixel has its own color (a picture, or a heart in text); the rest keep the cube's own
				Arrays.fill(shape.colors, i * 6, i * 6 + 6, color);
				shape.colored[i] = true;
			}
		}
		return shape;
	}

	/** Is this your own body, seen in first person (then it stands in front of you)? */
	private static boolean ownView(final PlayerFrame frame) {
		final Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && frame.entityId == minecraft.player.getId() && minecraft.options.getCameraType().isFirstPerson();
	}

	/** Height of the picture's middle above the feet (for the light that sweeps over it as it forms). */
	float middleY(final PlayerFrame frame) {
		return ownView(frame) ? 1.62F + 0.15F : BOTTOM + this.height * 0.5F;
	}

	@Override
	public void place(final PlayerFrame frame, final float time, final float half, final float[] targetPos, final float[] targetRot, final float[] targetSize) {
		final boolean own = ownView(frame);
		final float forwardX = -Mth.sin(this.yaw);
		final float forwardZ = Mth.cos(this.yaw);
		final float midX;
		final float midZ;
		final float midY = this.middleY(frame);
		float faceX;
		float faceZ;
		if (own) {
			// in front of you, facing back at you
			final float ahead = Math.max(AHEAD, this.width * 0.75F);
			midX = forwardX * ahead;
			midZ = forwardZ * ahead;
			faceX = -forwardX;
			faceZ = -forwardZ;
		} else {
			// over your head, turned toward whoever is looking
			midX = 0.0F;
			midZ = 0.0F;
			final Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
			faceX = (float) (camera.x - frame.worldX);
			faceZ = (float) (camera.z - frame.worldZ);
			final float length = (float) Math.sqrt(faceX * faceX + faceZ * faceZ);
			if (length < 0.05F) {
				faceX = forwardX;
				faceZ = forwardZ;
			} else {
				faceX /= length;
				faceZ /= length;
			}
		}
		// right (as the viewer sees it) = up x facing
		final Vector3f right = new Vector3f(faceZ, 0.0F, -faceX);
		final Vector3f upAxis = new Vector3f(0.0F, 1.0F, 0.0F);
		final Vector3f facing = new Vector3f(faceX, 0.0F, faceZ);
		final Quaternionf turn = new Matrix3f(right, upAxis, facing).getNormalizedRotation(new Quaternionf());
		for (int i = 0; i < this.n; i++) {
			final int p = i * 3;
			float x = midX;
			float y = midY;
			float z = midZ;
			float size = 0.0F;
			if (this.shown[i]) {
				// a slow sway along it, like a banner
				final float sway = 0.03F * Mth.sin(time * 2.4F + this.across[i] * 2.0F);
				x += right.x * this.across[i] - facing.x * this.back[i];
				y += this.up[i] + sway;
				z += right.z * this.across[i] - facing.z * this.back[i];
				size = half;
			}
			targetPos[p] = x;
			targetPos[p + 1] = y;
			targetPos[p + 2] = z;
			targetRot[i * 4] = turn.x;
			targetRot[i * 4 + 1] = turn.y;
			targetRot[i * 4 + 2] = turn.z;
			targetRot[i * 4 + 3] = turn.w;
			targetSize[p] = size;
			targetSize[p + 1] = size;
			targetSize[p + 2] = size;
		}
	}

	/** A shine runs across from left to right every couple of seconds. */
	@Override
	public float glow(final int i, final float time) {
		if (!this.shown[i]) {
			return 0.0F;
		}
		final float period = 2.2F;
		final float sweep = -this.width * 0.5F - 0.5F + (time % period) / period * (this.width + 1.0F);
		return Math.max(0.0F, 1.0F - Math.abs(this.across[i] - sweep) / 0.3F) * 0.6F;
	}
}
