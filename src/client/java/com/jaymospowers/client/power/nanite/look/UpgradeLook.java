package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.BodyFont;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The moment nanites grow a level (UpgradeServer), as everyone near sees it: what they ate lifts out of the player to float
 * above their head as its own pixel picture, a ring of light spreads round it, its cubes reshuffle (scattering and coming
 * back together, shining violet), a chime, a glint, and the new level floats up over it in cube numerals; then it sinks
 * back in. In your own first-person view it happens up in front of you. From Nanotech Body.
 */
public final class UpgradeLook {
	private UpgradeLook() {
	}

	// ticks
	private static final int LIFT = 8;
	private static final int RING_AT = 7;
	private static final int RING = 8;
	private static final int SHUFFLE_AT = 10;
	private static final int SHUFFLE = 12;
	private static final int CHIME_AT = SHUFFLE_AT + SHUFFLE;
	private static final int GLINT = 5;
	private static final int LEVEL_AT = CHIME_AT;
	private static final int LEVEL = 26;
	private static final int SINK_AT = 46;
	private static final int SINK = 9;
	private static final int END = SINK_AT + SINK;
	private static final int VIOLET = 0xFFC48BFF;
	private static final int GOLD = com.jaymospowers.client.UiStyle.GOLD;

	private static final class Show {
		final int ownerId;
		final ItemPicture.@Nullable Picture picture;
		final BodyFont.Picture level;
		final float[] jx;
		final float[] jy;
		final float[] jz;
		int age;
		boolean chimed;

		Show(final NanoPayloads.UpgradeFx fx) {
			this.ownerId = fx.playerId();
			this.picture = fx.item().isEmpty() ? null : ItemPicture.picture(fx.item());
			this.level = BodyFont.text(roman(fx.level()));
			final int n = this.picture != null ? this.picture.count() : 0;
			this.jx = new float[n];
			this.jy = new float[n];
			this.jz = new float[n];
			final RandomSource random = RandomSource.create(fx.playerId() * 131L + fx.level());
			for (int i = 0; i < n; i++) {
				// somewhere in a ball round it
				float x;
				float y;
				float z;
				do {
					x = random.nextFloat() * 2.0F - 1.0F;
					y = random.nextFloat() * 2.0F - 1.0F;
					z = random.nextFloat() * 2.0F - 1.0F;
				} while (x * x + y * y + z * z > 1.0F);
				this.jx[i] = x;
				this.jy[i] = y;
				this.jz[i] = z;
			}
		}
	}

	private static final List<Show> SHOWS = new ArrayList<>();

