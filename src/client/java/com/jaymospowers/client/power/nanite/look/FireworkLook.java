package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.BodyFont;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.InsideLook;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * A digital firework (a boost on the elytra inside you, see server.ElytraServer): a stream of the player's cubes shoots out
 * behind them, bursts like a drone show into a picture (the banner on a shield inside them, or a star of amethyst), shines a
 * moment, and streams back to them. Everyone's game draws it, from what the world says (where from, where it bursts, when).
 */
public final class FireworkLook {
	private FireworkLook() {
	}

	/** After the burst (ticks): flying out into the picture, shining, and streaming back. */
	private static final int BURST = 5;
	private static final int SHINE = 30;
	private static final int BACK = 15;
	/** The picture's longer side (blocks). */
	private static final float SIZE = 4.5F;
	/** The stream's cubes, and how many more of the picture's the stream carries at most. */
	private static final float STREAM_HALF = 0.06F;
	private static final int FULL_BRIGHT = 15728880;
	private static final Random RANDOM = new Random();

	private static final class Show {
		final int ownerId;
		final Vec3 from;
		final Vec3 at;
		final int burstAt;
		int age;
		/** Each cube's place in the picture (blocks from its middle: right, up), color, and place in the stream (0 at its head). */
		final float[] px;
		final float[] py;
		final int[] color;
		final float[] stream;
		final float[] wobble;
		final float half;
		/** Where its owner was last seen (the stream comes back there if they're gone). */
		Vec3 home;

		Show(final NanoPayloads.Firework fx, final BodyFont.Picture picture) {
			this.ownerId = fx.playerId();
			this.from = fx.from();
			this.at = fx.at();
			this.burstAt = Math.max(1, fx.ticks());
			this.home = fx.from();
			final int n = picture.count();
			this.px = new float[n];
			this.py = new float[n];
			this.color = new int[n];
			this.stream = new float[n];
			this.wobble = new float[n];
			final float pixel = SIZE / Math.max(picture.width(), picture.height());
			this.half = pixel * 0.42F;
			for (int i = 0; i < n; i++) {
				this.px[i] = (picture.xs()[i] + 0.5F - picture.width() * 0.5F) * pixel;
				this.py[i] = (picture.height() * 0.5F - picture.ys()[i] - 0.5F) * pixel;
				final int c = picture.colors()[i];
				this.color[i] = c != 0 ? 0xFF000000 | c : 0xFFD27FFF;
				this.stream[i] = RANDOM.nextFloat();
				this.wobble[i] = RANDOM.nextFloat() * Mth.TWO_PI;
			}
		}

		boolean over() {
			return this.age > this.burstAt + BURST + SHINE + BACK;
		}
	}

	private static final List<Show> SHOWS = new ArrayList<>();

