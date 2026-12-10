package com.jaymospowers.client.power.nanite.look;

import java.util.SplittableRandom;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * Soaking an enchanted book into the suit (see SuitEnchanting.soak): the book's light pours out of it as violet nanites
 * and streams into your chest, where the suit takes it in. In first person, from the book at the bottom corner of your
 * screen down out of sight.
 */
public final class SoakLook {
	private SoakLook() {
	}

	/** The enchantment's violet, a few of them lit. */
	private static final int[] COLORS = {0xFFB57BFF, 0xFF9A5CF2, 0xFFD6B4FF, 0xFF7E4BE0, 0xFFE9D6FF, 0xFF6C3FD0};

	/** When each player last soaked a book in (game ticks): their suit flashes violet as it takes it in. */
	private static final java.util.Map<Integer, Long> SOAKED = new java.util.HashMap<>();

	/** How bright the suit's violet flash is right now (0 none, 1 brightest): it lights up as the light arrives, then fades. */
	public static float flash(final Player player, final float partialTicks) {
		final Long at = SOAKED.get(player.getId());
		if (at == null) {
			return 0.0F;
		}
		final float seconds = (float) ((player.level().getGameTime() - at + partialTicks) / 20.0);
		if (seconds < 0.0F || seconds > 1.6F) {
			if (seconds > 1.6F) {
				SOAKED.remove(player.getId());
			}
			return 0.0F;
		}
		return seconds < 0.3F ? seconds / 0.3F * 0.5F : seconds < 0.5F ? 0.5F + (seconds - 0.3F) / 0.2F * 0.5F : Math.max(0.0F, 1.0F - (seconds - 0.5F) / 1.1F);
	}

	public static void clear() {
		SOAKED.clear();
	}

	public static void start(final int playerId, final boolean mainHand) {
		final Minecraft minecraft = Minecraft.getInstance();
		final ClientLevel level = minecraft.level;
		if (level == null || !(level.getEntity(playerId) instanceof Player player)) {
			return;
		}
		SOAKED.put(playerId, level.getGameTime());
		// the hand the book is in (the main hand is the right one for right-handed players)
		final boolean right = (player.getMainArm() == HumanoidArm.RIGHT) == mainHand;
		final Vec3 from;
		final Vec3 to;
		if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			final Camera camera = minecraft.gameRenderer.mainCamera();
			final Vec3 eye = camera.position();
			final Vector3fc ahead = camera.forwardVector();
			final Vector3fc up = camera.upVector();
			final Vector3fc left = camera.leftVector();
			final double side = right ? -0.42 : 0.42;
			from = eye.add(ahead.x() * 0.6 - up.x() * 0.3 + left.x() * side, ahead.y() * 0.6 - up.y() * 0.3 + left.y() * side,
				ahead.z() * 0.6 - up.z() * 0.3 + left.z() * side);
			to = eye.add(ahead.x() * 0.3 - up.x() * 0.75, ahead.y() * 0.3 - up.y() * 0.75, ahead.z() * 0.3 - up.z() * 0.75);
		} else {
			final double yaw = Math.toRadians(player.yBodyRot);
			final double forwardX = -Math.sin(yaw);
			final double forwardZ = Math.cos(yaw);
			// (the body's right side, facing that way)
			final double rightX = -Math.cos(yaw);
			final double rightZ = -Math.sin(yaw);
			final double side = right ? 0.38 : -0.38;
			final double scale = player.getScale();
			from = player.position().add((rightX * side + forwardX * 0.2) * scale, 0.72 * scale, (rightZ * side + forwardZ * 0.2) * scale);
			to = player.position().add(forwardX * 0.05 * scale, 1.15 * scale, forwardZ * 0.05 * scale);
		}
		final SplittableRandom random = new SplittableRandom(playerId * 4241L + level.getGameTime());
		for (int k = 0; k < 56; k++) {
			final double sx = from.x + (random.nextDouble() - 0.5) * 0.3;
			final double sy = from.y + (random.nextDouble() - 0.5) * 0.18 + 0.06;
			final double sz = from.z + (random.nextDouble() - 0.5) * 0.3;
			final float life = 0.3F + 0.5F * (float) random.nextDouble();
			// straight for the chest, each a little off (they arrive one after another, from all round the book)
			final float vx = (float) ((to.x - sx) / life + (random.nextDouble() - 0.5) * 0.4);
			final float vy = (float) ((to.y - sy) / life + (random.nextDouble() - 0.5) * 0.4);
			final float vz = (float) ((to.z - sz) / life + (random.nextDouble() - 0.5) * 0.4);
			Dust.nanite(sx, sy, sz, vx, vy, vz, life, COLORS[random.nextInt(COLORS.length)], 0.5F / 16.0F * (0.55F + 0.5F * (float) random.nextDouble()),
				0.0F, 0.0F, Dust.NO_FLOOR, -1, 0.0F, k % 2 == 0);
		}
	}
}