	public static void receive(final NanoPayloads.UpgradeFx fx) {
		final Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> {
			if (minecraft.level == null) {
				return;
			}
			SHOWS.removeIf(old -> old.ownerId == fx.playerId());
			SHOWS.add(new Show(fx));
			while (SHOWS.size() > 8) {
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
			final net.minecraft.world.entity.Entity owner = minecraft.level.getEntity(show.ownerId);
			if (!show.chimed && show.age >= CHIME_AT && owner != null) {
				show.chimed = true;
				minecraft.level.playLocalSound(owner.getX(), owner.getY() + 2.0, owner.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F,
					false);
				minecraft.level.playLocalSound(owner.getX(), owner.getY() + 2.0, owner.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.6F,
					1.3F, false);
			}
			if (show.age > END || owner == null) {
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

	static String roman(final int level) {
		final int[] values = {10, 9, 5, 4, 1};
		final String[] letters = {"X", "IX", "V", "IV", "I"};
		final StringBuilder out = new StringBuilder();
		int left = Math.max(1, Math.min(level, 39));
		for (int k = 0; k < values.length; k++) {
			while (left >= values[k]) {
				out.append(letters[k]);
				left -= values[k];
			}
		}
		return out.toString();
	}

	// ------------------------------------------------------------------ where

	/** Where it comes from (the chest), where it floats (above the head), its picture's right and up, and its size. */
	private record Frame(Vec3 chest, Vec3 top, Vec3 right, Vec3 up, float width) {
	}

	private static Frame frame(final Minecraft minecraft, final Player owner, final float partial) {
		final Camera camera = minecraft.gameRenderer.mainCamera();
		final Vec3 eye = camera.position();
		if (owner == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			final Vec3 f = Vec3.directionFromRotation(camera.xRot(), camera.yRot());
			final Vec3 r = f.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			final Vec3 u = r.cross(f).normalize();
			return new Frame(eye.add(u.scale(-0.75)).add(f.scale(0.7)), eye.add(f.scale(1.4)).add(u.scale(0.3)), r, u, 0.42F);
		}
		final Vec3 at = owner.getPosition(partial);
		final float scale = owner.getScale();
		final double headTop = (owner.isCrouching() ? 1.65 : 1.95) * scale;
		final Vec3 chest = at.add(0.0, headTop - 0.75 * scale, 0.0);
		final Vec3 top = at.add(0.0, headTop + 0.55 * scale, 0.0);
		Vec3 toEye = new Vec3(eye.x - top.x, 0.0, eye.z - top.z);
		if (toEye.lengthSqr() < 1.0E-6) {
			toEye = new Vec3(0.0, 0.0, 1.0);
		}
		toEye = toEye.normalize();
		return new Frame(chest, top, new Vec3(toEye.z, 0.0, -toEye.x), new Vec3(0.0, 1.0, 0.0), 0.6F * scale);
	}

	private static float smooth(final float k) {
		final float c = net.minecraft.util.Mth.clamp(k, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	private static Vec3 lerp(final float k, final Vec3 a, final Vec3 b) {
		return a.add(b.subtract(a).scale(k));
	}

	// ------------------------------------------------------------------ drawing

	private record Cube(float x, float y, float z, float half, int color, float glow, int light) {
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
			if (!(minecraft.level.getEntity(show.ownerId) instanceof Player owner) || owner.isInvisible() && owner != minecraft.player) {
				continue;
			}
			final int here = LightCoordsUtil.getLightCoords(minecraft.level, BlockPos.containing(owner.getX(), owner.getEyeY() + 0.5, owner.getZ()));
			final int light = LightCoordsUtil.pack(Math.max(10, LightCoordsUtil.block(here)), LightCoordsUtil.sky(here));
			place(show, frame(minecraft, owner, partial), show.age + partial, eye, light, cubes);
		}
		if (cubes.isEmpty()) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				if (cube.light() != 0) {
					batch.cubeToward(buffer, cube.x(), cube.y(), cube.z(), cube.half(), cube.color(), cube.light(), OverlayTexture.NO_OVERLAY, true);
				}
			}
		});
		if (NanoSettings.glow) {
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
					final float half = cube.half() * 1.7F;
					for (int j = 0; j < 3; j++) {
						m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
						axes[j * 3] = axis.x;
						axes[j * 3 + 1] = axis.y;
						axes[j * 3 + 2] = axis.z;
					}
					Glow.box(buffer, center.x, center.y, center.z, axes, Glow.color(0.3F * Math.min(1.0F, cube.glow() * calm), 0.4F, 0.5F, cube.color() & 0xFFFFFF));
				}
			});
		}
	}

	private static void add(final List<Cube> out, final Vec3 at, final Vec3 eye, final float half, final int color, final float glow, final int light) {
		out.add(new Cube((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z), half, color, glow, light));
	}

	private static void place(final Show show, final Frame frame, final float t, final Vec3 eye, final int light, final List<Cube> out) {
		// where the picture is: rising out of you, floating (bobbing a little), sinking back
		Vec3 center;
		float size;
		if (t < LIFT) {
			final float k = smooth(t / LIFT);
			center = lerp(k, frame.chest(), frame.top());
			size = 0.35F + 0.65F * k;
		} else if (t < SINK_AT) {
			center = frame.top().add(frame.up().scale(0.04 * frame.width() * Mth.sin((t - LIFT) * 0.25F)));
			size = 1.0F;
		} else {
			final float k = smooth((t - SINK_AT) / SINK);
			center = lerp(k, frame.top(), frame.chest());
			size = 1.0F - 0.7F * k;
		}
		final ItemPicture.Picture picture = show.picture;
		if (picture != null) {
			final float pixel = frame.width() / Math.max(picture.width(), picture.height());
			final float scatter = t >= SHUFFLE_AT && t < SHUFFLE_AT + SHUFFLE ? Mth.sin((t - SHUFFLE_AT) / SHUFFLE * Mth.PI) : 0.0F;
			final float glint = (t - CHIME_AT) / GLINT;
			for (int i = 0; i < picture.count(); i++) {
				final float x = (picture.xs()[i] + 0.5F - picture.width() * 0.5F) * pixel * size;
				final float y = (picture.height() * 0.5F - picture.ys()[i] - 0.5F) * pixel * size;
				Vec3 at = center.add(frame.right().scale(x)).add(frame.up().scale(y));
				int color = picture.colors()[i];
				float shine = 0.1F;
				if (scatter > 0.0F) {
					// reshuffling: out into a ball round it and back, each its own way, shining violet
					final float reach = frame.width() * 0.45F * scatter;
					final Vec3 toward = frame.right().cross(frame.up());
					at = at.add(frame.right().scale(show.jx[i] * reach)).add(frame.up().scale(show.jy[i] * reach)).add(toward.scale(show.jz[i] * reach));
					color = ARGB.srgbLerp(scatter * 0.6F, color, VIOLET);
					shine = 0.6F * scatter;
				}
				if (glint >= 0.0F && glint <= 1.0F) {
					// back together: a glint across it, corner to corner
					final float along = ((picture.xs()[i] + 0.5F) / picture.width() + 1.0F - (picture.ys()[i] + 0.5F) / picture.height()) * 0.5F;
					final float near = Math.max(0.0F, 1.0F - Math.abs(along - (glint * 1.4F - 0.2F)) / 0.16F);
					color = ARGB.srgbLerp(near * 0.8F, color, 0xFFFFFFFF);
					shine = Math.max(shine, near);
				}
				add(out, at, eye, pixel * 0.46F * size, color, shine, light);
			}
		}
		// the ring of light, spreading out round it
		final float ring = (t - RING_AT) / RING;
		if (ring >= 0.0F && ring <= 1.0F) {
			final int n = 32;
			final float radius = frame.width() * (0.3F + 0.9F * smooth(ring));
			final Vec3 toward = frame.right().cross(frame.up());
			for (int k = 0; k < n; k++) {
				final float a = k * Mth.TWO_PI / n;
				final Vec3 at = center.add(frame.right().scale(Mth.cos(a) * radius)).add(toward.scale(Mth.sin(a) * radius));
				add(out, at, eye, frame.width() * 0.025F, k % 2 == 0 ? VIOLET : GOLD, 1.2F * (1.0F - ring), 0);
			}
		}
		// the new level, floating up over it in cube numerals
		final float rise = (t - LEVEL_AT) / LEVEL;
		if (rise >= 0.0F && rise <= 1.0F) {
			final BodyFont.Picture level = show.level;
			final float pixel = frame.width() * 0.07F;
			final float fade = rise > 0.75F ? 1.0F - (rise - 0.75F) / 0.25F : Math.min(1.0F, rise * 6.0F);
			final Vec3 middle = frame.top().add(frame.up().scale(frame.width() * (0.75F + 0.45F * smooth(rise))));
			for (int i = 0; i < level.xs().length; i++) {
				final float x = (level.xs()[i] + 0.5F - level.width() * 0.5F) * pixel;
				final float y = (level.height() * 0.5F - level.ys()[i] - 0.5F) * pixel;
				final Vec3 at = middle.add(frame.right().scale(x)).add(frame.up().scale(y));
				add(out, at, eye, pixel * 0.47F * Math.max(0.2F, fade), GOLD, 0.7F * fade, LightCoordsUtil.FULL_BRIGHT);
			}
		}
	}
}