	/** The world says someone boosted: their firework starts now. */
	public static void receive(final NanoPayloads.Firework fx) {
		final Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> {
			final ClientLevel level = minecraft.level;
			if (level == null) {
				return;
			}
			final ItemStack shield = level.getEntity(fx.playerId()) instanceof Player owner ? InsideLook.of(owner).get(InsideKind.SHIELD) : ItemStack.EMPTY;
			SHOWS.add(new Show(fx, BodyFont.firework(shield)));
			while (SHOWS.size() > (LowEndMode.on() ? 3 : 12)) {
				SHOWS.removeFirst();
			}
		});
	}

	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null) {
			SHOWS.clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		for (Iterator<Show> it = SHOWS.iterator(); it.hasNext(); ) {
			final Show show = it.next();
			show.age++;
			final Entity owner = minecraft.level.getEntity(show.ownerId);
			if (owner != null) {
				show.home = owner.position().add(0.0, owner.getBbHeight() * 0.5, 0.0);
			}
			if (show.over()) {
				it.remove();
			}
		}
	}

	public static void clear() {
		SHOWS.clear();
	}

	/** How many are going (the tests). */
	public static int going() {
		return SHOWS.size();
	}

	private record Cube(float x, float y, float z, float half, int color, float glow) {
	}

	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || SHOWS.isEmpty()) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final List<Cube> cubes = new ArrayList<>();
		for (Show show : SHOWS) {
			place(show, partial, eye, cubes);
		}
		if (cubes.isEmpty()) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				batch.cubeToward(buffer, cube.x(), cube.y(), cube.z(), cube.half(), cube.color(), FULL_BRIGHT, OverlayTexture.NO_OVERLAY, true);
			}
		});
		if (NanoSettings.glow && !LowEndMode.on()) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final Matrix4f m = pose.pose();
				final Vector3f center = new Vector3f();
				final Vector3f axis = new Vector3f();
				final float[] axes = new float[9];
				// (Hide Lightning Flashes: the burst stays soft)
				final float calm = FootstepLook.calm() ? 0.4F : 1.0F;
				for (Cube cube : cubes) {
					if (cube.glow() <= 0.02F) {
						continue;
					}
					m.transformPosition(cube.x(), cube.y(), cube.z(), center);
					final float half = cube.half() * 2.0F;
					for (int j = 0; j < 3; j++) {
						m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
						axes[j * 3] = axis.x;
						axes[j * 3 + 1] = axis.y;
						axes[j * 3 + 2] = axis.z;
					}
					Glow.box(buffer, center.x, center.y, center.z, axes, Glow.color(0.25F * Math.min(1.0F, cube.glow() * calm), 0.5F, 0.0F, cube.color() & 0xFFFFFF));
				}
			});
		}
	}

	/** Where each of one firework's cubes is this frame (from the camera), its size, color and glow. */
	private static void place(final Show show, final float partial, final Vec3 eye, final List<Cube> out) {
		final float t = show.age + partial;
		// the picture faces whoever's looking, upright
		double fx = eye.x - show.at.x;
		double fz = eye.z - show.at.z;
		final double flat = Math.sqrt(fx * fx + fz * fz);
		if (flat < 1.0E-3) {
			fx = 0.0;
			fz = 1.0;
		} else {
			fx /= flat;
			fz /= flat;
		}
		final double rightX = fz;
		final double rightZ = -fx;
		final Vec3 line = show.at.subtract(show.from);
		final Vec3 side = line.lengthSqr() > 1.0E-6 ? line.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : new Vec3(1.0, 0.0, 0.0);
		final int n = show.px.length;
		for (int i = 0; i < n; i++) {
			double x;
			double y;
			double z;
			float half;
			float glow;
			final double sx = show.at.x + rightX * show.px[i];
			final double sy = show.at.y + show.py[i];
			final double sz = show.at.z + rightZ * show.px[i];
			if (t < show.burstAt) {
				// shooting out behind: a stream, its head first, the rest close behind, all there as it bursts
				final float p = (float) Math.pow(Math.min(1.0F, t / show.burstAt), 1.0F + show.stream[i] * 1.5F);
				final float swirl = 0.18F * Mth.sin(t * 0.9F + show.wobble[i]) * (1.0F - p);
				x = show.from.x + line.x * p + side.x * swirl;
				y = show.from.y + line.y * p + 0.12F * Mth.cos(t * 0.9F + show.wobble[i]) * (1.0F - p);
				z = show.from.z + line.z * p + side.z * swirl;
				half = STREAM_HALF;
				glow = 0.6F;
			} else if (t < show.burstAt + BURST) {
				// the burst: out into the picture, fast then slowing, with a flash
				final float u = 1.0F - (float) Math.pow(1.0F - (t - show.burstAt) / BURST, 3.0);
				x = show.at.x + (sx - show.at.x) * u;
				y = show.at.y + (sy - show.at.y) * u;
				z = show.at.z + (sz - show.at.z) * u;
				half = STREAM_HALF + (show.half - STREAM_HALF) * u;
				glow = 1.2F - 0.4F * u;
			} else {
				// shining: spreading out a little and sinking, twinkling
				final float s = Math.min(1.0F, (t - show.burstAt - BURST) / SHINE);
				final float spread = 1.0F + 0.12F * s;
				final double ex = show.at.x + (sx - show.at.x) * spread;
				final double ey = show.at.y + (sy - show.at.y) * spread - 0.25F * s * s;
				final double ez = show.at.z + (sz - show.at.z) * spread;
				final float twinkle = (float) Math.pow(Math.max(0.0F, Mth.sin(t * 0.7F + show.wobble[i] * 3.0F)), 12.0);
				glow = 0.3F + 0.5F * twinkle + 0.5F * Math.max(0.0F, 1.0F - (t - show.burstAt - BURST) / 6.0F);
				half = show.half;
				x = ex;
				y = ey;
				z = ez;
				final float back = (t - show.burstAt - BURST - SHINE) / BACK;
				if (back > 0.0F) {
					// streaming back to its owner, faster and faster, shrinking as it goes
					final float v = Math.min(1.0F, back * (0.7F + 0.6F * show.stream[i]));
					final float k = v * v;
					x = ex + (show.home.x - ex) * k;
					y = ey + (show.home.y - ey) * k + 0.6F * Mth.sin(v * Mth.PI) * (1.0F - show.stream[i]);
					z = ez + (show.home.z - ez) * k;
					half = show.half + (STREAM_HALF - show.half) * Math.min(1.0F, v * 1.5F);
					half *= 1.0F - v * 0.6F;
					glow = 0.5F;
				}
			}
			out.add(new Cube((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), half, show.color[i], glow));
		}
	}
}
