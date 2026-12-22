package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.BannerPicture;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.mixin.SpriteContentsAccessor;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Taking a thing in and out of your nanites, as everyone sees it (from what the world says: InsideFx).
 * <p>
 * In: the thing lifts off your palm as its own pixel picture, comes apart into pixels from the tip to the handle, and
 * they spiral up your arm with an amethyst trail and snap into you with a ripple. Out: cubes pour from your chest down the
 * arm, print the thing in your hand layer by layer from the handle up, a glint sweeps across it, and it settles into
 * your hand (the real one is hidden from everyone's eyes until then). A swap does both at once.
 */
public final class TakeLook {
	private TakeLook() {
	}

	// taking in (ticks): rising off the palm, the pixels letting go one after another (tip first), each one's flight to the
	// hand, its spiral up the arm, and the snap into the chest; then the ripple
	private static final int IN_LIFT = 3;
	private static final int IN_SPLIT = 6;
	private static final int IN_TO_HAND = 2;
	private static final int IN_CLIMB = 7;
	private static final int IN_SNAP = 2;
	private static final int IN_RIPPLE_AT = IN_LIFT + IN_SPLIT + IN_TO_HAND + IN_CLIMB + IN_SNAP;
	private static final int IN_RIPPLE = 6;
	// taking out: each pixel's trip (chest to shoulder, the spiral down, out to its place), arriving from the handle up
	// over PRINT ticks; the glint; the picture settling into the hand
	private static final int OUT_TRIP = 8;
	private static final int OUT_FIRST = 8;
	private static final int OUT_PRINT = 8;
	private static final int OUT_GLINT_AT = OUT_FIRST + OUT_PRINT - 1;
	private static final int OUT_GLINT = 4;
	private static final int OUT_SETTLE_AT = OUT_GLINT_AT + OUT_GLINT - 1;
	private static final int OUT_SETTLE = 3;
	/** The real thing in the hand shows again from here on. */
	private static final int OUT_SHOWN_AT = OUT_SETTLE_AT + OUT_SETTLE;
	private static final int LAST = Math.max(IN_RIPPLE_AT + IN_RIPPLE, OUT_SHOWN_AT) + 1;
	private static final int TRAIL = 0xFFD27FFF;
	private static final int FULL_BRIGHT = 15728880;

	private static final class Fx {
		final int ownerId;
		final boolean offHand;
		final boolean toHand;
		final ItemPicture.@Nullable Picture in;
		final ItemPicture.@Nullable Picture out;
		/** What kind of thing is going in (it shows on the body once it's in). */
		final com.jaymospowers.power.nanite.form.@Nullable InsideKind inKind;
		final float[] spin;
		int age;
		boolean heard;

		Fx(final NanoPayloads.InsideFx fx, final ItemPicture.@Nullable Picture in, final ItemPicture.@Nullable Picture out) {
			this.ownerId = fx.playerId();
			this.offHand = fx.offHand();
			this.toHand = fx.toHand();
			this.in = in;
			this.out = out;
			this.inKind = fx.in().isEmpty() ? null : com.jaymospowers.power.nanite.form.InsideKind.of(fx.in());
			final int most = Math.max(in != null ? in.count() : 0, out != null ? out.count() : 0);
			this.spin = new float[most];
			final RandomSource random = RandomSource.create(fx.playerId() * 31L + most);
			for (int i = 0; i < most; i++) {
				this.spin[i] = random.nextFloat() * Mth.TWO_PI;
			}
		}
	}

	private static final List<Fx> GOING = new ArrayList<>();

	public static void receive(final NanoPayloads.InsideFx fx) {
		final Minecraft minecraft = Minecraft.getInstance();
		minecraft.execute(() -> {
			if (minecraft.level == null) {
				return;
			}
			final ItemPicture.Picture in = fx.in().isEmpty() ? null : picture(fx.in());
			final ItemPicture.Picture out = fx.out().isEmpty() ? null : picture(fx.out());
			GOING.removeIf(old -> old.ownerId == fx.playerId() && old.offHand == fx.offHand());
			GOING.add(new Fx(fx, in, out));
			while (GOING.size() > 16) {
				GOING.removeFirst();
			}
		});
	}

	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null) {
			GOING.clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		for (Iterator<Fx> it = GOING.iterator(); it.hasNext(); ) {
			final Fx fx = it.next();
			if (!fx.heard) {
				// (each game plays it, in time with what it shows)
				fx.heard = true;
				final net.minecraft.world.entity.Entity owner = minecraft.level.getEntity(fx.ownerId);
				if (owner != null) {
					if (fx.in != null) {
						minecraft.level.playLocalSound(owner.getX(), owner.getY() + 1.0, owner.getZ(), NanoSounds.INSIDE_IN, SoundSource.PLAYERS, 0.7F, 1.0F, false);
					}
					if (fx.out != null) {
						minecraft.level.playLocalSound(owner.getX(), owner.getY() + 1.0, owner.getZ(), NanoSounds.INSIDE_OUT, SoundSource.PLAYERS,
							fx.in != null ? 0.5F : 0.7F, 1.0F, false);
					}
				}
			}
			fx.age++;
			if (fx.age > LAST || minecraft.level.getEntity(fx.ownerId) == null) {
				it.remove();
			}
		}
	}

	public static void clear() {
		GOING.clear();
	}

	/** Is the thing in this hand still being printed (so it isn't drawn yet, by anyone)? */
	public static boolean hidesHeld(final Player player, final boolean offHand) {
		for (Fx fx : GOING) {
			if (fx.ownerId == player.getId() && fx.offHand == offHand && fx.out != null && fx.toHand && fx.age < OUT_SHOWN_AT) {
				return true;
			}
		}
		return false;
	}

	/** Is a thing of this kind still on its way into this player (not on their body yet)? */
	public static boolean arriving(final Player player, final com.jaymospowers.power.nanite.form.InsideKind kind) {
		for (Fx fx : GOING) {
			if (fx.ownerId == player.getId() && fx.inKind == kind && fx.age < IN_RIPPLE_AT) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ the picture

	/** A thing's picture: its own item picture's pixels (a shield shows its banner), at most 16 across. */
	private static ItemPicture.@Nullable Picture picture(final ItemStack stack) {
		if (stack.is(Items.SHIELD)) {
			final int[] banner = BannerPicture.of(stack);
			if (banner != null) {
				// (the banner face is 20 x 40: every other pixel, 10 x 20)
				final int w = BannerPicture.WIDTH / 2;
				final int h = BannerPicture.HEIGHT / 2;
				final int[] colors = new int[w * h];
				for (int y = 0; y < h; y++) {
					for (int x = 0; x < w; x++) {
						colors[y * w + x] = 0xFF000000 | banner[(y * 2) * BannerPicture.WIDTH + x * 2];
					}
				}
				return ItemPicture.picture(w, h, colors, false);
			}
		}
		return ItemPicture.picture(stack);
	}

	// ------------------------------------------------------------------ where things are

	/** One frame's places, in the world: the palm (where the picture floats), the hand, the shoulder and the chest; the picture's right and up. */
	private record Frame(Vec3 palm, Vec3 hand, Vec3 shoulder, Vec3 chest, Vec3 right, Vec3 up, float width, float radius) {
	}

	private static @Nullable Frame frame(final Minecraft minecraft, final Player owner, final boolean offHand, final float partial) {
		final Camera camera = minecraft.gameRenderer.mainCamera();
		final Vec3 eye = camera.position();
		final boolean rightArm = (owner.getMainArm() == HumanoidArm.RIGHT) != offHand;
		final float side = rightArm ? 1.0F : -1.0F;
		if (owner == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			// your own, in first person: in front of you, low on the side of that hand; the arm runs off the bottom of the view
			final Vec3 f = Vec3.directionFromRotation(camera.xRot(), camera.yRot());
			final Vec3 r = f.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			final Vec3 u = r.cross(f).normalize();
			final Vec3 hand = eye.add(r.scale(side * 0.30)).add(u.scale(-0.27)).add(f.scale(0.62));
			final Vec3 palm = hand.add(u.scale(0.12)).add(f.scale(0.04));
			final Vec3 shoulder = eye.add(r.scale(side * 0.48)).add(u.scale(-0.80)).add(f.scale(0.34));
			final Vec3 chest = eye.add(u.scale(-0.9)).add(f.scale(0.12));
			return new Frame(palm, hand, shoulder, chest, r, u, 0.26F, 0.045F);
		}
		final Vec3 at = owner.getPosition(partial);
		final float scale = owner.getScale();
		final float yaw = Mth.rotLerp(partial, owner.yBodyRotO, owner.yBodyRot) * Mth.DEG_TO_RAD;
		final Vec3 forward = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
		final Vec3 bodyRight = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
		final boolean crouching = owner.isCrouching();
		final double shoulderY = (crouching ? 1.12 : 1.38) * scale;
		final Vec3 shoulder = at.add(0.0, shoulderY, 0.0).add(bodyRight.scale(side * 0.36 * scale));
		final Vec3 hand = shoulder.add(0.0, -0.62 * scale, 0.0).add(forward.scale((crouching ? 0.24 : 0.1) * scale));
		final Vec3 palm = hand.add(0.0, 0.32 * scale, 0.0).add(forward.scale(0.16 * scale));
		final Vec3 chest = at.add(0.0, shoulderY - 0.3 * scale, 0.0).add(forward.scale(0.06 * scale));
		// the picture faces whoever's looking
		Vec3 toEye = new Vec3(eye.x - palm.x, 0.0, eye.z - palm.z);
		if (toEye.lengthSqr() < 1.0E-6) {
			toEye = forward;
		}
		toEye = toEye.normalize();
		final Vec3 right = new Vec3(toEye.z, 0.0, -toEye.x);
		return new Frame(palm, hand, shoulder, chest, right, new Vec3(0.0, 1.0, 0.0), 0.46F * scale, 0.11F * scale);
	}

	/** A point on the spiral up the arm ({@code s} 0 at the hand, 1 at the shoulder). */
	private static Vec3 spiral(final Frame frame, final float s, final float spin) {
		final Vec3 axis = frame.shoulder().subtract(frame.hand());
		final Vec3 along = axis.lengthSqr() > 1.0E-8 ? axis.normalize() : new Vec3(0.0, 1.0, 0.0);
		Vec3 n1 = along.cross(new Vec3(0.0, 1.0, 0.0));
		if (n1.lengthSqr() < 1.0E-6) {
			n1 = along.cross(new Vec3(1.0, 0.0, 0.0));
		}
		n1 = n1.normalize();
		final Vec3 n2 = along.cross(n1).normalize();
		final float angle = spin + s * 2.6F * Mth.TWO_PI;
		final float radius = frame.radius() * (0.6F + 0.4F * Mth.sin(s * Mth.PI));
		return frame.hand().add(axis.scale(s)).add(n1.scale(Mth.cos(angle) * radius)).add(n2.scale(Mth.sin(angle) * radius));
	}

	/** A pixel's place in the picture floating over the palm ({@code size} 1: full size). */
	private static Vec3 inPicture(final Frame frame, final ItemPicture.Picture picture, final int i, final float size, final Vec3 center) {
		final float pixel = frame.width() / Math.max(picture.width(), picture.height()) * size;
		final float x = (picture.xs()[i] + 0.5F - picture.width() * 0.5F) * pixel;
		final float y = (picture.height() * 0.5F - picture.ys()[i] - 0.5F) * pixel;
		return center.add(frame.right().scale(x)).add(frame.up().scale(y));
	}

	private static Vec3 lerp(final float k, final Vec3 a, final Vec3 b) {
		return a.add(b.subtract(a).scale(k));
	}

	private static float smooth(final float k) {
		final float c = net.minecraft.util.Mth.clamp(k, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	// ------------------------------------------------------------------ drawing

	private record Cube(float x, float y, float z, float half, int color, float glow, boolean solid, int light) {
	}

	/** The light the cubes take: where their owner stands, never quite dark (they glow a little). */
	private static int light = FULL_BRIGHT;

	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || GOING.isEmpty()) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final List<Cube> cubes = new ArrayList<>();
		for (Fx fx : GOING) {
			if (!(minecraft.level.getEntity(fx.ownerId) instanceof Player owner) || owner.isInvisible() && owner != minecraft.player) {
				continue;
			}
			final Frame frame = frame(minecraft, owner, fx.offHand, partial);
			if (frame == null) {
				continue;
			}
			final float t = fx.age + partial;
			final int here = LightCoordsUtil.getLightCoords(minecraft.level, BlockPos.containing(owner.getX(), owner.getEyeY(), owner.getZ()));
			light = LightCoordsUtil.pack(Math.max(7, LightCoordsUtil.block(here)), LightCoordsUtil.sky(here));
			if (fx.in != null) {
				takingIn(fx, fx.in, frame, t, eye, cubes);
			}
			if (fx.out != null) {
				takingOut(fx, fx.out, frame, t, eye, cubes);
			}
		}
		if (cubes.isEmpty()) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final CubeBatch batch = CubeBatch.of(pose);
			for (Cube cube : cubes) {
				if (cube.solid()) {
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
				// (flashes softened: the burst stays soft)
				final float calm = FootstepLook.calm() ? 0.4F : 1.0F;
				for (Cube cube : cubes) {
					if (cube.glow() <= 0.02F) {
						continue;
					}
					m.transformPosition(cube.x(), cube.y(), cube.z(), center);
					final float half = cube.half() * (cube.solid() ? 1.8F : 1.4F);
					for (int j = 0; j < 3; j++) {
						m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
						axes[j * 3] = axis.x;
						axes[j * 3 + 1] = axis.y;
						axes[j * 3 + 2] = axis.z;
					}
					Glow.box(buffer, center.x, center.y, center.z, axes, Glow.color(0.3F * Math.min(1.0F, cube.glow() * calm), 0.4F, 0.0F,
						cube.solid() ? cube.color() & 0xFFFFFF : TRAIL & 0xFFFFFF));
				}
			});
		}
	}

	private static void add(final List<Cube> out, final Vec3 at, final Vec3 eye, final float half, final int color, final float glow, final boolean solid) {
		out.add(new Cube((float) (at.x - eye.x), (float) (at.y - eye.y), (float) (at.z - eye.z), half, color, glow, solid, light));
	}

	/** In: lift, split from the tip, spiral up the arm with a trail, snap in; then a ripple round the chest. */
	private static void takingIn(final Fx fx, final ItemPicture.Picture picture, final Frame frame, final float t, final Vec3 eye, final List<Cube> out) {
		final float lift = smooth(t / IN_LIFT);
		final Vec3 center = lerp(lift, frame.hand(), frame.palm());
		final float size = 0.55F + 0.45F * lift;
		final float pixel = frame.width() / Math.max(picture.width(), picture.height());
		final float half = pixel * 0.46F;
		for (int i = 0; i < picture.count(); i++) {
			final float leave = IN_LIFT + picture.tipFirst()[i] * IN_SPLIT;
			final float u = t - leave;
			if (u < 0.0F) {
				add(out, inPicture(frame, picture, i, size, center), eye, half * size, picture.colors()[i], 0.15F * lift, true);
				continue;
			}
			final Vec3 home = inPicture(frame, picture, i, 1.0F, center);
			final float spin = fx.spin[i % fx.spin.length];
			// the trail: where it was a moment ago, glowing amethyst, smaller
			for (int k = 0; k < 3; k++) {
				final float back = u - k * 0.45F;
				if (back < 0.0F) {
					break;
				}
				final Vec3 at = alongIn(frame, home, back, spin);
				if (at == null) {
					break;
				}
				if (k == 0) {
					add(out, at, eye, half * (back > IN_TO_HAND + IN_CLIMB ? 0.7F : 0.85F), picture.colors()[i], 0.6F, true);
				} else {
					add(out, at, eye, half * (0.75F - 0.2F * k), TRAIL, 0.55F - 0.15F * k, false);
				}
			}
		}
		// the snap in: two rings of light spreading round the chest, one a little behind the other
		final float r = (t - IN_RIPPLE_AT) / IN_RIPPLE;
		if (r >= 0.0F && r <= 1.0F) {
			final int ring = 36;
			for (int wave = 0; wave < 2; wave++) {
				final float w = r - wave * 0.25F;
				if (w < 0.0F) {
					continue;
				}
				final float radius = frame.radius() * (1.6F + 5.0F * smooth(w));
				final float fade = 1.0F - w;
				for (int k = 0; k < ring; k++) {
					final float a = k * Mth.TWO_PI / ring;
					final Vec3 at = frame.chest().add(Mth.cos(a) * radius, (wave == 0 ? 0.0 : -0.18) * frame.width() + 0.03 * Mth.sin(a * 3.0F),
						Mth.sin(a) * radius);
					add(out, at, eye, frame.radius() * (0.22F - 0.08F * w), 0xFFF2E6FF, 1.2F * fade, fade > 0.35F);
				}
			}
		}
	}

	/** Where one pixel going in is, {@code u} ticks after it let go (null: it's in you). */
	private static @Nullable Vec3 alongIn(final Frame frame, final Vec3 home, final float u, final float spin) {
		if (u < IN_TO_HAND) {
			// down to the hand, curving
			final float k = smooth(u / IN_TO_HAND);
			return lerp(k, home, spiral(frame, 0.0F, spin)).add(0.0, 0.06 * Mth.sin(k * Mth.PI) * frame.width(), 0.0);
		}
		if (u < IN_TO_HAND + IN_CLIMB) {
			return spiral(frame, (u - IN_TO_HAND) / IN_CLIMB, spin);
		}
		if (u < IN_TO_HAND + IN_CLIMB + IN_SNAP) {
			return lerp(smooth((u - IN_TO_HAND - IN_CLIMB) / IN_SNAP), spiral(frame, 1.0F, spin), frame.chest());
		}
		return null;
	}

	/** Out: pour down the arm, print from the handle up, a glint, settle into the hand. */
	private static void takingOut(final Fx fx, final ItemPicture.Picture picture, final Frame frame, final float t, final Vec3 eye, final List<Cube> out) {
		if (t >= OUT_SHOWN_AT) {
			return;
		}
		final float settle = smooth((t - OUT_SETTLE_AT) / OUT_SETTLE);
		final Vec3 center = fx.toHand ? lerp(settle * 0.8F, frame.palm(), frame.hand()) : frame.palm();
		final float size = 1.0F - 0.4F * settle;
		final float pixel = frame.width() / Math.max(picture.width(), picture.height());
		final float half = pixel * 0.46F;
		final float glint = (t - OUT_GLINT_AT) / OUT_GLINT;
		for (int i = 0; i < picture.count(); i++) {
			// (handle first: the reverse of going in)
			final float order = 1.0F - picture.tipFirst()[i];
			final float arrive = OUT_FIRST + order * OUT_PRINT;
			final float u = t - (arrive - OUT_TRIP);
			if (u < 0.0F) {
				continue;
			}
			final Vec3 home = inPicture(frame, picture, i, size, center);
			if (t < arrive) {
				final float spin = fx.spin[i % fx.spin.length];
				for (int k = 0; k < 3; k++) {
					final float back = u - k * 0.45F;
					if (back < 0.0F) {
						break;
					}
					final Vec3 at = alongOut(frame, home, back, spin);
					if (k == 0) {
						add(out, at, eye, half * 0.8F, picture.colors()[i], 0.6F, true);
					} else {
						add(out, at, eye, half * (0.75F - 0.2F * k), TRAIL, 0.55F - 0.15F * k, false);
					}
				}
				continue;
			}
			// printed: a flash as it lands, then its own color; the glint runs across along the picture's diagonal
			final float landed = t - arrive;
			int color = picture.colors()[i];
			float light = Math.max(0.0F, 0.8F - landed * 0.4F);
			if (glint >= 0.0F && glint <= 1.0F) {
				final float along = ((picture.xs()[i] + 0.5F) / picture.width() + 1.0F - (picture.ys()[i] + 0.5F) / picture.height()) * 0.5F;
				final float near = Math.max(0.0F, 1.0F - Math.abs(along - (glint * 1.4F - 0.2F)) / 0.16F);
				color = ARGB.srgbLerp(near * 0.75F, color, 0xFFFFFFFF);
				light = Math.max(light, near);
			}
			if (landed < 1.0F) {
				color = ARGB.srgbLerp(1.0F - landed, color, 0xFFF2E6FF);
			}
			add(out, home, eye, half * size, color, light, true);
		}
	}

	/** Where one pixel coming out is, {@code u} ticks after it left the chest. */
	private static Vec3 alongOut(final Frame frame, final Vec3 home, final float u, final float spin) {
		final float toShoulder = 2.0F;
		final float down = OUT_TRIP - 4.0F;
		if (u < toShoulder) {
			return lerp(smooth(u / toShoulder), frame.chest(), spiral(frame, 1.0F, spin));
		}
		if (u < toShoulder + down) {
			return spiral(frame, 1.0F - (u - toShoulder) / down, spin);
		}
		final float k = smooth((u - toShoulder - down) / 2.0F);
		return lerp(k, spiral(frame, 0.0F, spin), home);
	}
}
