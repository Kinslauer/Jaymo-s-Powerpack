package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.SplittableRandom;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Grains of the real ground, kicked up by a body made of nanites (running, rolling, landing): each one a tiny cube the
 * size of a nanite, in the colors of what's underfoot as you see it (green off a grass top, not the dirt under it). They
 * hop, fall, bounce once and are gone in half a second. (They take the place of the game's own big flat specks of dirt.)
 *
 * And the body's own nanites out in the world for a moment (a kinetic blast, say): tiny cubes that fly out, and either
 * fade where they end up or fly back into the body they came from.
 */
public final class Dust {
	private Dust() {
	}

	private static final int MAX = 3000;
	private static final double[] X = new double[MAX];
	private static final double[] Y = new double[MAX];
	private static final double[] Z = new double[MAX];
	private static final float[] VX = new float[MAX];
	private static final float[] VY = new float[MAX];
	private static final float[] VZ = new float[MAX];
	private static final double[] FLOOR = new double[MAX];
	private static final int[] COLOR = new int[MAX];
	private static final float[] BORN = new float[MAX];
	private static final float[] LIFE = new float[MAX];
	private static final float[] HALF = new float[MAX];
	private static final float[] GRAVITY = new float[MAX];
	private static final float[] DRAG = new float[MAX];
	/** A nanite that goes back into a body: whose (entity id, or -1 for a grain of the ground) and from when (seconds). */
	private static final int[] HOME = new int[MAX];
	private static final float[] HOME_AT = new float[MAX];
	/** Lit from inside (the blast's charged nanites): bright even at night. */
	private static final boolean[] LIT = new boolean[MAX];
	private static int count;
	/** No floor: it falls (or flies) as far as it goes. */
	public static final double NO_FLOOR = -1.0E9;
	private static float lastTime = Float.NaN;
	private static final SplittableRandom RANDOM = new SplittableRandom(4242L);

	private static float now(final ClientLevel level) {
		final float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		return (float) ((level.getGameTime() % 1_000_000L) + partial) / 20.0F;
	}

	/**
	 * Kicks up {@code amount} grains of the block at {@code ground} (its top), around {@code x, z} (within {@code spread}),
	 * thrown at about {@code vx, vy, vz} (blocks per second), each a little different.
	 */
	public static void kick(final BlockPos ground, final double x, final double z, final double spread, final float vx, final float vy, final float vz,
		final int amount) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || amount <= 0) {
			return;
		}
		final BlockState state = level.getBlockState(ground);
		if (state.isAir()) {
			return;
		}
		final com.jaymospowers.client.power.nanite.seed.Grains.Set grains = com.jaymospowers.client.power.nanite.seed.Grains.of(state, ground);
		if (grains.count() == 0) {
			return;
		}
		final double top = ground.getY() + Math.max(0.05, state.getShape(level, ground).max(net.minecraft.core.Direction.Axis.Y));
		final float t = now(level);
		for (int k = 0; k < amount; k++) {
			if (count >= MAX) {
				return;
			}
			// a pixel off the top, as you see it (any pixel if the top has none)
			int g = RANDOM.nextInt(grains.count());
			for (int tries = 0; tries < 6 && grains.facing()[g] != 3; tries++) {
				g = RANDOM.nextInt(grains.count());
			}
			final int i = count++;
			X[i] = x + (RANDOM.nextDouble() - 0.5) * spread;
			Z[i] = z + (RANDOM.nextDouble() - 0.5) * spread;
			Y[i] = top + 0.03;
			FLOOR[i] = top;
			VX[i] = vx * (0.6F + 0.8F * (float) RANDOM.nextDouble()) + ((float) RANDOM.nextDouble() - 0.5F) * 0.8F;
			VY[i] = vy * (0.6F + 0.8F * (float) RANDOM.nextDouble());
			VZ[i] = vz * (0.6F + 0.8F * (float) RANDOM.nextDouble()) + ((float) RANDOM.nextDouble() - 0.5F) * 0.8F;
			COLOR[i] = grains.colors()[g];
			BORN[i] = t;
			LIFE[i] = 0.35F + 0.3F * (float) RANDOM.nextDouble();
			HALF[i] = 0.5F / 16.0F * (0.6F + 0.3F * (float) RANDOM.nextDouble());
			GRAVITY[i] = 22.0F;
			DRAG[i] = 1.2F;
			HOME[i] = -1;
			LIT[i] = false;
		}
	}

	/**
	 * One nanite out in the world: where, how fast (blocks a second), for how long, its color and half size, how hard it
	 * falls and how quickly the air slows it, and the lowest it can go ({@link #NO_FLOOR}: none). With a {@code home}
	 * (an entity id, else -1), from {@code homeAfter} seconds on it flies back into that body's hand and is gone there.
	 */
	public static void nanite(final double x, final double y, final double z, final float vx, final float vy, final float vz, final float life,
		final int color, final float half, final float gravity, final float drag, final double floor, final int home, final float homeAfter) {
		nanite(x, y, z, vx, vy, vz, life, color, half, gravity, drag, floor, home, homeAfter, false);
	}

	/** The same, {@code lit} from inside (bright even in the dark). */
	public static void nanite(final double x, final double y, final double z, final float vx, final float vy, final float vz, final float life,
		final int color, final float half, final float gravity, final float drag, final double floor, final int home, final float homeAfter,
		final boolean lit) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || count >= MAX) {
			return;
		}
		final int i = count++;
		X[i] = x;
		Y[i] = y;
		Z[i] = z;
		VX[i] = vx;
		VY[i] = vy;
		VZ[i] = vz;
		FLOOR[i] = floor;
		COLOR[i] = color;
		BORN[i] = now(level);
		LIFE[i] = life;
		HALF[i] = half;
		GRAVITY[i] = gravity;
		DRAG[i] = drag;
		HOME[i] = home;
		HOME_AT[i] = homeAfter;
		LIT[i] = lit;
	}

	/** The nanites' own dark colors, and the few lit ones among them. */
	private static final int[] NANITE_DARK = {0xFF20252B, 0xFF2B3138, 0xFF363D46, 0xFF1A1E23};
	private static final int[] NANITE_LIT = {0xFFD88FFF, 0xFFC05FF2, 0xFFEBC8FF};

	/**
	 * A body made of nanites gone (it died): its last nanites drift up off the heap it fell into, spreading a little and
	 * fading out, a few still lit.
	 */
	public static void driftOff(final net.minecraft.world.entity.Entity body) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		final double x = body.getX();
		final double y = body.getY();
		final double z = body.getZ();
		final float width = Math.max(0.4F, body.getBbWidth());
		for (int k = 0; k < 46; k++) {
			final double angle = RANDOM.nextDouble() * Math.PI * 2.0;
			final double out = Math.sqrt(RANDOM.nextDouble()) * width * 0.8;
			final float spread = 0.2F + 0.7F * (float) RANDOM.nextDouble();
			final boolean lit = k % 5 == 0;
			nanite(x + Math.cos(angle) * out, y + 0.05 + 0.25 * RANDOM.nextDouble(), z + Math.sin(angle) * out,
				(float) Math.cos(angle) * spread, 0.5F + 1.3F * (float) RANDOM.nextDouble(), (float) Math.sin(angle) * spread,
				0.6F + 0.7F * (float) RANDOM.nextDouble(), lit ? NANITE_LIT[RANDOM.nextInt(NANITE_LIT.length)]
					: NANITE_DARK[RANDOM.nextInt(NANITE_DARK.length)], 0.5F / 16.0F * (0.6F + 0.4F * (float) RANDOM.nextDouble()),
				-0.6F, 1.6F, NO_FLOOR, -1, 0.0F, lit);
		}
	}

	/**
	 * Pushing through leaves (or roots): a grain of the block knocked loose where the body brushes it, near
	 * {@code x, y, z}, off one of its sides open to the air ({@code open}: a bit per side, -x, +x, -y, +y, -z, +z),
	 * popping out of it and fluttering down (light, slowed by the air), carried a little the way the body goes
	 * ({@code vx, vz}, blocks a second). It comes to rest on {@code floor} ({@link #NO_FLOOR}: none).
	 */
	public static void rustle(final BlockPos pos, final BlockState state, final double x, final double y, final double z, final float vx,
		final float vz, final double floor, final int open) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || count >= MAX || open == 0) {
			return;
		}
		final com.jaymospowers.client.power.nanite.seed.Grains.Set grains = com.jaymospowers.client.power.nanite.seed.Grains.of(state, pos);
		if (grains.count() == 0) {
			return;
		}
		// of a few grains on the open sides, the one nearest where the body brushes it
		int g = -1;
		double best = Double.MAX_VALUE;
		for (int tries = 0; tries < 14; tries++) {
			final int c = RANDOM.nextInt(grains.count());
			final int side = grains.facing()[c];
			if (side < 0 || (open >> side & 1) == 0) {
				continue;
			}
			final double dx = pos.getX() + grains.spots()[c * 3] - x;
			final double dy = pos.getY() + grains.spots()[c * 3 + 1] - y;
			final double dz = pos.getZ() + grains.spots()[c * 3 + 2] - z;
			final double d = dx * dx + dy * dy + dz * dz;
			if (d < best) {
				best = d;
				g = c;
			}
		}
		if (g < 0) {
			return;
		}
		final int side = grains.facing()[g];
		// (popping well clear of the leaves, the way its side faces, so it's seen against the sky or the ground)
		final float out = 1.1F + 1.2F * (float) RANDOM.nextDouble();
		final int i = count++;
		X[i] = pos.getX() + grains.spots()[g * 3];
		Y[i] = pos.getY() + grains.spots()[g * 3 + 1];
		Z[i] = pos.getZ() + grains.spots()[g * 3 + 2];
		VX[i] = vx * (0.15F + 0.25F * (float) RANDOM.nextDouble()) + ((float) RANDOM.nextDouble() - 0.5F) * 0.9F
			+ (side == 0 ? -out : side == 1 ? out : 0.0F);
		VY[i] = 0.9F + 1.0F * (float) RANDOM.nextDouble() + (side == 3 ? out : 0.0F);
		VZ[i] = vz * (0.15F + 0.25F * (float) RANDOM.nextDouble()) + ((float) RANDOM.nextDouble() - 0.5F) * 0.9F
			+ (side == 4 ? -out : side == 5 ? out : 0.0F);
		FLOOR[i] = floor;
		COLOR[i] = grains.colors()[g];
		BORN[i] = now(level);
		LIFE[i] = 0.9F + 0.8F * (float) RANDOM.nextDouble();
		HALF[i] = 0.5F / 16.0F * (0.9F + 0.35F * (float) RANDOM.nextDouble());
		GRAVITY[i] = 4.5F;
		DRAG[i] = 2.6F;
		HOME[i] = -1;
		LIT[i] = false;
	}

	/**
	 * A block dissolving into its own grains (dug with the nano hand): grains off its faces, as you see them, flying out
	 * from the middle, falling and bouncing; {@code share}: how much of it (1 the whole block, a little for a chip).
	 */
	public static void dissolve(final BlockPos pos, final BlockState state, final float share, final net.minecraft.core.@Nullable Direction face) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || state.isAir()) {
			return;
		}
		final com.jaymospowers.client.power.nanite.seed.Grains.Set grains = com.jaymospowers.client.power.nanite.seed.Grains.of(state, pos);
		if (grains.count() == 0) {
			return;
		}
		final int amount = Math.max(1, Math.round(Math.min(160, grains.count()) * share));
		final float t = now(level);
		final double floor = pos.getY() - 0.02;
		for (int k = 0; k < amount && count < MAX; k++) {
			int g = RANDOM.nextInt(grains.count());
			if (face != null) {
				// a chip: off the face being dug
				final int want = face.get3DDataValue() == 0 ? 2 : face.get3DDataValue() == 1 ? 3 : face.get3DDataValue() == 2 ? 4
					: face.get3DDataValue() == 3 ? 5 : face.get3DDataValue() == 4 ? 0 : 1;
				for (int tries = 0; tries < 8 && grains.facing()[g] != want; tries++) {
					g = RANDOM.nextInt(grains.count());
				}
			}
			final float sx = grains.spots()[g * 3];
			final float sy = grains.spots()[g * 3 + 1];
			final float sz = grains.spots()[g * 3 + 2];
			final int i = count++;
			X[i] = pos.getX() + sx;
			Y[i] = pos.getY() + sy;
			Z[i] = pos.getZ() + sz;
			final float out = face != null ? 1.2F : 2.2F + 1.6F * (float) RANDOM.nextDouble();
			VX[i] = (sx - 0.5F) * out + ((float) RANDOM.nextDouble() - 0.5F) * 0.8F;
			VY[i] = (sy - 0.3F) * out + 1.2F + 1.4F * (float) RANDOM.nextDouble();
			VZ[i] = (sz - 0.5F) * out + ((float) RANDOM.nextDouble() - 0.5F) * 0.8F;
			if (face != null) {
				VX[i] += face.getStepX() * 1.2F;
				VY[i] += face.getStepY() * 1.2F;
				VZ[i] += face.getStepZ() * 1.2F;
			}
			FLOOR[i] = floor;
			COLOR[i] = grains.colors()[g];
			BORN[i] = t;
			LIFE[i] = (face != null ? 0.3F : 0.55F) + 0.35F * (float) RANDOM.nextDouble();
			HALF[i] = 0.5F / 16.0F * (0.75F + 0.25F * (float) RANDOM.nextDouble());
			GRAVITY[i] = 22.0F;
			DRAG[i] = 1.6F;
			HOME[i] = -1;
			LIT[i] = false;
		}
	}

	/** Where a body takes its nanites back: about its right hand (world). */
	private static Vec3 hand(final net.minecraft.world.entity.Entity body, final float partial) {
		final Vec3 at = body.getPosition(partial);
		final float yaw = (body instanceof net.minecraft.world.entity.LivingEntity living ? living.yBodyRot : body.getYRot()) * Mth.DEG_TO_RAD;
		// (the right hand hangs a little out from the body's right side, at the hip)
		return at.add(-Mth.cos(yaw) * 0.36, body.getBbHeight() * 0.42, -Mth.sin(yaw) * 0.36);
	}

	/**
	 * A landing: grains of the ground thrown out in a ring around the feet ({@code power} 0 to 1; a superhero landing
	 * throws more of them, farther, out to {@code reach} blocks).
	 */
	public static void landing(final net.minecraft.world.entity.Entity body, final float power, final float reach) {
		final BlockPos ground = body.getOnPosLegacy();
		final int amount = Math.round(6 + 26 * power + 10 * reach);
		for (int k = 0; k < amount; k++) {
			final double angle = RANDOM.nextDouble() * Math.PI * 2.0;
			final float out = (1.2F + 2.4F * power) * (0.6F + 0.8F * (float) RANDOM.nextDouble()) * (0.6F + 0.25F * reach);
			kick(ground, body.getX() + Math.cos(angle) * 0.3, body.getZ() + Math.sin(angle) * 0.3, 0.2,
				(float) Math.cos(angle) * out, 1.2F + 2.0F * power, (float) Math.sin(angle) * out, 1);
		}
	}

	/** Moves the grains on and draws them (in the world, with everything else). */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null) {
			count = 0;
			return;
		}
		final float t = now(level);
		final float dt = Float.isNaN(lastTime) ? 0.0F : Mth.clamp(t - lastTime, 0.0F, 0.1F);
		lastTime = t;
		// move on, and drop the ones whose time is up (the last one takes each gap)
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		int lastHome = Integer.MIN_VALUE;
		Vec3 homeAt = null;
		int i = 0;
		while (i < count) {
			if (t - BORN[i] > LIFE[i] || t < BORN[i] - 1.0F) {
				move(count - 1, i);
				count--;
				continue;
			}
			if (HOME[i] >= 0 && t - BORN[i] > HOME_AT[i]) {
				// going home: pulled into the body's hand, faster the longer it's been on its way, gone once it's there
				if (HOME[i] != lastHome) {
					lastHome = HOME[i];
					final net.minecraft.world.entity.Entity body = level.getEntity(HOME[i]);
					homeAt = body != null && body.isAlive() ? hand(body, partial) : null;
				}
				if (homeAt == null) {
					HOME[i] = -1; // nowhere to go back to: it just fades out where it is
				} else {
					final double dx = homeAt.x - X[i];
					final double dy = homeAt.y - Y[i];
					final double dz = homeAt.z - Z[i];
					final double far = Math.sqrt(dx * dx + dy * dy + dz * dz);
					if (far < 0.12) {
						move(count - 1, i);
						count--;
						continue;
					}
					final float hurry = 6.0F + 30.0F * (t - BORN[i] - HOME_AT[i]);
					final float want = (float) Math.min(far / Math.max(dt, 1.0E-3F), hurry);
					final float follow = 1.0F - (float) Math.exp(-9.0F * dt);
					VX[i] += ((float) (dx / far) * want - VX[i]) * follow;
					VY[i] += ((float) (dy / far) * want - VY[i]) * follow;
					VZ[i] += ((float) (dz / far) * want - VZ[i]) * follow;
					X[i] += VX[i] * dt;
					Y[i] += VY[i] * dt;
					Z[i] += VZ[i] * dt;
					i++;
					continue;
				}
			}
			final float drag = (float) Math.exp(-DRAG[i] * dt);
			VY[i] = VY[i] * drag - GRAVITY[i] * dt;
			VX[i] *= drag;
			VZ[i] *= drag;
			X[i] += VX[i] * dt;
			Y[i] += VY[i] * dt;
			Z[i] += VZ[i] * dt;
			if (Y[i] < FLOOR[i] + HALF[i] && VY[i] < 0.0F) {
				Y[i] = FLOOR[i] + HALF[i];
				VY[i] *= -0.25F;
				VX[i] *= 0.5F;
				VZ[i] *= 0.5F;
			}
			i++;
		}
		if (count == 0) {
			return;
		}
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final PoseStack poseStack = context.poseStack();
		final int n = count;
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(CloudDraw.WHITE), (pose, buffer) -> {
			final com.jaymospowers.client.power.nanite.seed.CubeBatch batch = com.jaymospowers.client.power.nanite.seed.CubeBatch.of(pose);
			final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int k = 0; k < n && k < count; k++) {
				final float left = 1.0F - Mth.clamp((t - BORN[k]) / LIFE[k], 0.0F, 1.0F);
				// (going home it keeps its size till it's in; otherwise it shrinks away over its last third)
				float half = HOME[k] >= 0 && t - BORN[k] > HOME_AT[k] ? HALF[k] : HALF[k] * Math.min(1.0F, left * 3.0F);
				final float rx = (float) (X[k] - eye.x);
				final float ry = (float) (Y[k] - eye.y);
				final float rz = (float) (Z[k] - eye.z);
				// (right in front of the camera, it shrinks away rather than fill the view; on its way back into your own
				// body it passes right by your eyes, so it starts shrinking sooner)
				final boolean homing = HOME[k] >= 0 && t - BORN[k] > HOME_AT[k];
				half *= Math.min(1.0F, Math.max(0.0F, Mth.sqrt(rx * rx + ry * ry + rz * rz) - (homing ? 0.5F : 0.4F)) / (homing ? 2.2F : 1.2F));
				if (half < 1.0E-4F) {
					continue;
				}
				at.set(Mth.floor(X[k]), Mth.floor(Y[k]), Mth.floor(Z[k]));
				batch.cubeToward(buffer, rx, ry, rz, half, COLOR[k],
					LIT[k] ? LightCoordsUtil.FULL_BRIGHT : LightCoordsUtil.getLightCoords(level, at), OverlayTexture.NO_OVERLAY, true);
			}
		});
	}

	private static void move(final int from, final int to) {
		X[to] = X[from];
		Y[to] = Y[from];
		Z[to] = Z[from];
		VX[to] = VX[from];
		VY[to] = VY[from];
		VZ[to] = VZ[from];
		FLOOR[to] = FLOOR[from];
		COLOR[to] = COLOR[from];
		BORN[to] = BORN[from];
		LIFE[to] = LIFE[from];
		HALF[to] = HALF[from];
		GRAVITY[to] = GRAVITY[from];
		DRAG[to] = DRAG[from];
		HOME[to] = HOME[from];
		HOME_AT[to] = HOME_AT[from];
		LIT[to] = LIT[from];
	}

	public static void clear() {
		count = 0;
		lastTime = Float.NaN;
	}
}
