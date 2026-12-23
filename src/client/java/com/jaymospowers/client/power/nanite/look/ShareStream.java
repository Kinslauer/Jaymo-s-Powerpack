package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.ShareRules;
import com.jaymospowers.power.nanite.form.SuitColors;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Sharing energy, as everyone sees it: a stream of the giver's cubes, in their light color, flowing from their
 * chest to the taker's in a gentle arc, each cube corkscrewing a little round the line and streaking as it goes, and a
 * few gathering round the taker's chest as they soak in. Drawn in the world's own pass (so it shows in first person too),
 * for as long as the world says the giving goes on (NanoAttachments.SHARING).
 */
public final class ShareStream {
	private ShareStream() {
	}

	/** Cubes in flight along one stream at a time, and round the taker. */
	private static final int CUBES = 40;
	private static final int SOAK = 10;
	/** Half the size of one (blocks). */
	private static final float HALF = 0.045F;

	/**
	 * Who crouch and the suit key (empty-handed) would share with right now, in your own game: whoever you're giving to
	 * already (pressing again stops it), or the friend with nanites in them you're looking at, within reach. Null: nobody
	 * (then the keys open what's inside you, as ever), and always where your energy's free.
	 */
	public static @Nullable Entity aimed(final LocalPlayer player) {
		if (player.level() == null) {
			return null;
		}
		final int giving = NanoAttachments.sharing(player);
		if (giving != 0) {
			final Entity to = player.level().getEntity(giving);
			return to != null ? to : player; // (giving to someone out of view: the keys still stop it)
		}
		if (!EnergyRules.fair(player) || !NanoAttachments.get(player).absorbed()) {
			return null;
		}
		return ShareRules.target(player, player.level().players());
	}

	/** Where a stream leaves or lands on someone: their chest, or, for the camera's own eyes, just below the view. */
	private static Vec3 chest(final Entity entity, final float partial, final boolean ownView) {
		if (ownView) {
			final Vec3 eye = entity.getEyePosition(partial);
			final Vec3 look = entity.getViewVector(partial);
			return eye.add(look.scale(0.45)).add(0.0, -0.42, 0.0);
		}
		final Vec3 at = entity.getPosition(partial);
		return at.add(0.0, entity.getBbHeight() * 0.62, 0.0);
	}

	private static float smooth(final float x) {
		final float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	/** A cube's own little numbers (where along, which way round), the same every frame. */
	private static float hash(final int i, final int salt) {
		int h = i * 0x9E3779B1 + salt * 0x85EBCA6B;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return (h & 0xFFFF) / 65535.0F;
	}

	/** Draws every stream going (the world's own pass, so it shows wherever the camera is). */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			return;
		}
		List<Player> givers = null;
		for (Player player : minecraft.level.players()) {
			if (NanoAttachments.sharing(player) != 0) {
				if (givers == null) {
					givers = new ArrayList<>();
				}
				givers.add(player);
			}
		}
		if (givers == null) {
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final float seconds = (float) (((minecraft.level.getGameTime() % 2000000L) + partial) / 20.0);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final Entity camera = minecraft.getCameraEntity();
		final boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		final List<float[]> cubes = new ArrayList<>();
		final int inFlight = LowEndMode.on() ? CUBES / 3 : CUBES; // (fewer on a small machine)
		for (Player giver : givers) {
			final Entity taker = minecraft.level.getEntity(NanoAttachments.sharing(giver));
			if (taker == null || taker == giver) {
				continue;
			}
			final Vec3 from = chest(giver, partial, firstPerson && camera == giver);
			final Vec3 to = chest(taker, partial, firstPerson && camera == taker);
			final Vec3 line = to.subtract(from);
			final double length = line.length();
			if (length < 0.3 || length > ShareRules.RANGE + 4.0) {
				continue;
			}
			final Vec3 along = line.scale(1.0 / length);
			// two ways across the line, for the corkscrew
			final Vec3 up = Math.abs(along.y) > 0.9 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
			final Vec3 side = along.cross(up).normalize();
			final Vec3 over = side.cross(along).normalize();
			final int rgb = SuitColors.lightColor(SuitColors.lights(SuitColors.of(giver)));
			// a trip takes longer the farther it is (about a second across 8 blocks)
			final float trip = 0.45F + (float) length * 0.07F;
			final float arc = 0.18F + (float) length * 0.035F;
			for (int i = 0; i < inFlight; i++) {
				final float u = Mth.frac(seconds / trip + i / (float) inFlight + hash(i, 1) * 0.35F);
				final float bulge = Mth.sin(u * Mth.PI);
				final float turn = seconds * 5.0F + hash(i, 2) * Mth.TWO_PI;
				final float radius = (0.05F + hash(i, 3) * 0.14F) * bulge;
				final double x = from.x + line.x * u + over.x * arc * bulge + (side.x * Mth.cos(turn) + over.x * Mth.sin(turn)) * radius;
				final double y = from.y + line.y * u + over.y * arc * bulge + (side.y * Mth.cos(turn) + over.y * Mth.sin(turn)) * radius;
				final double z = from.z + line.z * u + over.z * arc * bulge + (side.z * Mth.cos(turn) + over.z * Mth.sin(turn)) * radius;
				// brightest in the middle, faint as it leaves and lands; faded right in front of the camera
				final double cx = x - eye.x;
				final double cy = y - eye.y;
				final double cz = z - eye.z;
				final float near = Mth.clamp((float) (Math.sqrt(cx * cx + cy * cy + cz * cz) - 0.35) / 1.2F, 0.0F, 1.0F);
				final float light = smooth(u / 0.12F) * (1.0F - smooth((u - 0.86F) / 0.14F)) * near;
				if (light < 0.03F) {
					continue;
				}
				// (the way it's going, for the streak: along the line, bent by the arc)
				final float slope = Mth.cos(u * Mth.PI) * Mth.PI * arc;
				final float speed = (float) length / trip;
				cubes.add(new float[] {(float) cx, (float) cy, (float) cz, light, (float) (along.x * speed + over.x * slope / trip),
					(float) (along.y * speed + over.y * slope / trip), (float) (along.z * speed + over.z * slope / trip), near, rgb});
			}
			// soaking in: a few cubes circling the taker's chest, drawn in
			for (int i = 0; i < SOAK; i++) {
				final float u = Mth.frac(seconds * 0.9F + hash(i, 4));
				final float angle = seconds * 3.0F + hash(i, 5) * Mth.TWO_PI;
				final float radius = 0.55F * (1.0F - u);
				final double x = to.x + Mth.cos(angle) * radius;
				final double y = to.y + (hash(i, 6) - 0.5F) * 0.7F * (1.0F - u);
				final double z = to.z + Mth.sin(angle) * radius;
				final double cx = x - eye.x;
				final double cy = y - eye.y;
				final double cz = z - eye.z;
				final float near = Mth.clamp((float) (Math.sqrt(cx * cx + cy * cy + cz * cz) - 0.35) / 1.2F, 0.0F, 1.0F);
				final float light = 0.7F * Mth.sin(u * Mth.PI) * near;
				if (light >= 0.03F) {
					cubes.add(new float[] {(float) cx, (float) cy, (float) cz, light, 0.0F, 0.0F, 0.0F, near * 0.8F, rgb});
				}
			}
		}
		if (cubes.isEmpty()) {
			return;
		}
		final PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final Matrix4f m = pose.pose();
			final Vector3f center = new Vector3f();
			final Vector3f tail = new Vector3f();
			final Vector3f axis = new Vector3f();
			final float[] axes = new float[9];
			for (float[] cube : cubes) {
				m.transformPosition(cube[0], cube[1], cube[2], center);
				final float half = HALF * cube[7];
				for (int j = 0; j < 3; j++) {
					m.transformDirection(j == 0 ? half : 0.0F, j == 1 ? half : 0.0F, j == 2 ? half : 0.0F, axis);
					axes[j * 3] = axis.x;
					axes[j * 3 + 1] = axis.y;
					axes[j * 3 + 2] = axis.z;
				}
				final int rgb = (int) cube[8];
				Glow.box(buffer, center.x, center.y, center.z, axes, Glow.color(0.85F * cube[3], 0.5F, 0.0F, rgb));
				final float speed = (float) Math.sqrt(cube[4] * cube[4] + cube[5] * cube[5] + cube[6] * cube[6]);
				if (speed > 2.0F) {
					final float back = Math.min(0.5F, speed * 0.035F) / speed;
					m.transformPosition(cube[0] - cube[4] * back, cube[1] - cube[5] * back, cube[2] - cube[6] * back, tail);
					final int head = Glow.color(0.45F * cube[3], 0.3F, 0.0F, rgb);
					Glow.streak(buffer, center.x, center.y, center.z, tail.x, tail.y, tail.z, half * 2.2F, head, Glow.clear(head));
				}
			}
		});
	}
}
